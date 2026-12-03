package dev.e9.ui

import android.content.Intent
import dev.e9.data.Account
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.sync.Sync
import life.furrer.nine.core.ui.MenuItem

/** E9's first screen: the mailboxes, each with its unread count in the inbox. OK opens a
 *  mailbox's inbox, `#` its folders; with one mailbox, E9 opens straight into its inbox. On
 *  coming back, every inbox is checked again (in the background). */
class AccountsActivity : ListScreen() {

    override val screenTitle = "Mail"
    private var checking = false
    private var openedSingle = false
    private val changed: () -> Unit = { refresh() }

    override fun onResume() {
        super.onResume()
        val accounts = Accounts.all(this)
        if (accounts.isEmpty()) return
        if (accounts.size == 1 && !openedSingle && intent.action == Intent.ACTION_MAIN) {
            openedSingle = true
            startActivity(MessagesActivity.intent(this, accounts[0].id, "INBOX"))
        }
        checkAll()
    }

    override fun listen(listener: () -> Unit) = Accounts.listen(changed)
    override fun unlisten(listener: () -> Unit) = Accounts.unlisten(changed)

    private fun checkAll() {
        if (checking) return
        checking = true
        hintBar.setText("checking…")
        Work.run(this, { Sync.checkAll(this) }) {
            checking = false
            refresh()
        }
    }

    override fun buildRows(): List<Row> {
        val store = MailStore.get(this)
        return Accounts.all(this).map { a ->
            val unread = store.unread(a.id)
            Row(title = a.name.ifBlank { a.email }, detail = (if (unread > 0) "$unread unread · " else "") + a.email, key = a.id)
        }
    }

    override fun emptyText() = "No mailbox yet.\n* → Add a mailbox."

    override fun hint(row: Row?): String = when {
        checking -> "checking…"
        row == null -> "* add a mailbox · hold * settings"
        else -> "ok inbox · # folders · * menu"
    }

    private fun account(row: Row?): Account? = (row?.key as? String)?.let { Accounts.get(this, it) }

    override fun onOpen(row: Row) {
        val a = account(row) ?: return
        startActivity(MessagesActivity.intent(this, a.id, "INBOX"))
    }

    override fun onHash(row: Row?) {
        val a = account(row) ?: return
        startActivity(FoldersActivity.intent(this, a.id))
    }

    override fun menuItems(row: Row?): List<MenuItem> = buildList {
        val a = account(row)
        if (a != null) add(MenuItem("Write") { startActivity(ComposeActivity.intent(this@AccountsActivity, a.id)) })
        add(MenuItem("Add a mailbox") { startActivity(Intent(this@AccountsActivity, AddAccountActivity::class.java)) })
        if (Accounts.all(this@AccountsActivity).isNotEmpty()) add(MenuItem("Check now") { checkAll() })
        if (a != null) add(MenuItem("Folders") { onHash(row) })
    }
}
