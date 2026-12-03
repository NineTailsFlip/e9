package dev.e9

import android.content.Intent
import dev.e9.data.Accounts
import dev.e9.sync.Prefs
import dev.e9.ui.AddAccountActivity
import life.furrer.nine.core.NineSurface
import life.furrer.nine.core.settings.NineSettingsActivity
import life.furrer.nine.core.settings.SettingsScreen

/** E9's Settings: the mailboxes (each opens to change or remove it; add another) and how often
 *  new mail is checked. Theme, Backup and About come from nine-core; Backup holds these settings,
 *  not the mailboxes' passwords, which never leave the phone's keystore. */
class SettingsActivity : NineSettingsActivity() {

    override fun buildAppSections(screen: SettingsScreen, surface: NineSurface) {
        screen.section("Mailboxes") {
            Accounts.all(this@SettingsActivity).forEach { a ->
                action(a.email, value = { a.imap.host }) {
                    startActivity(AddAccountActivity.intent(this@SettingsActivity, a.id))
                }
            }
            action("Add a mailbox") { startActivity(Intent(this@SettingsActivity, AddAccountActivity::class.java)) }
        }
        screen.section("New mail") {
            choice(
                label = "Check every",
                options = { Prefs.INTERVAL_CHOICES },
                get = { Prefs.interval(this@SettingsActivity) },
                set = { it?.let { minutes -> Prefs.setInterval(this@SettingsActivity, minutes) } },
                render = { if (it == 0) "never (only when E9 is open)" else if (it < 60) "$it min" else "${it / 60} h" },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }
}
