package dev.e9.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import dev.e9.data.Account
import dev.e9.data.Accounts
import dev.e9.data.Secrets
import dev.e9.data.Security
import dev.e9.data.Server
import dev.e9.mail.Discovery
import dev.e9.mail.MailClient
import dev.e9.sync.Sync
import life.furrer.nine.core.ui.MenuItem
import java.util.UUID

/** Adding a mailbox — or changing one ([intent] with an account): the address and password,
 *  and then the servers, which Thunderbird's autodiscovery finds from the address. Every server
 *  setting can be changed by hand. "Check and save" logs in to both servers before anything is
 *  kept, so a wrong password or server is found here, not on the first message. */
class AddAccountActivity : ListScreen() {

    private val existing: Account? by lazy { intent.getStringExtra(EXTRA_ACCOUNT)?.let { Accounts.get(this, it) } }
    override val screenTitle: String get() = if (existing != null) "Mailbox" else "Add a mailbox"

    private var email = ""
    private var password = ""
    private var name = ""
    private var signature = ""
    private var imap: Server? = null
    private var smtp: Server? = null
    private var status = ""
    private var busy = false
    private var discoveredFor = ""
    private var editing: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing?.let {
            email = it.email; name = it.name; signature = it.signature; imap = it.imap; smtp = it.smtp
            password = Secrets.get(this, it.id).orEmpty()
            discoveredFor = it.email
        }
        refresh()
        if (existing == null && savedInstanceState == null) edit(ROW_EMAIL)
    }

    override fun buildRows(): List<Row> = buildList {
        add(Row("Address", email.ifBlank { "you@example.com" }, ROW_EMAIL, dim = email.isBlank()))
        add(Row("Password", if (password.isEmpty()) "the mailbox's password, or an app password" else "•".repeat(minOf(password.length, 12)), ROW_PASSWORD, dim = password.isEmpty()))
        add(Row("Your name", name.ifBlank { "on what you send (optional)" }, ROW_NAME, dim = name.isBlank()))
        add(Row("Incoming (IMAP)", imap?.toString() ?: "found from the address", ROW_IMAP, dim = imap == null))
        add(Row("Outgoing (SMTP)", smtp?.toString() ?: "found from the address", ROW_SMTP, dim = smtp == null))
        add(Row("Signature", signature.ifBlank { "—" }, ROW_SIGNATURE, dim = signature.isBlank()))
        add(Row(if (busy) status else "Check and save", if (busy) "" else status, ROW_SAVE))
    }

    override fun hint(row: Row?): String = when {
        busy -> status
        row?.key == ROW_SAVE -> "ok check and save · ‹ back"
        row?.key == ROW_IMAP || row?.key == ROW_SMTP -> "ok change · * find again · ‹ back"
        else -> "ok type · ‹ back"
    }

    override fun onOk(row: Row?) {
        if (busy) return
        when (val key = row?.key as? String) {
            ROW_SAVE -> save()
            null -> Unit
            else -> edit(key)
        }
    }

    private fun edit(key: String) {
        editing = key
        val intent = when (key) {
            ROW_EMAIL -> PromptActivity.intent(this, "Address", email, "The e-mail address of the mailbox.", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            ROW_PASSWORD -> PromptActivity.intent(this, "Password", "", "Gmail, Yahoo, iCloud and Outlook want an app password made in the account's security settings.", secret = true)
            ROW_NAME -> PromptActivity.intent(this, "Your name", name, "As it shows on what you send.")
            ROW_SIGNATURE -> PromptActivity.intent(this, "Signature", signature, "A line under what you write.")
            ROW_IMAP -> ServerActivity.intent(this, "Incoming (IMAP)", imap ?: Discovery.guess(email).first)
            ROW_SMTP -> ServerActivity.intent(this, "Outgoing (SMTP)", smtp ?: Discovery.guess(email).second)
            else -> return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST)
    }

    @Deprecated("Activity results, as NineActivity is a plain Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val key = editing
        editing = null
        if (requestCode != REQUEST || resultCode != RESULT_OK || data == null) {
            refresh()
            return
        }
        when (key) {
            ROW_EMAIL -> {
                email = data.getStringExtra(PromptActivity.EXTRA_TEXT).orEmpty().trim()
                if (existing == null && email.contains('@') && password.isEmpty()) {
                    refresh()
                    edit(ROW_PASSWORD)
                    return
                }
            }
            ROW_PASSWORD -> data.getStringExtra(PromptActivity.EXTRA_TEXT)?.let { password = it }
            ROW_NAME -> name = data.getStringExtra(PromptActivity.EXTRA_TEXT).orEmpty()
            ROW_SIGNATURE -> signature = data.getStringExtra(PromptActivity.EXTRA_TEXT).orEmpty()
            ROW_IMAP -> imap = ServerActivity.result(data)
            ROW_SMTP -> smtp = ServerActivity.result(data)
        }
        refresh()
        if (email.contains('@') && discoveredFor != email && (key == ROW_EMAIL || key == ROW_PASSWORD)) discover()
    }

    private fun discover() {
        val address = email
        busy = true
        status = "Looking up the servers for $address…"
        refresh()
        Work.run(this, { Discovery.discover(address) }) { result ->
            busy = false
            discoveredFor = address
            when (val found = result.getOrNull()) {
                is Discovery.Result.Found -> {
                    imap = found.imap
                    smtp = found.smtp
                    status = buildString {
                        append("servers from ${found.source}")
                        if (!found.trusted) append(" (unverified)")
                        if (found.oauthOnly) append(" · this provider may need an app password")
                    }
                }
                Discovery.Result.NotFound, null -> {
                    val (i, s) = Discovery.guess(address)
                    imap = imap ?: i
                    smtp = smtp ?: s
                    status = "no settings found: guessed, check them"
                }
                is Discovery.Result.Failed -> status = "couldn't look up: ${found.message}"
            }
            refresh()
        }
    }

    private fun save() {
        val i = imap
        val s = smtp
        when {
            !email.contains('@') -> { hintBar.setText("type the address first"); return }
            password.isEmpty() -> { hintBar.setText("type the password first"); return }
            i == null || s == null -> { discover(); return }
        }
        val account = Account(existing?.id ?: UUID.randomUUID().toString(), email, name, i!!, s!!, signature)
        busy = true
        status = "Logging in…"
        refresh()
        Work.run(this, { MailClient(account, password).check() }) { result ->
            busy = false
            result.onSuccess {
                Accounts.save(this, account)
                Secrets.put(this, account.id, password)
                Sync.schedule(this)
                finish()
            }.onFailure {
                android.util.Log.w("E9", "login to ${account.imap.host} / ${account.smtp.host} failed", it)
                status = "not saved: ${Work.describe(it)}"
                refresh()
            }
        }
    }

    override fun menuItems(row: Row?): List<MenuItem> = buildList {
        if (email.contains('@')) add(MenuItem("Find the servers again") { discoveredFor = ""; imap = null; smtp = null; discover() })
        existing?.let { a ->
            add(MenuItem("Remove this mailbox") {
                menuSheet.confirm("Remove ${a.email} from E9? Nothing is deleted on the server.", yes = "Remove", no = "Keep") {
                    Accounts.remove(this@AddAccountActivity, a.id)
                    Sync.schedule(this@AddAccountActivity)
                    finish()
                }
            })
        }
    }

    companion object {
        private const val REQUEST = 1
        private const val EXTRA_ACCOUNT = "account"
        private const val ROW_EMAIL = "email"
        private const val ROW_PASSWORD = "password"
        private const val ROW_NAME = "name"
        private const val ROW_IMAP = "imap"
        private const val ROW_SMTP = "smtp"
        private const val ROW_SIGNATURE = "signature"
        private const val ROW_SAVE = "save"

        fun intent(context: Context, accountId: String): Intent = Intent(context, AddAccountActivity::class.java).putExtra(EXTRA_ACCOUNT, accountId)
    }
}

/** One server's settings by hand: host, port, security, user name. */
class ServerActivity : ListScreen() {
    override val screenTitle: String get() = intent.getStringExtra(EXTRA_TITLE).orEmpty()
    private lateinit var server: Server
    private var editing: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        server = result(intent)!!
        super.onCreate(savedInstanceState)
    }

    override fun buildRows(): List<Row> = listOf(
        Row("Server", server.host, "host"),
        Row("Port", server.port.toString(), "port"),
        Row("Security", when (server.security) { Security.TLS -> "TLS"; Security.STARTTLS -> "STARTTLS"; Security.NONE -> "none (not safe)" }, "security"),
        Row("User name", server.username, "user"),
        Row("Done", "", "done"),
    )

    override fun hint(row: Row?) = if (row?.key == "security") "ok change · ‹ cancel" else if (row?.key == "done") "ok keep · ‹ cancel" else "ok type · ‹ cancel"

    override fun onOk(row: Row?) {
        when (row?.key) {
            "security" -> {
                val next = Security.entries[(server.security.ordinal + 1) % Security.entries.size]
                val port = when {
                    server.port in setOf(993, 143) -> if (next == Security.TLS) 993 else 143
                    server.port in setOf(465, 587, 25) -> if (next == Security.TLS) 465 else 587
                    else -> server.port
                }
                server = server.copy(security = next, port = port)
                refresh()
            }
            "done" -> {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_SERVER, server.toJson().toString()))
                finish()
            }
            "host" -> prompt("host", "Server", server.host, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            "port" -> prompt("port", "Port", server.port.toString(), InputType.TYPE_CLASS_NUMBER)
            "user" -> prompt("user", "User name", server.username, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        }
    }

    private fun prompt(key: String, title: String, value: String, type: Int) {
        editing = key
        @Suppress("DEPRECATION")
        startActivityForResult(PromptActivity.intent(this, title, value, inputType = type), 1)
    }

    @Deprecated("Activity results, as NineActivity is a plain Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val value = data?.getStringExtra(PromptActivity.EXTRA_TEXT)
        if (resultCode == RESULT_OK && value != null) {
            server = when (editing) {
                "host" -> server.copy(host = value.trim())
                "port" -> value.trim().toIntOrNull()?.let { server.copy(port = it) } ?: server
                "user" -> server.copy(username = value.trim())
                else -> server
            }
        }
        editing = null
        refresh()
    }

    override fun menuItems(row: Row?): List<MenuItem> = emptyList()

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SERVER = "server"

        fun intent(context: Context, title: String, server: Server): Intent =
            Intent(context, ServerActivity::class.java).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_SERVER, server.toJson().toString())

        fun result(data: Intent): Server? = data.getStringExtra(EXTRA_SERVER)?.let { Server.fromJson(org.json.JSONObject(it)) }
    }
}
