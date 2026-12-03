package dev.e9

import dev.e9.data.Account
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.data.Security
import dev.e9.data.Server
import dev.e9.mail.Discovery
import dev.e9.mail.Header
import dev.e9.mail.MailClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class E9Test {
    private val context = RuntimeEnvironment.getApplication()
    private val account = Account(
        "a1", "me@example.com", "Me",
        Server("imap.example.com", 993, Security.TLS, "me@example.com"),
        Server("smtp.example.com", 587, Security.STARTTLS, "me"),
        "— sent from a keypad",
    )

    @Test
    fun aMailboxIsKeptAndReadBack() {
        Accounts.save(context, account)
        assertEquals(account, Accounts.get(context, "a1"))
        Accounts.save(context, account.copy(name = "Mark"))
        assertEquals(listOf("Mark"), Accounts.all(context).map { it.name })
    }

    @Test
    fun withNothingFoundTheUsualServersAreGuessed() {
        val (imap, smtp) = Discovery.guess("x@Mail.EE")
        assertEquals(Server("imap.mail.ee", 993, Security.TLS, "x@Mail.EE"), imap)
        assertEquals("smtp.mail.ee", smtp.host)
    }

    @Test
    fun theInboxComesFirstAndTrashNearTheEnd() {
        val names = listOf("Projects", "[Gmail]/Trash", "INBOX", "Sent", "Drafts", "Spam", "Корзина")
        val sorted = names.sortedBy { MailClient.folderRank(it) }
        assertEquals("INBOX", sorted.first())
        assertEquals(listOf("Drafts", "Sent", "Spam"), sorted.subList(1, 4))
        assertEquals("Projects", sorted.last())
        assertEquals("Inbox", MailClient.labelFor("INBOX"))
        assertEquals("Trash", MailClient.labelFor("[Gmail]/Trash"))
    }

    @Test
    fun htmlBecomesReadableText() {
        val text = MailClient.htmlToText("<html><head><style>p{color:red}</style></head><body><p>Hello</p><p>World &amp; you</p><img src=x></body></html>")
        assertTrue(text, text.startsWith("Hello"))
        assertTrue(text, text.contains("World & you"))
        assertFalse(text, text.contains("color"))
    }

    @Test
    fun theStoreCountsUnreadAndForgetsAMailbox() {
        val store = MailStore.get(context)
        store.putHeaders("a1", "INBOX", listOf(header(1, seen = false), header(2, seen = true), header(3, seen = false)))
        assertEquals(2, store.unread("a1"))
        store.markSeen("a1", "INBOX", 1, true)
        assertEquals(1, store.unread("a1"))
        assertEquals(listOf(3L, 2L, 1L), store.headers("a1", "INBOX").map { it.uid })
        store.forgetAccount("a1")
        assertEquals(0, store.headers("a1", "INBOX").size)
    }

    private fun header(uid: Long, seen: Boolean) = Header(uid, "Someone", "s@example.com", "me", "Subject $uid", uid * 1000, seen, false, false)
}
