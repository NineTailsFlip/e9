package dev.e9.mail

import android.text.Html
import dev.e9.data.Account
import dev.e9.data.Security
import dev.e9.data.Server
import java.util.Date
import java.util.Properties
import javax.mail.Address
import javax.mail.Authenticator
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Store
import javax.mail.Transport
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility

/** A message as the lists show it. */
data class Header(
    val uid: Long,
    val from: String,
    val fromAddress: String,
    val to: String,
    val subject: String,
    val date: Long,
    val seen: Boolean,
    val flagged: Boolean,
    val hasAttachments: Boolean,
)

/** A message as the reader shows it: the text (HTML turned into text), and what's attached. */
data class Body(val text: String, val attachments: List<String>, val messageId: String?, val references: String?, val cc: String)

/** One folder of a mailbox. */
data class FolderInfo(val name: String, val label: String, val unread: Int, val total: Int)

/** IMAP and SMTP for one account, through Jakarta Mail. Every call connects, does its work and
 *  disconnects: E9 reads a few messages at a time on a phone that sleeps, so a kept-open
 *  connection would mostly be a dead one. Blocking: call it off the main thread. */
class MailClient(private val account: Account, private val password: String) {

    private fun props(server: Server, protocol: String): Properties = Properties().apply {
        put("mail.$protocol.host", server.host)
        put("mail.$protocol.port", server.port.toString())
        put("mail.$protocol.connectiontimeout", "15000")
        put("mail.$protocol.timeout", "30000")
        put("mail.$protocol.writetimeout", "30000")
        when (server.security) {
            Security.TLS -> {
                put("mail.$protocol.ssl.enable", "true")
                put("mail.$protocol.ssl.checkserveridentity", "true")
            }
            Security.STARTTLS -> {
                put("mail.$protocol.starttls.enable", "true")
                put("mail.$protocol.starttls.required", "true")
                put("mail.$protocol.ssl.checkserveridentity", "true")
            }
            Security.NONE -> Unit
        }
        if (protocol == "smtp") put("mail.smtp.auth", "true")
    }

    private fun <T> withStore(block: (Store) -> T): T {
        val session = Session.getInstance(props(account.imap, "imap"))
        val store = session.getStore("imap")
        store.connect(account.imap.host, account.imap.port, account.imap.username, password)
        try {
            return block(store)
        } finally {
            runCatching { store.close() }
        }
    }

    private fun <T> withFolder(name: String, write: Boolean, block: (Folder) -> T): T = withStore { store ->
        val folder = store.getFolder(name)
        folder.open(if (write) Folder.READ_WRITE else Folder.READ_ONLY)
        try {
            block(folder)
        } finally {
            runCatching { folder.close(false) }
        }
    }

    /** Logs in to IMAP and SMTP; throws with the server's words if either refuses. */
    fun check() {
        withStore { it.defaultFolder.list() }
        val session = Session.getInstance(props(account.smtp, "smtp"))
        session.getTransport("smtp").use { it.connect(account.smtp.host, account.smtp.port, account.smtp.username, password) }
    }

    fun folders(): List<FolderInfo> = withStore { store ->
        store.defaultFolder.list("*").filter { (it.type and Folder.HOLDS_MESSAGES) != 0 }.map { f ->
            FolderInfo(f.fullName, labelFor(f.fullName), runCatching { f.unreadMessageCount }.getOrDefault(-1), runCatching { f.messageCount }.getOrDefault(-1))
        }.sortedWith(compareBy({ folderRank(it.name) }, { it.label.lowercase() }))
    }

    /** The newest [count] messages of [folder], newest first; only messages above [sinceUid] if given. */
    fun headers(folder: String, count: Int, sinceUid: Long = 0): List<Header> = withFolder(folder, false) { f ->
        val uids = f as UIDFolder
        val total = f.messageCount
        if (total == 0) return@withFolder emptyList()
        val messages: Array<Message> = if (sinceUid > 0) {
            uids.getMessagesByUID(sinceUid + 1, UIDFolder.LASTUID)
        } else {
            f.getMessages(maxOf(1, total - count + 1), total)
        }
        val profile = FetchProfile().apply {
            add(FetchProfile.Item.ENVELOPE)
            add(FetchProfile.Item.FLAGS)
            add(FetchProfile.Item.CONTENT_INFO)
            add(UIDFolder.FetchProfileItem.UID)
        }
        f.fetch(messages, profile)
        messages.map { m ->
            val from = m.from?.firstOrNull()
            Header(
                uid = uids.getUID(m),
                from = displayName(from),
                fromAddress = (from as? InternetAddress)?.address.orEmpty(),
                to = m.getRecipients(Message.RecipientType.TO)?.joinToString(", ") { displayName(it) }.orEmpty(),
                subject = m.subject?.let { decode(it) }.orEmpty(),
                date = (m.sentDate ?: m.receivedDate ?: Date(0)).time,
                seen = m.isSet(Flags.Flag.SEEN),
                flagged = m.isSet(Flags.Flag.FLAGGED),
                hasAttachments = runCatching { m.contentType?.lowercase()?.startsWith("multipart/mixed") == true }.getOrDefault(false),
            )
        }.filter { sinceUid == 0L || it.uid > sinceUid }.sortedByDescending { it.date }
    }

    /** The message's text, and marks it read. */
    fun body(folder: String, uid: Long): Body = withFolder(folder, true) { f ->
        val m = (f as UIDFolder).getMessageByUID(uid) ?: error("the message is gone")
        val attachments = mutableListOf<String>()
        val text = textOf(m, attachments).trim().ifEmpty { "(no text)" }
        m.setFlag(Flags.Flag.SEEN, true)
        val cc = m.getRecipients(Message.RecipientType.CC)?.joinToString(", ") { (it as? InternetAddress)?.toUnicodeString() ?: it.toString() }.orEmpty()
        Body(text, attachments, (m as? MimeMessage)?.messageID, m.getHeader("References")?.firstOrNull(), cc)
    }

    fun setFlag(folder: String, uid: Long, flag: Flags.Flag, on: Boolean) = withFolder(folder, true) { f ->
        (f as UIDFolder).getMessageByUID(uid)?.setFlag(flag, on)
    }

    /** Into Trash (or deleted, where there's no Trash, or this is Trash). */
    fun delete(folder: String, uid: Long) = withStore { store ->
        val source = store.getFolder(folder).apply { open(Folder.READ_WRITE) }
        try {
            val m = (source as UIDFolder).getMessageByUID(uid) ?: return@withStore
            val trash = trashFolder(store)
            if (trash != null && trash.fullName != source.fullName) source.copyMessages(arrayOf(m), trash)
            m.setFlag(Flags.Flag.DELETED, true)
        } finally {
            runCatching { source.close(true) }
        }
    }

    private fun trashFolder(store: Store): Folder? =
        store.defaultFolder.list("*").firstOrNull { folderRank(it.fullName) == RANK_TRASH && it.exists() }

    fun send(to: String, cc: String, subject: String, text: String, inReplyTo: String? = null, references: String? = null) {
        val session = Session.getInstance(props(account.smtp, "smtp"), object : Authenticator() {
            override fun getPasswordAuthentication() = PasswordAuthentication(account.smtp.username, password)
        })
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(account.email, account.name.ifBlank { null }, "UTF-8"))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(to, false))
            if (cc.isNotBlank()) setRecipients(Message.RecipientType.CC, InternetAddress.parse(cc, false))
            setSubject(subject, "UTF-8")
            setText(if (account.signature.isBlank()) text else "$text\n\n-- \n${account.signature}", "UTF-8")
            sentDate = Date()
            if (inReplyTo != null) setHeader("In-Reply-To", inReplyTo)
            if (references != null || inReplyTo != null) setHeader("References", listOfNotNull(references, inReplyTo).joinToString(" "))
            setHeader("User-Agent", "E9")
        }
        Transport.send(message)
        // A copy in Sent, where the server doesn't keep one itself (most don't over SMTP).
        runCatching {
            withStore { store ->
                store.defaultFolder.list("*").firstOrNull { folderRank(it.fullName) == RANK_SENT }?.appendMessages(arrayOf(message))
            }
        }
    }

    private fun textOf(part: Part, attachments: MutableList<String>): String {
        if (Part.ATTACHMENT.equals(part.disposition, true) || (part.fileName != null && !part.isMimeType("text/*"))) {
            part.fileName?.let { attachments += decode(it) }
            return ""
        }
        return when {
            part.isMimeType("text/plain") -> part.content as? String ?: ""
            part.isMimeType("text/html") -> htmlToText(part.content as? String ?: "")
            part.isMimeType("multipart/alternative") -> {
                val mp = part.content as Multipart
                val parts = (0 until mp.count).map { mp.getBodyPart(it) }
                val plain = parts.firstOrNull { it.isMimeType("text/plain") }
                if (plain != null) textOf(plain, attachments) else parts.lastOrNull()?.let { textOf(it, attachments) }.orEmpty()
            }
            part.isMimeType("multipart/*") -> {
                val mp = part.content as Multipart
                (0 until mp.count).joinToString("\n\n") { textOf(mp.getBodyPart(it), attachments) }.trim()
            }
            part.isMimeType("message/rfc822") -> textOf(part.content as Part, attachments)
            else -> {
                part.fileName?.let { attachments += decode(it) }
                ""
            }
        }
    }

    companion object {
        private const val RANK_INBOX = 0
        private const val RANK_SENT = 2
        private const val RANK_TRASH = 4

        /** Inbox first, then drafts, sent, spam, trash, then the rest by name. */
        fun folderRank(name: String): Int {
            val n = name.substringAfterLast('/').substringAfterLast('.').lowercase()
            return when {
                name.equals("INBOX", true) -> RANK_INBOX
                n.contains("draft") || n.contains("черновик") -> 1
                n.contains("sent") || n.contains("отправлен") -> RANK_SENT
                n.contains("spam") || n.contains("junk") || n.contains("спам") -> 3
                n.contains("trash") || n.contains("bin") || n.contains("deleted") || n.contains("корзин") || n.contains("удал") -> RANK_TRASH
                n.contains("archive") || n.contains("all mail") || n.contains("архив") -> 5
                else -> 10
            }
        }

        fun labelFor(name: String): String = if (name.equals("INBOX", true)) "Inbox" else name.removePrefix("[Gmail]/").removePrefix("INBOX.")

        fun displayName(a: Address?): String = when (a) {
            null -> ""
            is InternetAddress -> a.personal?.takeIf { it.isNotBlank() } ?: a.address.orEmpty()
            else -> a.toString()
        }

        fun decode(s: String): String = runCatching { MimeUtility.decodeText(s) }.getOrDefault(s)

        /** HTML as readable text: Android's own conversion, without images' placeholder
         *  characters, and at most one empty line in a row. */
        fun htmlToText(html: String): String {
            val noStyle = html.replace(Regex("(?is)<(style|script|head)[^>]*>.*?</\\1>"), "")
            val text = Html.fromHtml(noStyle, Html.FROM_HTML_MODE_COMPACT).toString()
            return text.replace('￼', ' ').replace(Regex("[ \\t\\u00A0]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
        }
    }
}
