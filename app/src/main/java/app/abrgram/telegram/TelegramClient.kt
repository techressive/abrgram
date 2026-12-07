package app.abrgram.telegram

import android.content.Context
import app.abrgram.BuildConfig
import app.abrgram.data.latinDigits
import app.abrgram.data.normalizedPhone
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import app.abrgram.data.Envelope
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
    private val sent = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val generation = java.util.concurrent.atomic.AtomicLong()
    private val clients = MutableStateFlow<Client?>(null)
    private var client: Client?
        get() = clients.value
        set(value) { clients.value = value }
    private val authUpdates = Channel<TdApi.AuthorizationState>(Channel.UNLIMITED)
    private val networks = NetworkMonitor(context) { type -> client?.send(TdApi.SetNetworkType(type), {}) }
    init {
        scope.launch { for(state in authUpdates) handleAuth(state) }
        start()
    }
    private fun start() {
        if(BuildConfig.TELEGRAM_API_ID <= 0 || BuildConfig.TELEGRAM_API_HASH.isBlank()) authorization.value = "unconfigured"
        else try {
            Client.execute(TdApi.SetLogVerbosityLevel(0))
            client = Client.create({ update ->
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
                    is TdApi.UpdateNewMessage -> changed.tryEmit(update.message.chatId)
                    is TdApi.UpdateMessageContent -> if(update.newContent is TdApi.MessageText) {
                        onHistoryInvalidated?.invoke(update.chatId); changed.tryEmit(update.chatId)
                    }
                    is TdApi.UpdateDeleteMessages -> if(update.isPermanent && !update.fromCache) {
                        onHistoryInvalidated?.invoke(update.chatId); changed.tryEmit(update.chatId)
                    }
                }
            }, { authorization.value = "failed" }, { authorization.value = "failed" })
            networks.refresh(force = true)
        } catch (_: Throwable) { authorization.value = "failed" }
    }
    private suspend fun handleAuth(state: TdApi.AuthorizationState) {
        ready.value = state is TdApi.AuthorizationStateReady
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
            is TdApi.AuthorizationStateWaitPhoneNumber -> authorization.value = "phone"
            is TdApi.AuthorizationStateWaitCode -> authorization.value = "code"
            is TdApi.AuthorizationStateWaitPassword -> authorization.value = "password"
            is TdApi.AuthorizationStateWaitEmailAddress -> authorization.value = "email"
            is TdApi.AuthorizationStateWaitEmailCode -> authorization.value = "emailCode"
            is TdApi.AuthorizationStateReady -> authorization.value = "ready"
            is TdApi.AuthorizationStateClosed -> {
                generation.incrementAndGet()
                sent.values.forEach { it.completeExceptionally(TelegramFailure(503, "client closed")) }; sent.clear()
                connection.value = false; client = null; authorization.value = "starting"; scope.launch { delay(300); start() } }
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> authorization.value = "starting"
            else -> authorization.value = "unsupported"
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
    suspend fun sendConfirmed(chat: Long, content: TdApi.InputMessageContent): TdApi.Message {
        val sendingGeneration = generation.get()
        val initial = request(TdApi.SendMessage().apply {
            chatId = chat; inputMessageContent = content
            options = TdApi.MessageSendOptions().apply { disableNotification = true; fromBackground = true }
        })
        if(initial.sendingState == null) return initial
        val completion = sent.getOrPut(initial.id) { CompletableDeferred() }
        if(generation.get() != sendingGeneration) completion.completeExceptionally(TelegramFailure(503, "client closed"))
        return try { timeout(30 * 60_000L) { completion.await() } } finally { sent.remove(initial.id) }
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
    suspend fun document(chat: Long, path: String, caption: String) = sendConfirmed(chat,
        TdApi.InputMessageDocument(TdApi.InputDocument(TdApi.InputFileLocal(path), null, true), TdApi.FormattedText(caption, emptyArray())))
}
