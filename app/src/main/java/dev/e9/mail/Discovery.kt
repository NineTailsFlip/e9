package dev.e9.mail

import app.k9mail.autodiscovery.api.AuthenticationType
import app.k9mail.autodiscovery.api.AutoDiscoveryResult
import app.k9mail.autodiscovery.api.ConnectionSecurity
import app.k9mail.autodiscovery.api.ImapServerSettings
import app.k9mail.autodiscovery.api.SmtpServerSettings
import app.k9mail.autodiscovery.service.RealAutoDiscoveryRegistry
import app.k9mail.autodiscovery.service.RealAutoDiscoveryService
import dev.e9.data.Security
import dev.e9.data.Server
import kotlinx.coroutines.runBlocking
import net.thunderbird.core.common.mail.toUserEmailAddress
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Finding a mailbox's servers from its address alone, with Thunderbird's autodiscovery (the
 *  `autodiscovery` module): the provider's own autoconfig, Mozilla's ISP database, the domain's
 *  MX record. What comes back is the IMAP and SMTP servers, or why there's none. */
object Discovery {

    sealed interface Result {
        data class Found(val imap: Server, val smtp: Server, val source: String, val trusted: Boolean, val oauthOnly: Boolean) : Result
        data object NotFound : Result
        data class Failed(val message: String) : Result
    }

    /** Blocking: call it off the main thread. */
    fun discover(email: String): Result {
        val address = runCatching { email.trim().toUserEmailAddress() }.getOrElse { return Result.Failed("not an e-mail address") }
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        return try {
            val registry = RealAutoDiscoveryRegistry(RealAutoDiscoveryRegistry.createDefaultAutoDiscoveries(client))
            when (val result = runBlocking { RealAutoDiscoveryService(registry).discover(address) }) {
                is AutoDiscoveryResult.Settings -> {
                    val imap = result.incomingServerSettings as? ImapServerSettings
                    val smtp = result.outgoingServerSettings as? SmtpServerSettings
                    if (imap == null || smtp == null) {
                        Result.NotFound
                    } else {
                        val oauthOnly = AuthenticationType.OAuth2 in imap.authenticationTypes && imap.authenticationTypes.size == 1
                        Result.Found(
                            imap = Server(imap.hostname.value, imap.port.value, imap.connectionSecurity.toSecurity(), imap.username),
                            smtp = Server(smtp.hostname.value, smtp.port.value, smtp.connectionSecurity.toSecurity(), smtp.username),
                            source = result.source,
                            trusted = result.isTrusted,
                            oauthOnly = oauthOnly,
                        )
                    }
                }
                AutoDiscoveryResult.NoUsableSettingsFound -> Result.NotFound
                is AutoDiscoveryResult.NetworkError -> Result.Failed("no connection: ${result.exception.message}")
                is AutoDiscoveryResult.UnexpectedException -> Result.Failed(result.exception.message ?: "error")
            }
        } finally {
            client.dispatcher.executorService.shutdown()
        }
    }

    private fun ConnectionSecurity.toSecurity() = when (this) {
        ConnectionSecurity.TLS -> Security.TLS
        ConnectionSecurity.StartTLS -> Security.STARTTLS
    }

    /** The usual guess when nothing is found: imap.<domain> 993 TLS, smtp.<domain> 465 TLS. */
    fun guess(email: String): Pair<Server, Server> {
        val domain = email.substringAfter('@', "").lowercase()
        return Server("imap.$domain", 993, Security.TLS, email) to Server("smtp.$domain", 465, Security.TLS, email)
    }
}
