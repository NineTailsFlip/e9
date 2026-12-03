# E9 — E-mail on 9 keys

[![Build](https://github.com/NineTailsFlip/e9/actions/workflows/build.yml/badge.svg)](https://github.com/NineTailsFlip/e9/actions/workflows/build.yml)

E-mail for Android phones with a keypad and no touchscreen: several mailboxes over IMAP and SMTP,
in the look of NineTailsFlip's Nine apps.

## Features

- **Several mailboxes.** The first screen lists them with their unread counts; with one, E9 opens
  straight into its inbox.
- **Setup from the address.** Type the address and the password: E9 finds the servers with
  Thunderbird for Android's autodiscovery — the provider's own autoconfig, Mozilla's ISP database,
  the domain's MX record — then logs in to both servers before saving. Every setting can be changed
  by hand. Gmail, Yahoo, iCloud and Outlook want an app password.
- **Reading.** Folders (inbox first, then drafts, sent, spam, trash), the newest messages of each,
  the text (HTML turned into text, images left out) and the names of attachments.
- **Writing.** To, Cc, Subject and the text; reply, reply all, forward with the original quoted;
  a signature per mailbox; a copy goes to Sent. `mailto:` links from other apps open here.
- **New mail.** Checked in the background (every 15 min to 3 h, or never), one notification per mailbox.
- **Passwords** are encrypted with a key kept in Android's keystore; nothing leaves the phone but
  the mail itself.
- Updates come through the phone's Settings → Updates.

## Keys

| Key | What it does |
|---|---|
| OK | Open a mailbox, a folder, a message; in a form, type the row |
| `#` | A mailbox's folders; in a message list, read / unread |
| Clear | Delete a message (into Trash), after a question |
| `*` | Menu: write, reply, forward, fetch again, older messages |
| Hold `*` | Settings: mailboxes, how often to check |
| Up / Down, Left / Right | Move or scroll; a page |

In the text of a message OK is a new line; the Menu key keeps the text.

## Building

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :autodiscovery:testDebugUnitTest :app:lintDebug
```

Gradle needs JDK 17–21. `nine-core/` is a git submodule (`git submodule update --init`).
CI is NineTailsFlip's shared workflow: tests and lint on every push, and on a tag `v<versionName>`
a release signed with the organization's key, with the `update.json` Settings → Updates reads.

## Project structure

| Path | What's there |
|---|---|
| `app/src/main/java/dev/e9/ui/` | The screens: `AccountsActivity` (first screen), `FoldersActivity`, `MessagesActivity`, `ReadActivity`, `ComposeActivity`, `TextActivity`, `AddAccountActivity`, `ServerActivity`, `PromptActivity` |
| `app/src/main/java/dev/e9/mail/` | `MailClient` (IMAP/SMTP through Jakarta Mail), `Discovery` (Thunderbird's autodiscovery) |
| `app/src/main/java/dev/e9/data/` | `Accounts`, `Secrets` (passwords in the keystore), `MailStore` (SQLite cache of message lists) |
| `app/src/main/java/dev/e9/sync/` | The background check and its notifications |
| `autodiscovery/` | Thunderbird for Android's mail server autodiscovery, Apache-2.0 — see `autodiscovery/NOTICE` |
| `nine-core/` | The Nine suite's UI |

## License

GPL-3.0 (LICENSE). `autodiscovery/` is Thunderbird for Android's code under the Apache License 2.0
(`autodiscovery/LICENSE`, `autodiscovery/NOTICE`). IMAP and SMTP are Jakarta Mail for Android
(EPL-2.0 / GPL-2.0 with Classpath Exception).
