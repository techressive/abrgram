package app.abrgram.telegram

import android.content.Context
import app.abrgram.BuildConfig
import app.abrgram.data.latinDigits
import app.abrgram.data.normalizedPhone
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TelegramFailure(val code: Int, val reason: String): Exception("Telegram request failed")
class TelegramClient(private val context: Context, private val scope: CoroutineScope): Authentication {
    override val authorization = MutableStateFlow("starting")
    override val connection = MutableStateFlow(false)
    val authDetails = MutableStateFlow("")
    val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val ready = MutableStateFlow(false)
    private val sent = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private var client: Client? = null
    init { start() }
    private fun start() {
        if(BuildConfig.TELEGRAM_API_ID <= 0 || BuildConfig.TELEGRAM_API_HASH.isBlank()) authorization.value = "unconfigured"
        else try {
            Client.execute(TdApi.SetLogVerbosityLevel(0))
            client = Client.create({ update ->
                when(update) {
                    is TdApi.UpdateAuthorizationState -> scope.launch { handleAuth(update.authorizationState) }
                    is TdApi.UpdateConnectionState -> connection.value = update.state is TdApi.ConnectionStateReady
                    is TdApi.UpdateMessageSendSucceeded -> sent.getOrPut(update.oldMessageId) { CompletableDeferred() }.complete(update.message)
                    is TdApi.UpdateMessageSendFailed -> sent.getOrPut(update.oldMessageId) { CompletableDeferred() }.completeExceptionally(TelegramFailure(update.error.code, update.error.message))
                    is TdApi.UpdateNewMessage -> changed.tryEmit(Unit)
                }
            }, { authorization.value = "failed" }, { authorization.value = "failed" })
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
            is TdApi.AuthorizationStateClosed -> { client = null; authorization.value = "starting"; scope.launch { delay(300); start() } }
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> authorization.value = "starting"
            else -> authorization.value = "unsupported"
        }
    }
    override suspend fun authenticate(value: String) {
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
    suspend fun <T: TdApi.Object> request(function: TdApi.Function<T>): T = timeout(120_000) {
        suspendCancellableCoroutine { continuation ->
            val active = client
            if(active == null) { continuation.resumeWithException(IllegalStateException("telegram unavailable")); return@suspendCancellableCoroutine }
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
        val initial = request(TdApi.SendMessage().apply {
            chatId = chat; inputMessageContent = content
            options = TdApi.MessageSendOptions().apply { disableNotification = true; fromBackground = true }
        })
        if(initial.sendingState == null) return initial
        val completion = sent.getOrPut(initial.id) { CompletableDeferred() }
        return try { timeout(30 * 60_000L) { completion.await() } } finally { sent.remove(initial.id) }
    }
    suspend fun text(chat: Long, text: String) = sendConfirmed(chat, TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, false))
    suspend fun document(chat: Long, path: String, caption: String) = sendConfirmed(chat,
        TdApi.InputMessageDocument(TdApi.InputDocument(TdApi.InputFileLocal(path), null, true), TdApi.FormattedText(caption, emptyArray())))
}
