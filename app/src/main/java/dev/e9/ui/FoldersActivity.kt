package dev.e9.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.data.Secrets
import dev.e9.mail.MailClient
import life.furrer.nine.core.ui.MenuItem

/** A mailbox's folders, inbox first, then drafts, sent, spam, trash and the rest, with unread
 *  counts. Shown from the last fetch at once, then fetched again. */
class FoldersActivity : ListScreen() {

    override val screenTitle: String get() = Accounts.get(this, accountId)?.email ?: "Folders"
    private val accountId: String by lazy { intent.getStringExtra(EXTRA_ACCOUNT)!! }
    private var loading = false
    private var error: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        load()
    }

    private fun load() {
        val account = Accounts.get(this, accountId) ?: return finish()
        val password = Secrets.get(this, accountId) ?: run { error = "no password saved"; return }
        loading = true
        refresh()
        Work.run(this, { MailClient(account, password).folders() }) { result ->
            loading = false
            result.onSuccess { list ->
                MailStore.get(this).putFolders(accountId, list.map { Triple(it.name, it.label, it.unread to it.total) })
                error = null
            }.onFailure { error = Work.describe(it) }
            refresh()
        }
    }

    override fun buildRows(): List<Row> = MailStore.get(this).folders(accountId).map { (name, label, counts) ->
        val (unread, total) = counts
        val detail = when {
            unread > 0 -> "$unread unread of $total"
            total >= 0 -> "$total messages"
            else -> ""
        }
        Row(label, detail, name)
    }

    override fun emptyText() = if (loading) "Fetching the folders…" else error ?: "No folders."

    override fun hint(row: Row?): String = error?.let { "couldn't fetch: $it" } ?: if (loading) "fetching…" else "ok open · ‹ back"

    override fun onOpen(row: Row) {
        startActivity(MessagesActivity.intent(this, accountId, row.key as String))
    }

    override fun menuItems(row: Row?): List<MenuItem> = listOf(MenuItem("Fetch again") { load() })

    companion object {
        private const val EXTRA_ACCOUNT = "account"
        fun intent(context: Context, accountId: String): Intent = Intent(context, FoldersActivity::class.java).putExtra(EXTRA_ACCOUNT, accountId)
    }
}
