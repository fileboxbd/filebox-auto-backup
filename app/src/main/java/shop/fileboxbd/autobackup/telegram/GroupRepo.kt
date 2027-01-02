package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.core.kv.KeyValueStore
import javax.inject.Inject
import javax.inject.Singleton

data class BackupGroup(val chatId: Long, val created: Boolean, val autoDeleteTurnedOff: Boolean)

/**
 * The private supergroup "FileBox Backup" where every file goes (section 6).
 * A group, not a channel. The user is its only member.
 */
@Singleton
class GroupRepo @Inject constructor(
    private val td: TdClient,
    private val kv: KeyValueStore,
) {
    suspend fun ensureGroup(): BackupGroup {
        if (td.awaitReady() != TdReady.READY) throw TdException(401, "Telegram is not connected yet")
        kv.getLong(KEY_CHAT)?.let { id ->
            val chat = runCatching { td.send(TdApi.GetChat(id)) }.getOrNull()
            if (chat != null && isOurs(chat)) return finish(chat, created = false)
        }
        findExisting()?.let { chat ->
            kv.putLong(KEY_CHAT, chat.id)
            return finish(chat, created = false)
        }
        val chat = td.send(TdApi.CreateNewSupergroupChat(TITLE, false, false, DESCRIPTION, null, 0, false))
        kv.putLong(KEY_CHAT, chat.id)
        return finish(chat, created = true)
    }

    suspend fun savedChatId(): Long? = kv.getLong(KEY_CHAT)

    private suspend fun findExisting(): TdApi.Chat? {
        for (i in 0 until 10) {
            try {
                td.send(TdApi.LoadChats(TdApi.ChatListMain(), 100))
            } catch (e: TdException) {
                if (e.code == 404) break else throw e
            }
        }
        val found = td.send(TdApi.SearchChats(TITLE, null, 50))
        for (id in found.chatIds) {
            val chat = td.send(TdApi.GetChat(id))
            if (isOurs(chat)) return chat
        }
        return null
    }

    private suspend fun isOurs(chat: TdApi.Chat): Boolean {
        val type = chat.type as? TdApi.ChatTypeSupergroup ?: return false
        if (type.isChannel || chat.title != TITLE) return false
        val sg = runCatching { td.send(TdApi.GetSupergroup(type.supergroupId)) }.getOrNull() ?: return false
        return sg.status is TdApi.ChatMemberStatusCreator
    }

    private suspend fun finish(chat: TdApi.Chat, created: Boolean): BackupGroup {
        var turnedOff = false
        if (chat.messageAutoDeleteTime != 0) {
            td.send(TdApi.SetChatMessageAutoDeleteTime(chat.id, 0))
            turnedOff = true
        }
        return BackupGroup(chat.id, created, turnedOff)
    }

    companion object {
        const val TITLE = "FileBox Backup"
        const val DESCRIPTION = "এই গ্রুপ মুছবেন না। এখানে আপনার ব্যাকআপ আছে।"
        private const val KEY_CHAT = "tg_backup_chat_id"
    }
}
