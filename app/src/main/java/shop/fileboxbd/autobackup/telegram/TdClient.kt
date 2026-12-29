package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TdException(val code: Int, override val message: String) : Exception(message) {
    /** Seconds Telegram asked us to wait (flood wait), or null. */
    val retryAfter: Int?
        get() = if (code == 429) Regex("retry after (\\d+)", RegexOption.IGNORE_CASE)
            .find(message)?.groupValues?.get(1)?.toIntOrNull() ?: 5 else null
}

data class TdConfig(
    val databaseDir: String,
    val filesDir: String,
    val apiId: Int,
    val apiHash: String,
    val languageCode: String,
    val deviceModel: String,
    val systemVersion: String,
    val appVersion: String,
)

/** Gives the TDLib database key. The app keeps it wrapped by Android Keystore. */
fun interface DbKeyProvider {
    fun key(): ByteArray
}

/**
 * One TDLib client for the whole app. Follows the authorization states from td_api.tl
 * (TDLib 1.8.73) and turns requests into suspend calls.
 */
@Singleton
class TdClient @Inject constructor(
    private val config: TdConfig,
    private val keys: DbKeyProvider,
) {
    private val _updates = MutableSharedFlow<TdApi.Object>(
        extraBufferCapacity = 1024,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val updates: SharedFlow<TdApi.Object> = _updates.asSharedFlow()

    private val _auth = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val auth: StateFlow<TdApi.AuthorizationState?> = _auth.asStateFlow()

    private val _setupError = MutableStateFlow<String?>(null)
    val setupError: StateFlow<String?> = _setupError.asStateFlow()

    private val pendingSends = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val lock = Any()

    @Volatile
    private var client: Client? = null

    val isConfigured: Boolean get() = config.apiId != 0 && config.apiHash.isNotEmpty()

    fun start(): Client = synchronized(lock) {
        client ?: run {
            runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
            Client.create({ onUpdate(it) }, null, null).also { client = it }
        }
    }

    private fun onUpdate(o: TdApi.Object) {
        when (o) {
            is TdApi.UpdateAuthorizationState -> {
                val s = o.authorizationState
                _auth.value = s
                when (s) {
                    is TdApi.AuthorizationStateWaitTdlibParameters -> sendParameters()
                    is TdApi.AuthorizationStateClosed -> {
                        synchronized(lock) { client = null }
                        start() // fresh client, back to the phone number screen
                    }
                    else -> Unit
                }
            }
            is TdApi.UpdateMessageSendSucceeded ->
                pendingSends.remove(o.oldMessageId)?.complete(o.message)
            is TdApi.UpdateMessageSendFailed ->
                pendingSends.remove(o.oldMessageId)?.completeExceptionally(TdException(o.error.code, o.error.message))
            else -> Unit
        }
        _updates.tryEmit(o)
    }

    private fun sendParameters() {
        if (!isConfigured) {
            _setupError.value = "NO_API_ID"
            return
        }
        val p = TdApi.SetTdlibParameters().apply {
            useTestDc = false
            databaseDirectory = config.databaseDir
            filesDirectory = config.filesDir
            databaseEncryptionKey = keys.key()
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            useSecretChats = false
            apiId = config.apiId
            apiHash = config.apiHash
            systemLanguageCode = config.languageCode
            deviceModel = config.deviceModel
            systemVersion = config.systemVersion
            applicationVersion = config.appVersion
        }
        start().send(p) { r -> if (r is TdApi.Error) _setupError.value = r.message }
    }

    suspend fun <R : TdApi.Object> send(fn: TdApi.Function<R>): R = suspendCancellableCoroutine { cont ->
        start().send(fn) { r ->
            if (r is TdApi.Error) {
                cont.resumeWithException(TdException(r.code, r.message))
            } else {
                @Suppress("UNCHECKED_CAST")
                cont.resume(r as R)
            }
        }
    }

    /**
     * Sends a message and waits for updateMessageSendSucceeded. Only then the message has
     * its permanent id (section 6). [onQueued] gets the temporary message, for progress.
     */
    suspend fun sendAndConfirm(fn: TdApi.SendMessage, onQueued: (TdApi.Message) -> Unit = {}): TdApi.Message {
        val done = CompletableDeferred<TdApi.Message>()
        start().send(fn) { r ->
            if (r is TdApi.Error) {
                done.completeExceptionally(TdException(r.code, r.message))
            } else {
                val m = r as TdApi.Message
                pendingSends[m.id] = done
                onQueued(m)
            }
        }
        return done.await()
    }

    /** "Stop" keeps the queue: TDLib just sees no network (section 6). */
    suspend fun setNetwork(type: TdApi.NetworkType) {
        send(TdApi.SetNetworkType(type))
    }
}
