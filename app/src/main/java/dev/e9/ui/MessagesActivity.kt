package dev.e9.ui

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.data.Secrets
import dev.e9.mail.Header
import dev.e9.mail.MailClient
import life.furrer.nine.core.ui.MenuItem
import javax.mail.Flags

/** A folder's newest messages, newest first: the subject, and who it's from and when; unread
 *  ones bright, read ones grey. Shown from the last fetch at once, then fetched again. OK reads a
 *  message, `#` marks it read or unread, Clear deletes it (into Trash) after a question. */
class MessagesActivity : ListScreen() {

    private val accountId: String by lazy { intent.getStringExtra(EXTRA_ACCOUNT)!! }
    private val folder: String by lazy { intent.getStringExtra(EXTRA_FOLDER)!! }
    override val screenTitle: String get() = "${MailClient.labelFor(folder)} · ${Accounts.get(this, accountId)?.email.orEmpty()}"
    private var count = PAGE
    private var loading = false
    private var error: String? = null

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun client(): MailClient? {
        val account = Accounts.get(this, accountId) ?: return null
        val password = Secrets.get(this, accountId) ?: return null
        return MailClient(account, password)
    }

    private fun load() {
        val client = client() ?: run { error = "no password saved"; refresh(); return }
        if (loading) return
        loading = true
        hintBar.setText("fetching…")
        Work.run(this, { client.headers(folder, count) }) { result ->
            loading = false
            result.onSuccess {
                MailStore.get(this).putHeaders(accountId, folder, it)
                error = null
            }.onFailure { error = Work.describe(it) }
            refresh()
        }
    }

    private fun headers(): List<Header> = MailStore.get(this).headers(accountId, folder)

    override fun buildRows(): List<Row> = headers().map { h ->
        val subject = h.subject.ifBlank { "(no subject)" }
        // No icons in the Nine look: flags and attachments are words in the line under the subject.
        val extra = buildString {
            if (h.flagged) append(" · flagged")
            if (h.hasAttachments) append(" · attachment")
        }
        Row(
            title = subject,
            detail = "${h.from.ifBlank { h.fromAddress }} · ${when_(h.date)}$extra",
            key = h.uid,
            dim = h.seen,
        )
    }

    private fun when_(date: Long): String =
        DateUtils.getRelativeTimeSpanString(date, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

    override fun emptyText() = when {
        loading && headers().isEmpty() -> "Fetching…"
        error != null -> "Couldn't fetch: $error"
        else -> "No messages."
    }

    override fun hint(row: Row?): String = when {
        error != null -> "couldn't fetch: $error · * menu"
        row == null -> "* write · ‹ back"
        else -> "ok read · # read/unread · clear delete · * menu"
    }

    override fun onOpen(row: Row) {
        val uid = row.key as Long
        MailStore.get(this).markSeen(accountId, folder, uid, true)
        startActivity(ReadActivity.intent(this, accountId, folder, uid))
    }

    override fun onHash(row: Row?) {
        val uid = row?.key as? Long ?: return
        val h = headers().firstOrNull { it.uid == uid } ?: return
        val client = client() ?: return
        MailStore.get(this).markSeen(accountId, folder, uid, !h.seen)
        refresh()
        Work.run(this, { client.setFlag(folder, uid, Flags.Flag.SEEN, !h.seen) }) { it.onFailure { e -> hintBar.setText("couldn't mark: ${Work.describe(e)}") } }
    }

    override fun onClear(row: Row?) {
        val uid = row?.key as? Long ?: return
        val h = headers().firstOrNull { it.uid == uid } ?: return
        menuSheet.confirm("Delete “${h.subject.ifBlank { "(no subject)" }}”? It goes to Trash.", yes = "Delete", no = "Keep") {
            val client = client() ?: return@confirm
            MailStore.get(this).removeMessage(accountId, folder, uid)
            refresh()
            Work.run(this, { client.delete(folder, uid) }) { it.onFailure { e -> hintBar.setText("couldn't delete: ${Work.describe(e)}"); load() } }
        }
    }

    override fun menuItems(row: Row?): List<MenuItem> = buildList {
        add(MenuItem("Write") { startActivity(ComposeActivity.intent(this@MessagesActivity, accountId)) })
        add(MenuItem("Fetch again") { load() })
        add(MenuItem("Older messages") { count += PAGE; load() })
        add(MenuItem("Folders") { startActivity(FoldersActivity.intent(this@MessagesActivity, accountId)) })
        if (Accounts.all(this@MessagesActivity).size > 1 || folder != "INBOX") {
            add(MenuItem("Mailboxes") { startActivity(Intent(this@MessagesActivity, AccountsActivity::class.java)) })
        }
    }

    companion object {
        private const val PAGE = 40
        private const val EXTRA_ACCOUNT = "account"
        private const val EXTRA_FOLDER = "folder"

        fun intent(context: Context, accountId: String, folder: String): Intent =
            Intent(context, MessagesActivity::class.java).putExtra(EXTRA_ACCOUNT, accountId).putExtra(EXTRA_FOLDER, folder)
    }
}
