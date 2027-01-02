package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.BuildConfig
import java.io.File
import java.util.concurrent.Executors

internal fun openWire(config: TdConfig, onUpdate: (TdApi.Object) -> Unit): TdWire =
    if (BuildConfig.FAKE_TELEGRAM) FakeTelegram(config, onUpdate) else openTdlib(onUpdate)

/**
 * A stand-in for Telegram, for automatic tests only: nothing leaves the phone. "Messages" are files in
 * /sdcard/.fake-telegram, outside the app's own data, so clearing the app is like moving to a new phone.
 * Any number logs in and the code is 12345.
 */
private class FakeTelegram(private val config: TdConfig, private val onUpdate: (TdApi.Object) -> Unit) : TdWire {
    private val root = File("/sdcard/.fake-telegram").apply { mkdirs() }
    private val cloud = File(root, "cloud")
    private val session = File(config.databaseDir, "fake-session")
    private val local = File(config.filesDir, "documents")
    private val worker = Executors.newSingleThreadExecutor()
    private var nextTemp = -1L
    private var ttl = 365
    private var phone = ""

    init { worker.execute { auth(TdApi.AuthorizationStateWaitTdlibParameters()) } }

    private fun auth(s: TdApi.AuthorizationState) = onUpdate(TdApi.UpdateAuthorizationState(s))
    private fun folder(id: Long) = File(cloud, "$id")
    private fun all(): List<Long> = (cloud.list() ?: emptyArray()).mapNotNull { it.toLongOrNull() }.sortedDescending()

    override fun send(fn: TdApi.Function<*>, answer: (TdApi.Object) -> Unit) {
        worker.execute {
            val r = try { run(fn) } catch (e: NoSuchElementException) { TdApi.Error(404, "Not Found") } catch (e: Exception) { TdApi.Error(400, e.toString()) }
            answer(r)
            after?.let { after = null; it() }
        }
    }

    private var after: (() -> Unit)? = null

    private fun run(fn: TdApi.Function<*>): TdApi.Object = when (fn) {
        is TdApi.SetTdlibParameters -> { after = { auth(if (session.exists()) TdApi.AuthorizationStateReady() else TdApi.AuthorizationStateWaitPhoneNumber()) }; TdApi.Ok() }
        is TdApi.SetAuthenticationPhoneNumber -> {
            phone = fn.phoneNumber
            after = { auth(TdApi.AuthorizationStateWaitCode(TdApi.AuthenticationCodeInfo(phone, TdApi.AuthenticationCodeTypeTelegramMessage(5), null, 60))) }
            TdApi.Ok()
        }
        is TdApi.CheckAuthenticationCode -> if (fn.code != "12345") TdApi.Error(400, "PHONE_CODE_INVALID") else {
            session.parentFile!!.mkdirs(); session.writeText(phone)
            after = { auth(TdApi.AuthorizationStateReady()) }
            TdApi.Ok()
        }
        is TdApi.LogOut -> { session.delete(); after = { auth(TdApi.AuthorizationStateClosed()) }; TdApi.Ok() }
        is TdApi.GetMe -> TdApi.User().apply { id = 1; firstName = "সাকিব"; lastName = "আহমেদ"; phoneNumber = "8801700000000" }
        is TdApi.GetAccountTtl -> TdApi.AccountTtl(ttl)
        is TdApi.SetAccountTtl -> { ttl = fn.ttl.days; TdApi.Ok() }
        is TdApi.GetActiveSessions -> TdApi.Sessions(arrayOf(login(1, config.deviceModel, true), login(2, "আগের ফোন", false)), 180)
        is TdApi.TerminateSession -> TdApi.Error(406, "FRESH_RESET_AUTHORISATION_FORBIDDEN")
        is TdApi.LoadChats -> TdApi.Error(404, "Not Found")
        is TdApi.GetChats, is TdApi.SearchChats -> TdApi.Chats(1, if (File(root, "group").exists()) longArrayOf(GROUP) else longArrayOf())
        is TdApi.CreateNewSupergroupChat -> { File(root, "group").writeText(fn.title); chat() }
        is TdApi.GetChat -> if (File(root, "group").exists()) chat() else TdApi.Error(404, "Not Found")
        is TdApi.GetSupergroup -> TdApi.Supergroup().apply { id = 77; status = TdApi.ChatMemberStatusCreator() }
        is TdApi.SendMessage -> queue(fn)
        is TdApi.GetMessage -> message(fn.messageId)
        is TdApi.SearchChatMessages -> search(fn)
        is TdApi.DeleteMessages -> { fn.messageIds.forEach { if (it > 0) folder(it).deleteRecursively() }; TdApi.Ok() }
        is TdApi.DownloadFile -> file(num(fn.fileId), fn.fileId % 10 == 1, download = true)
        is TdApi.DeleteFile -> { File(local, "${fn.fileId}").delete(); TdApi.Ok() }
        is TdApi.GetFileDownloadedPrefixSize -> TdApi.FileDownloadedPrefixSize(blob(num(fn.fileId)).length() - fn.offset)
        is TdApi.ReadFilePart -> TdApi.Data(java.io.RandomAccessFile(blob(num(fn.fileId)), "r").use { it.seek(fn.offset); val b = ByteArray(fn.count.toInt()); it.readFully(b); b })
        else -> TdApi.Ok()
    }

    private fun login(n: Long, name: String, here: Boolean) = TdApi.Session().apply {
        id = n; isCurrent = here; apiId = config.apiId; deviceModel = name; platform = "Android"; systemVersion = "14"
        lastActiveDate = (System.currentTimeMillis() / 1000).toInt() - if (here) 0 else 15 * 86400
    }

    private fun chat() = TdApi.Chat().apply { id = GROUP; title = File(root, "group").readText(); type = TdApi.ChatTypeSupergroup(77, false) }

    private fun queue(fn: TdApi.SendMessage): TdApi.Message {
        val c = fn.inputMessageContent as TdApi.InputMessageDocument
        val from = File((c.document.document as TdApi.InputFileLocal).path)
        val n = (all().firstOrNull() ?: 0L) + STEP
        val d = folder(n).apply { mkdirs() }
        from.copyTo(File(d, "blob"))
        File(d, "name").writeText(from.name)
        File(d, "caption").writeText(c.caption.text)
        c.document.thumbnail?.let { File((it.thumbnail as TdApi.InputFileLocal).path).copyTo(File(d, "thumb")) }
        val temp = TdApi.Message().apply { id = nextTemp--; chatId = GROUP; content = message(n).content }
        val final = message(n)
        // Like a slow connection: about 20 MB a second, with progress.
        after = {
            val doc = (final.content as TdApi.MessageDocument).document.document
            val size = doc.size
            var done = 0L
            while (done < size) {
                done = minOf(size, done + 2_000_000)
                Thread.sleep(File(root, "slow").takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: SLOW)
                onUpdate(TdApi.UpdateFile(file(n, false, false).apply { remote.uploadedSize = done }))
            }
            onUpdate(TdApi.UpdateMessageSendSucceeded(final, temp.id))
        }
        return temp
    }

    private fun num(fid: Int) = fid / 10 * STEP
    private fun blob(n: Long) = File(folder(n), "blob")

    private fun file(n: Long, thumb: Boolean, download: Boolean): TdApi.File {
        val src = if (thumb) File(folder(n), "thumb") else blob(n)
        if (!src.exists()) throw NoSuchElementException()
        val fid = (n / STEP * 10 + if (thumb) 1 else 0).toInt()
        val at = File(local, "$fid")
        if (download) { local.mkdirs(); src.copyTo(at, overwrite = true) }
        return TdApi.File(fid, src.length(), src.length(), TdApi.LocalFile(at.path, true, true, false, at.exists(), 0, at.length(), at.length()), TdApi.RemoteFile("r$fid", "u$fid", false, true, src.length()))
    }

    private fun message(n: Long): TdApi.Message {
        val d = folder(n)
        if (!d.isDirectory) throw NoSuchElementException()
        val thumb = if (File(d, "thumb").exists()) TdApi.Thumbnail(TdApi.ThumbnailFormatJpeg(), 320, 320, file(n, true, false)) else null
        val doc = TdApi.Document(File(d, "name").readText(), "application/octet-stream", null, thumb, file(n, false, false))
        return TdApi.Message().apply {
            id = n; chatId = GROUP; date = (d.lastModified() / 1000).toInt()
            content = TdApi.MessageDocument(doc, TdApi.FormattedText(File(d, "caption").readText(), emptyArray()))
        }
    }

    private fun search(fn: TdApi.SearchChatMessages): TdApi.FoundChatMessages {
        val l = if (fn.filter is TdApi.SearchMessagesFilterDocument) all().filter { fn.fromMessageId == 0L || it < fn.fromMessageId } else emptyList()
        val page = l.take(fn.limit)
        return TdApi.FoundChatMessages(l.size, page.map { message(it) }.toTypedArray(), if (l.size > page.size) page.last() else 0)
    }

    private companion object {
        const val GROUP = -1001234567890L
        const val STEP = 1_048_576L
        const val SLOW = 100L
    }
}
