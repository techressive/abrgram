package app.abrgram.telegram

import android.content.Context
import app.abrgram.BuildConfig
import app.abrgram.data.latinDigits
import app.abrgram.data.normalizedPhone
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import app.abrgram.data.Envelope
import app.abrgram.transfer.awaitSendStart
import app.abrgram.transfer.stoppedCaptions
import app.abrgram.transfer.shouldRemovePendingUpload
import app.abrgram.AbrgramApplication
import kotlinx.coroutines.flow.*
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TelegramFailure(val code: Int, val reason: String): Exception("Telegram request failed")
class TelegramClient(private val context: Context, private val scope: CoroutineScope) {
    val authorization = MutableStateFlow("starting")
    val connection = MutableStateFlow(false)
    val connectionStatus = MutableStateFlow("connecting")
    val authDetails = MutableStateFlow("")
    val changed = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    @Volatile var onHistoryInvalidated: ((Long) -> Unit)? = null
    val ready = MutableStateFlow(false)
    private val fileListeners = ConcurrentHashMap<java.util.UUID, Pair<Int, (TdApi.File) -> Unit>>()
    fun observeFile(id: Int, listener: (TdApi.File) -> Unit): java.io.Closeable {
        val key = java.util.UUID.randomUUID()
        fileListeners[key] = id to listener
        return java.io.Closeable { fileListeners.remove(key) }
    }
    private val startingSends = ConcurrentHashMap<java.util.UUID, CompletableDeferred<TdApi.Message>>()
    private val sent = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val generation = java.util.concurrent.atomic.AtomicLong()
    private val clients = MutableStateFlow<Client?>(null)
    private var client: Client?
        get() = clients.value
        set(value) { clients.value = value }
    private val authUpdates = Channel<TdApi.AuthorizationState>(Channel.UNLIMITED)
    @Volatile private var networkHeld = true
    private val networks = NetworkMonitor(context) { type -> if(!networkHeld) client?.send(TdApi.SetNetworkType(type), {}) }
    private fun releaseNetwork() { networkHeld = false; networks.refresh(force = true) }
    init {
        scope.launch { for(state in authUpdates) handleAuth(state) }
        start()
    }
    private fun start() {
        if(BuildConfig.TELEGRAM_API_ID <= 0 || BuildConfig.TELEGRAM_API_HASH.isBlank()) authorization.value = "unconfigured"
        else try {
            Client.execute(TdApi.SetLogVerbosityLevel(0))
            networkHeld = true
            val started = Client.create({ update ->
                when(update) {
                    is TdApi.UpdateAuthorizationState -> authUpdates.trySend(update.authorizationState)
                    is TdApi.UpdateConnectionState -> {
                        connection.value = update.state is TdApi.ConnectionStateReady
                        connectionStatus.value = when(update.state) {
                            is TdApi.ConnectionStateReady -> "ready"
                            is TdApi.ConnectionStateWaitingForNetwork -> "offline"
                            is TdApi.ConnectionStateUpdating -> "updating"
                            else -> "connecting"
                        }
                    }
                    is TdApi.UpdateMessageSendSucceeded -> sent.getOrPut(update.oldMessageId) { CompletableDeferred() }.complete(update.message)
                    is TdApi.UpdateMessageSendFailed -> sent.getOrPut(update.oldMessageId) { CompletableDeferred() }.completeExceptionally(TelegramFailure(update.error.code, update.error.message))
                    is TdApi.UpdateFile -> fileListeners.values.forEach { (id, listener) -> if(id == update.file.id) listener(update.file) }
                    is TdApi.UpdateNewMessage -> changed.tryEmit(update.message.chatId)
                    is TdApi.UpdateMessageContent -> if(update.newContent is TdApi.MessageText) {
                        onHistoryInvalidated?.invoke(update.chatId); changed.tryEmit(update.chatId)
                    }
                    is TdApi.UpdateDeleteMessages -> if(update.isPermanent && !update.fromCache) {
                        onHistoryInvalidated?.invoke(update.chatId); changed.tryEmit(update.chatId)
                    }
                }
            }, { authorization.value = "failed" }, { authorization.value = "failed" })
            // This pre-initialization request is queued before clients can submit TDLib parameters.
            started.send(TdApi.SetNetworkType(TdApi.NetworkTypeNone()), {})
            client = started
            networks.refresh(force = true)
        } catch (_: Throwable) { authorization.value = "failed" }
    }
    private suspend fun handleAuth(state: TdApi.AuthorizationState) {
        if(state !is TdApi.AuthorizationStateReady) ready.value = false
        when(state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> try {
                request(TdApi.SetTdlibParameters().apply {
                    databaseDirectory = java.io.File(context.noBackupFilesDir, "telegram").absolutePath
                    filesDirectory = java.io.File(context.filesDir, "telegram-files").absolutePath
                    databaseEncryptionKey = SessionKey.load(context)
                    useFileDatabase = true; useChatInfoDatabase = true; useMessageDatabase = true; useSecretChats = false
                    apiId = BuildConfig.TELEGRAM_API_ID; apiHash = BuildConfig.TELEGRAM_API_HASH
                    systemLanguageCode = "fa"; deviceModel = android.os.Build.MODEL
                    systemVersion = android.os.Build.VERSION.RELEASE; applicationVersion = BuildConfig.VERSION_NAME
                })
            } catch (_: Exception) { authorization.value = "failed" }
            is TdApi.AuthorizationStateWaitPhoneNumber -> { releaseNetwork(); authorization.value = "phone" }
            is TdApi.AuthorizationStateWaitCode -> { releaseNetwork(); authorization.value = "code" }
            is TdApi.AuthorizationStateWaitPassword -> { releaseNetwork(); authorization.value = "password" }
            is TdApi.AuthorizationStateWaitEmailAddress -> { releaseNetwork(); authorization.value = "email" }
            is TdApi.AuthorizationStateWaitEmailCode -> { releaseNetwork(); authorization.value = "emailCode" }
            is TdApi.AuthorizationStateReady -> try {
                if(networkHeld) reconcileStoppedOutbox()
                releaseNetwork(); ready.value = true; authorization.value = "ready"
            } catch(_: Exception) { ready.value = false; authorization.value = "failed" }
            is TdApi.AuthorizationStateClosed -> {
                generation.incrementAndGet()
                startingSends.values.forEach { it.completeExceptionally(TelegramFailure(503, "client closed")) }; startingSends.clear()
                sent.values.forEach { it.completeExceptionally(TelegramFailure(503, "client closed")) }; sent.clear()
                connection.value = false; client = null; authorization.value = "starting"; scope.launch { delay(300); start() } }
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> authorization.value = "starting"
            else -> authorization.value = "unsupported"
        }
    }
    private suspend fun reconcileStoppedOutbox() {
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        val session = identity.getLong("session", 0)
        val app = context.applicationContext as AbrgramApplication
        val stopped = stoppedCaptions(app.database.cache().allTransfers(), session)
        val chatId = identity.getLong("storage_chat", 0)
        if(stopped.isEmpty() || chatId == 0L) return
        if(request(TdApi.GetMe()).id != identity.getLong("storage_user", 0)) return
        var from = 0L
        val visited = mutableSetOf<Long>()
        while(true) {
            val page = request(TdApi.GetChatHistory(chatId, from, 0, 100, true), timeoutMillis = 10_000).messages
            if(page.isEmpty()) break
            val pending = page.filter { message ->
                val caption = (message.content as? TdApi.MessageDocument)?.caption?.text ?: return@filter false
                shouldRemovePendingUpload(caption, message.sendingState != null, stopped)
            }.map { it.id }.toLongArray()
            if(pending.isNotEmpty()) request(TdApi.DeleteMessages(chatId, pending, true), timeoutMillis = 10_000)
            // onlyLocal accepts actual pending IDs. History is inclusive; never fabricate '-1' IDs.
            val oldest = page.minOf { it.id }
            if(oldest == from || !visited.add(oldest)) break
            from = oldest
        }
    }
    suspend fun authenticate(value: String) {
        val clean = latinDigits(value.trim())
        when(authorization.value) {
            "phone" -> request(TdApi.SetAuthenticationPhoneNumber(normalizedPhone(value), null))
            "code" -> request(TdApi.CheckAuthenticationCode(clean))
            "password" -> request(TdApi.CheckAuthenticationPassword(value))
            "email" -> request(TdApi.SetAuthenticationEmailAddress(value.trim()))
            "emailCode" -> request(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(clean)))
        }
    }
    suspend fun awaitReady() { timeout(120_000) { ready.first { it } } }
    private suspend fun <T> timeout(ms: Long, block: suspend () -> T): T {
        return try { withTimeout(ms) { block() } } catch(e: TimeoutCancellationException) { currentCoroutineContext().ensureActive(); throw TelegramFailure(503, "timeout") }
    }
    suspend fun <T: TdApi.Object> request(function: TdApi.Function<T>, timeoutMillis: Long = 120_000): T = timeout(timeoutMillis) {
        val active = clients.filterNotNull().first()
        suspendCancellableCoroutine { continuation ->
            active.send(function, { result ->
                if(continuation.isActive) {
                    if(result is TdApi.Error) continuation.resumeWithException(TelegramFailure(result.code, result.message))
                    else { @Suppress("UNCHECKED_CAST") continuation.resume(result as T) }
                }
            }, { if(continuation.isActive) continuation.resumeWithException(IllegalStateException("telegram unavailable")) })
        }
    }
    /** A SendMessage response can still be pending; await the server acknowledgement before returning. */
    suspend fun sendConfirmed(chat: Long, content: TdApi.InputMessageContent, onUpload: ((TdApi.File) -> Unit)? = null): TdApi.Message {
        val sendingGeneration = generation.get()
        val upload = content is TdApi.InputMessageDocument
        val active = clients.filterNotNull().first()
        val response = CompletableDeferred<TdApi.Message>()
        val token = java.util.UUID.randomUUID()
        startingSends[token] = response
        val initial = try {
            check(generation.get() == sendingGeneration) { "client changed" }
            // SendMessage returns the local pending message; connection progress happens afterward.
            // Closed fails this promise, so cancellation waits for either this response or closure.
            active.send(TdApi.SendMessage().apply {
                chatId = chat; inputMessageContent = content
                options = TdApi.MessageSendOptions().apply { disableNotification = true; fromBackground = true }
            }, { result ->
                when(result) {
                    is TdApi.Message -> response.complete(result)
                    is TdApi.Error -> response.completeExceptionally(TelegramFailure(result.code, result.message))
                    else -> response.completeExceptionally(TelegramFailure(503, "unexpected send response"))
                }
            }, { response.completeExceptionally(TelegramFailure(503, "client unavailable")) })
            if(generation.get() != sendingGeneration) response.completeExceptionally(TelegramFailure(503, "client closed"))
            awaitSendStart(response) { message -> if(upload) cancelPendingUpload(message, sendingGeneration) }
        } finally { startingSends.remove(token) }
        val file = (initial.content as? TdApi.MessageDocument)?.document?.document
        val subscription = java.util.UUID.randomUUID()
        // Register the acknowledgement waiter before another suspension (including GetFile).
        val completion = if(initial.sendingState != null) sent.getOrPut(initial.id) { CompletableDeferred() } else null
        if(generation.get() != sendingGeneration) completion?.completeExceptionally(TelegramFailure(503, "client closed"))
        try {
            if(file != null && onUpload != null) {
                fileListeners[subscription] = file.id to onUpload
                onUpload(file)
                // Recover updates that arrived between SendMessage and registration.
                try { onUpload(request(TdApi.GetFile(file.id), timeoutMillis = 3_000)) }
                catch(e: CancellationException) { throw e }
                catch(_: Exception) { /* Progress must not fail an otherwise valid send. */ }
            }
            return if(completion == null) initial else timeout(30 * 60_000L) { completion.await() }
        } catch(e: Exception) {
            if(upload) cancelPendingUpload(initial, sendingGeneration)
            throw e
        } finally {
            fileListeners.remove(subscription)
            if(completion != null) sent.remove(initial.id, completion)
        }
    }
    private suspend fun cancelPendingUpload(message: TdApi.Message, sendingGeneration: Long) = withContext(NonCancellable) {
        if(message.sendingState == null || generation.get() != sendingGeneration) return@withContext
        try {
            val pending = request(TdApi.GetMessage(message.chatId, message.id), timeoutMillis = 3_000)
            // Never revoke an acknowledged message, including one whose temporary ID was remapped.
            if(generation.get() == sendingGeneration && pending.id == message.id && pending.sendingState != null)
                request(TdApi.DeleteMessages(message.chatId, longArrayOf(message.id), true), timeoutMillis = 3_000)
        } catch(_: Exception) { /* Already acknowledged/deleted or the original session is unavailable. */ }
    }
    suspend fun reconnect() {
        networks.refresh(force = true)
        if(client != null) authUpdates.send(request(TdApi.GetAuthorizationState()))
    }
    suspend fun text(chat: Long, text: String): TdApi.Message {
        // Formatting changes only presentation. The legacy wire bytes remain identical.
        val entities = if(text.startsWith(Envelope.PREFIX)) arrayOf(TdApi.TextEntity(Envelope.PREFIX.length, text.length - Envelope.PREFIX.length, TdApi.TextEntityTypeExpandableBlockQuote())) else emptyArray()
        return sendConfirmed(chat, TdApi.InputMessageText(TdApi.FormattedText(text, entities), null, false))
    }
    suspend fun document(chat: Long, path: String, caption: String, onUpload: ((TdApi.File) -> Unit)? = null, thumbnail: TdApi.InputThumbnail? = null) = sendConfirmed(chat,
        TdApi.InputMessageDocument(TdApi.InputDocument(TdApi.InputFileLocal(path), thumbnail, true), TdApi.FormattedText(caption, emptyArray())), onUpload)
}
