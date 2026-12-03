package app.k9mail.autodiscovery.autoconfig

import app.k9mail.autodiscovery.api.ConnectionSecurity
import app.k9mail.autodiscovery.api.ImapServerSettings
import app.k9mail.autodiscovery.api.SmtpServerSettings
import net.thunderbird.core.common.mail.toUserEmailAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** E9's check that Thunderbird's parser works as copied: Mozilla's ISPDB entry for Gmail (the
 *  sample in Thunderbird's own tests) gives Gmail's IMAP and SMTP servers. */
@RunWith(RobolectricTestRunner::class)
class E9AutoconfigTest {
    @Test
    fun gmailsIspdbEntryGivesItsServers() {
        val xml = javaClass.classLoader!!.getResourceAsStream("2022-11-19-googlemail.com.xml")
        val result = RealAutoconfigParser().parseSettings(xml, "someone@gmail.com".toUserEmailAddress())
        assertTrue(result.toString(), result is AutoconfigParserResult.Settings)
        val settings = result as AutoconfigParserResult.Settings
        val imap = settings.incomingServerSettings.first() as ImapServerSettings
        val smtp = settings.outgoingServerSettings.first() as SmtpServerSettings
        assertEquals("imap.gmail.com", imap.hostname.value)
        assertEquals(993, imap.port.value)
        assertEquals(ConnectionSecurity.TLS, imap.connectionSecurity)
        assertEquals("someone@gmail.com", imap.username)
        assertEquals("smtp.gmail.com", smtp.hostname.value)
    }
}
