package dev.e9

import android.app.Application
import dev.e9.sync.Sync
import io.github.ninetailsflip.update.SetupChoices
import life.furrer.nine.core.KeyHelp
import life.furrer.nine.core.Nine
import life.furrer.nine.core.NineApp
import life.furrer.nine.core.NineSurface

class E9Application : Application() {
    override fun onCreate() {
        super.onCreate()
        Nine.init(e9App)
        SetupChoices.adopt(this)
        Sync.createChannel(this)
        Sync.schedule(this)
    }
}

private val e9App = NineApp(
    id = "e9",
    name = "E9",
    tagline = "E-mail on 9 keys",
    settingsActivity = SettingsActivity::class.java,
    websiteUrl = "https://github.com/NineTailsFlip/e9",
    sourceUrl = "https://github.com/NineTailsFlip/e9",
    trackerUrl = "https://github.com/NineTailsFlip/e9/issues",
    surfaces = listOf(
        NineSurface(
            id = "",
            name = "Mail",
            introText = """
                E9 is the e-mail of the Nine apps: several mailboxes, over IMAP and SMTP, on a
                keypad phone with no touchscreen.

                Add a mailbox with its address and password: E9 finds its servers the way
                Thunderbird does (the provider's own settings, Mozilla's database, the domain's
                mail record). Gmail, Yahoo, iCloud and Outlook want an app password, made in the
                account's security settings.

                The inbox opens first; * shows what you can do on each screen. New mail is checked
                in the background and shows as a notification.
            """.trimIndent(),
            keyMap = listOf(
                KeyHelp("OK", "Open, read"),
                KeyHelp("#", "Folders; in a list, read or unread"),
                KeyHelp("Clear", "Delete (into Trash)"),
                KeyHelp("*", "Menu: write, reply, forward, fetch again"),
                KeyHelp("Hold *", "Settings"),
                KeyHelp("Up / Down", "Move or scroll; Left / Right a page"),
            ),
        ),
    ),
)
