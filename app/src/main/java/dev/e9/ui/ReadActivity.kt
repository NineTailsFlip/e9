package dev.e9.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.data.Secrets
import dev.e9.mail.Body
import dev.e9.mail.Header
import dev.e9.mail.MailClient
import life.furrer.nine.core.ui.Dimens
import life.furrer.nine.core.ui.HintBar
import life.furrer.nine.core.ui.LongPressKey
import life.furrer.nine.core.ui.MenuItem
import life.furrer.nine.core.ui.MenuSheet
import life.furrer.nine.core.ui.NineActivity
import life.furrer.nine.core.ui.Palette
import life.furrer.nine.core.ui.dp
import java.util.Date

/** One message, as text: who it's from and to, when, the subject, then the text (HTML turned
 *  into text; images left out) and the names of its attachments. Up/Down scroll a few lines,
 *  Left/Right a page; `*`: reply, reply all, forward, delete, mark unread. */
class ReadActivity : NineActivity() {

    private val accountId: String by lazy { intent.getStringExtra(EXTRA_ACCOUNT)!! }
    private val folder: String by lazy { intent.getStringExtra(EXTRA_FOLDER)!! }
    private val uid: Long by lazy { intent.getLongExtra(EXTRA_UID, 0) }
    private lateinit var scroll: ScrollView
    private lateinit var head: TextView
    private lateinit var text: TextView
    private lateinit var hintBar: HintBar
    private lateinit var menuSheet: MenuSheet
    private var body: Body? = null
    private val starKey = LongPressKey(::openMenu) {}

    private fun header(): Header? = MailStore.get(this).headers(accountId, folder).firstOrNull { it.uid == uid }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        head = TextView(this).apply {
            textSize = 14f
            setTextColor(Palette.GRAY_DIM)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(10), dp(Dimens.SIDE_PADDING_DP), dp(8))
        }
        text = TextView(this).apply {
            textSize = 17f
            setTextColor(Palette.WHITE)
            setLineSpacing(0f, 1.15f)
            setPadding(dp(Dimens.SIDE_PADDING_DP), dp(4), dp(Dimens.SIDE_PADDING_DP), dp(24))
            setTextIsSelectable(false)
        }
        scroll = ScrollView(this).apply {
            isFocusable = false
            addView(LinearLayout(this@ReadActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(head)
                addView(View(this@ReadActivity).apply { setBackgroundColor(Palette.GRAY_FAINT) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
                addView(text)
            })
        }
        hintBar = HintBar(this)
        menuSheet = MenuSheet(this)
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Palette.BLACK)
            addView(LinearLayout(this@ReadActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(hintBar)
            })
            addView(menuSheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
        showHead()
        text.text = "Fetching the message…"
        hintBar.setText("‹ back")
        load()
    }

    private fun showHead() {
        val h = header() ?: return
        val date = DateFormat.getMediumDateFormat(this).format(Date(h.date)) + " " + DateFormat.getTimeFormat(this).format(Date(h.date))
        head.text = buildString {
            appendLine(h.subject.ifBlank { "(no subject)" })
            appendLine("From ${h.from}${if (h.fromAddress.isNotBlank() && h.fromAddress != h.from) " <${h.fromAddress}>" else ""}")
            if (h.to.isNotBlank()) appendLine("To ${h.to}")
            body?.cc?.takeIf { it.isNotBlank() }?.let { appendLine("Cc $it") }
            append(date)
        }
    }

    private fun client(): MailClient? {
        val account = Accounts.get(this, accountId) ?: return null
        val password = Secrets.get(this, accountId) ?: return null
        return MailClient(account, password)
    }

    private fun load() {
        val client = client() ?: return
        Work.run(this, { client.body(folder, uid) }) { result ->
            result.onSuccess { b ->
                body = b
                showHead()
                text.text = buildString {
                    append(b.text)
                    if (b.attachments.isNotEmpty()) append("\n\nAttached: ${b.attachments.joinToString(", ")}")
                }
                hintBar.setText("↑↓ scroll · * reply, forward, delete · ‹ back")
            }.onFailure { text.text = "Couldn't fetch the message: ${Work.describe(it)}" }
        }
    }

    private fun openMenu() {
        val h = header()
        menuSheet.show(buildList {
            if (h != null) {
                add(MenuItem("Reply") { reply(all = false) })
                add(MenuItem("Reply all") { reply(all = true) })
                add(MenuItem("Forward") { forward() })
                add(MenuItem("Mark unread") { markUnread() })
                add(MenuItem("Delete") { delete() })
            }
        })
    }

    private fun quoted(): String {
        val h = header() ?: return ""
        val b = body?.text ?: return ""
        val date = DateFormat.getMediumDateFormat(this).format(Date(h.date))
        return "\n\nOn $date, ${h.from} wrote:\n" + b.lineSequence().joinToString("\n") { "> $it" }
    }

    private fun reply(all: Boolean) {
        val h = header() ?: return
        val me = Accounts.get(this, accountId)?.email.orEmpty()
        val cc = if (all) {
            (h.to.split(",") + (body?.cc ?: "").split(",")).map { it.trim() }.filter { it.isNotBlank() && !it.contains(me, true) }.joinToString(", ")
        } else ""
        val subject = h.subject.let { if (it.startsWith("Re:", true)) it else "Re: $it" }
        startActivity(ComposeActivity.intent(this, accountId, to = h.fromAddress.ifBlank { h.from }, cc = cc, subject = subject, text = quoted(), inReplyTo = body?.messageId, references = body?.references))
    }

    private fun forward() {
        val h = header() ?: return
        val subject = h.subject.let { if (it.startsWith("Fwd:", true)) it else "Fwd: $it" }
        val text = "\n\n---------- Forwarded message ----------\nFrom: ${h.from} <${h.fromAddress}>\nSubject: ${h.subject}\n\n${body?.text.orEmpty()}"
        startActivity(ComposeActivity.intent(this, accountId, subject = subject, text = text))
    }

    private fun markUnread() {
        val client = client() ?: return
        MailStore.get(this).markSeen(accountId, folder, uid, false)
        Work.run(this, { client.setFlag(folder, uid, javax.mail.Flags.Flag.SEEN, false) }) { finish() }
    }

    private fun delete() {
        val h = header() ?: return
        menuSheet.confirm("Delete “${h.subject.ifBlank { "(no subject)" }}”? It goes to Trash.", yes = "Delete", no = "Keep") {
            val client = client() ?: return@confirm
            MailStore.get(this).removeMessage(accountId, folder, uid)
            Work.run(this, { client.delete(folder, uid) }) { finish() }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (menuSheet.interceptKeyEvent(event)) return true
        if (event.keyCode == KeyEvent.KEYCODE_STAR) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> starKey.onDown(event.repeatCount)
                KeyEvent.ACTION_UP -> starKey.onUp()
            }
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
            else -> super.dispatchKeyEvent(event)
        }
        val line = text.lineHeight
        val page = scroll.height - line * 2
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> scroll.smoothScrollBy(0, -line * 3)
            KeyEvent.KEYCODE_DPAD_DOWN -> scroll.smoothScrollBy(0, line * 3)
            KeyEvent.KEYCODE_DPAD_LEFT -> scroll.smoothScrollBy(0, -page)
            KeyEvent.KEYCODE_DPAD_RIGHT -> scroll.smoothScrollBy(0, page)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        starKey.reset()
    }

    companion object {
        private const val EXTRA_ACCOUNT = "account"
        private const val EXTRA_FOLDER = "folder"
        private const val EXTRA_UID = "uid"

        fun intent(context: Context, accountId: String, folder: String, uid: Long): Intent =
            Intent(context, ReadActivity::class.java).putExtra(EXTRA_ACCOUNT, accountId).putExtra(EXTRA_FOLDER, folder).putExtra(EXTRA_UID, uid)
    }
}
