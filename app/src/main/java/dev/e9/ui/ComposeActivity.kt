package dev.e9.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import dev.e9.data.Accounts
import dev.e9.data.Secrets
import dev.e9.mail.MailClient
import life.furrer.nine.core.ui.MenuItem

/** Writing a message from one mailbox: To, Cc, Subject, the text, Send. OK on a row types it;
 *  the text has a screen of its own ([TextActivity]). A reply or a forward arrives filled in.
 *  Back asks before throwing away what's written. */
class ComposeActivity : ListScreen() {

    // From another app's mailto: link there's no mailbox in the intent: the first one writes.
    private val accountId: String by lazy { intent.getStringExtra(EXTRA_ACCOUNT) ?: Accounts.all(this).firstOrNull()?.id.orEmpty() }
    override val screenTitle: String get() = "From ${Accounts.get(this, accountId)?.email.orEmpty()}"
    private var to = ""
    private var cc = ""
    private var subject = ""
    private var text = ""
    private var editing: String? = null
    private var sending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (accountId.isEmpty()) {
            startActivity(Intent(this, AddAccountActivity::class.java))
            finish()
            return
        }
        val mailto = intent.data?.takeIf { it.scheme == "mailto" }
        if (mailto != null && savedInstanceState == null) {
            val raw = mailto.toString().removePrefix("mailto:")
            intent.putExtra(ROW_TO, android.net.Uri.decode(raw.substringBefore('?')))
            val query = android.net.Uri.parse("x:?" + raw.substringAfter('?', ""))
            query.getQueryParameter("subject")?.let { intent.putExtra(ROW_SUBJECT, it) }
            query.getQueryParameter("body")?.let { intent.putExtra(ROW_TEXT, it) }
            query.getQueryParameter("cc")?.let { intent.putExtra(ROW_CC, it) }
        }
        val s = savedInstanceState
        to = s?.getString(ROW_TO) ?: intent.getStringExtra(ROW_TO).orEmpty()
        cc = s?.getString(ROW_CC) ?: intent.getStringExtra(ROW_CC).orEmpty()
        subject = s?.getString(ROW_SUBJECT) ?: intent.getStringExtra(ROW_SUBJECT).orEmpty()
        text = s?.getString(ROW_TEXT) ?: intent.getStringExtra(ROW_TEXT).orEmpty()
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(ROW_TO, to); outState.putString(ROW_CC, cc)
        outState.putString(ROW_SUBJECT, subject); outState.putString(ROW_TEXT, text)
    }

    override fun buildRows(): List<Row> = listOf(
        Row("To", to.ifBlank { "address, or several separated by commas" }, ROW_TO, dim = to.isBlank()),
        Row("Cc", cc.ifBlank { "—" }, ROW_CC, dim = cc.isBlank()),
        Row("Subject", subject.ifBlank { "—" }, ROW_SUBJECT, dim = subject.isBlank()),
        Row("Text", text.trim().lineSequence().firstOrNull()?.ifBlank { null } ?: if (text.isBlank()) "—" else "…", ROW_TEXT, dim = text.isBlank()),
        Row(if (sending) "Sending…" else "Send", "", ROW_SEND),
    )

    override fun hint(row: Row?): String = when (row?.key) {
        ROW_SEND -> if (sending) "sending…" else "ok send · ‹ back"
        else -> "ok type · ‹ back"
    }

    override fun onOk(row: Row?) {
        when (row?.key) {
            ROW_TO -> edit(ROW_TO, "To", to, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            ROW_CC -> edit(ROW_CC, "Cc", cc, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            ROW_SUBJECT -> edit(ROW_SUBJECT, "Subject", subject, null)
            ROW_TEXT -> {
                editing = ROW_TEXT
                @Suppress("DEPRECATION")
                startActivityForResult(TextActivity.intent(this, text), REQUEST)
            }
            ROW_SEND -> send()
        }
    }

    private fun edit(row: String, title: String, value: String, inputType: Int?) {
        editing = row
        @Suppress("DEPRECATION")
        startActivityForResult(PromptActivity.intent(this, title, value, inputType = inputType), REQUEST)
    }

    @Deprecated("Activity results, as NineActivity is a plain Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val value = data?.getStringExtra(PromptActivity.EXTRA_TEXT)
        if (requestCode == REQUEST && resultCode == RESULT_OK && value != null) {
            when (editing) {
                ROW_TO -> to = value
                ROW_CC -> cc = value
                ROW_SUBJECT -> subject = value
                ROW_TEXT -> text = value
            }
        }
        editing = null
        refresh()
    }

    private fun send() {
        if (sending) return
        if (to.isBlank()) {
            hintBar.setText("who is it to? · ‹ back")
            return
        }
        val account = Accounts.get(this, accountId) ?: return
        val password = Secrets.get(this, accountId) ?: return
        sending = true
        refresh()
        Work.run(this, {
            MailClient(account, password).send(to, cc, subject, text, intent.getStringExtra(EXTRA_IN_REPLY_TO), intent.getStringExtra(EXTRA_REFERENCES))
        }) { result ->
            sending = false
            result.onSuccess { finish() }.onFailure {
                refresh()
                hintBar.setText("not sent: ${Work.describe(it)}")
            }
        }
    }

    override fun menuItems(row: Row?): List<MenuItem> = listOf(
        MenuItem("Send") { send() },
        MenuItem("Throw it away") { finish() },
    )

    private fun confirmLeave() {
        if (to.isBlank() && subject.isBlank() && text.isBlank()) return finish()
        menuSheet.confirm("Throw away this message?", yes = "Throw away", no = "Keep writing") { finish() }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && !menuSheet.isShown && event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            confirmLeave()
            return true
        }
        if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP && !menuSheet.isShown) return true
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val REQUEST = 1
        private const val EXTRA_ACCOUNT = "account"
        private const val EXTRA_IN_REPLY_TO = "inReplyTo"
        private const val EXTRA_REFERENCES = "references"
        private const val ROW_TO = "to"
        private const val ROW_CC = "cc"
        private const val ROW_SUBJECT = "subject"
        private const val ROW_TEXT = "text"
        private const val ROW_SEND = "send"

        fun intent(
            context: Context,
            accountId: String,
            to: String = "",
            cc: String = "",
            subject: String = "",
            text: String = "",
            inReplyTo: String? = null,
            references: String? = null,
        ): Intent = Intent(context, ComposeActivity::class.java)
            .putExtra(EXTRA_ACCOUNT, accountId)
            .putExtra(ROW_TO, to).putExtra(ROW_CC, cc).putExtra(ROW_SUBJECT, subject).putExtra(ROW_TEXT, text)
            .putExtra(EXTRA_IN_REPLY_TO, inReplyTo).putExtra(EXTRA_REFERENCES, references)
    }
}
