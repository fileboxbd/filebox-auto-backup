package shop.fileboxbd.autobackup.whatsapp

import org.json.JSONObject
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import javax.inject.Inject
import javax.inject.Singleton

/** The steps of section 8.7. Saved after every move, so a phone restart continues from the same step. */
enum class RestoreStep { PREPARE, SAFETY_COPY, DOWNLOAD, UNINSTALL, PLACE, INSTALL, RESTORE, MEDIA, CLEANUP, DONE }

data class RestoreState(val step: RestoreStep, val pkg: String, val snapshotKey: String, val startedAt: Long) {
    fun toJson() = JSONObject().put("step", step.name).put("pkg", pkg).put("snap", snapshotKey).put("at", startedAt).toString()

    companion object {
        fun parse(s: String): RestoreState? = runCatching {
            val o = JSONObject(s)
            RestoreState(RestoreStep.valueOf(o.getString("step")), o.getString("pkg"), o.getString("snap"), o.getLong("at"))
        }.getOrNull()
    }
}

@Singleton
class RestoreMachine @Inject constructor(private val kv: KeyValueStore) {
    suspend fun current(): RestoreState? = kv.getString(KEY)?.let { RestoreState.parse(it) }

    suspend fun begin(pkg: String, snapshotKey: String, now: Long = System.currentTimeMillis()): RestoreState =
        RestoreState(RestoreStep.PREPARE, pkg, snapshotKey, now).also { kv.putString(KEY, it.toJson()) }

    suspend fun moveTo(s: RestoreState, step: RestoreStep): RestoreState =
        s.copy(step = step).also { kv.putString(KEY, it.toJson()) }

    suspend fun clear() = kv.remove(KEY)

    private companion object {
        const val KEY = "wa_restore"
    }
}
