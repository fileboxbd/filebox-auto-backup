package shop.fileboxbd.autobackup.telegram

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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

/** What the app talks to: TDLib, or in automatic tests a stand-in. */
fun interface TdWire {
    fun send(fn: TdApi.Function<*>, answer: (TdApi.Object) -> Unit)
}

/** TDLib itself. */
fun openTdlib(onUpdate: (TdApi.Object) -> Unit): TdWire {
    runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
    val c = Client.create({ onUpdate(it) }, null, null)
    return TdWire { fn, answer -> c.send(fn) { answer(it) } }
}

/** Gives the TDLib database key. The app keeps it wrapped by Android Keystore. */
fun interface DbKeyProvider {
    /** Throws when the stored key cannot be read right now; never replaces it on its own. */
    fun key(): ByteArray

    /** Forgets the key. Only when the person chose to log in again. */
    fun reset() = Unit
}

/** NOT_YET is not a logout: TDLib is still opening its database. */
enum class TdReady { READY, LOGGED_OUT, NOT_YET }

/** True only when Telegram really wants a login; null, closing and opening states are not that. */
fun needsLogin(s: TdApi.AuthorizationState?): Boolean = when (s) {
    null,
    is TdApi.AuthorizationStateReady,
    is TdApi.AuthorizationStateWaitTdlibParameters,
    is TdApi.AuthorizationStateClosing,
    is TdApi.AuthorizationStateClosed -> false
    else -> true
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var client: TdWire? = null

    val isConfigured: Boolean get() = config.apiId != 0 && config.apiHash.isNotEmpty()

    private fun wire(): TdWire = synchronized(lock) {
        client ?: run {
            openWire(config) { onUpdate(it) }.also { client = it }
        }
    }

    fun start() { wire() }

    /**
     * Background jobs start in a fresh process, where TDLib needs a few seconds to open.
     * Everything that talks to Telegram waits here first instead of taking that for a logout.
     */
    suspend fun awaitReady(timeoutMs: Long = 60_000): TdReady {
        start()
        val s = withTimeoutOrNull(timeoutMs) {
            _auth.first { it is TdApi.AuthorizationStateReady || needsLogin(it) }
        }
        return when {
            s == null -> TdReady.NOT_YET
            s is TdApi.AuthorizationStateReady -> TdReady.READY
            else -> TdReady.LOGGED_OUT
        }
    }

    private fun onUpdate(o: TdApi.Object) {
        when (o) {
            is TdApi.UpdateAuthorizationState -> {
                val s = o.authorizationState
                _auth.value = s
                when (s) {
                    is TdApi.AuthorizationStateWaitTdlibParameters -> scope.launch { openDatabase() }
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

    /** The phone's key store can fail for a moment (after a restart, low memory), so try again. */
    private suspend fun openDatabase() {
        if (!isConfigured) {
            _setupError.value = "NO_API_ID"
            return
        }
        var last = "unknown"
        for (attempt in 0 until 5) {
            if (attempt > 0) delay(2_000L * attempt)
            try {
                send(parameters())
                _setupError.value = null
                return
            } catch (e: TdException) {
                last = e.message
            } catch (e: Exception) {
                last = e.javaClass.simpleName
            }
        }
        _setupError.value = last
    }

    /** The saved session cannot be opened any more: start clean. The backup in Telegram is not touched. */
    fun startOver() {
        scope.launch {
            _setupError.value = null
            keys.reset()
            java.io.File(config.databaseDir).deleteRecursively()
            openDatabase()
        }
    }

    private fun parameters(): TdApi.SetTdlibParameters = 
        TdApi.SetTdlibParameters().apply {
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

    suspend fun <R : TdApi.Object> send(fn: TdApi.Function<R>): R = suspendCancellableCoroutine { cont ->
        wire().send(fn) { r ->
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
        var queued: TdApi.Message? = null
        wire().send(fn) { r ->
            if (r is TdApi.Error) {
                done.completeExceptionally(TdException(r.code, r.message))
            } else {
                val m = r as TdApi.Message
                queued = m
                pendingSends[m.id] = done
                onQueued(m)
            }
        }
        try {
            return done.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The job was stopped: TDLib would go on sending, and the next run would send it again.
            queued?.let { m ->
                pendingSends.remove(m.id)
                runCatching { wire().send(TdApi.DeleteMessages(m.chatId, longArrayOf(m.id), true)) { } }
            }
            throw e
        }
    }

    /** "Stop" keeps the queue: TDLib just sees no network (section 6). */
    suspend fun setNetwork(type: TdApi.NetworkType) {
        send(TdApi.SetNetworkType(type))
    }
}
