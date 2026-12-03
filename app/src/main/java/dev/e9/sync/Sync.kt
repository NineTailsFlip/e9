package dev.e9.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import dev.e9.R
import dev.e9.data.Account
import dev.e9.data.Accounts
import dev.e9.data.MailStore
import dev.e9.data.Secrets
import dev.e9.mail.MailClient
import dev.e9.ui.MessagesActivity
import java.util.concurrent.Executors

/** E9's settings that aren't per mailbox. */
object Prefs {
    private const val PREFS = "e9_prefs"
    const val KEY_INTERVAL = "check_minutes"
    val INTERVAL_CHOICES = listOf(0, 15, 30, 60, 180)

    /** How often the inboxes are checked in the background, in minutes; 0: never. */
    fun interval(context: Context): Int = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_INTERVAL, 30)

    fun setInterval(context: Context, minutes: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_INTERVAL, minutes).apply()
        Sync.schedule(context)
    }
}

/** The background check: every [Prefs.interval] minutes, with a network, each mailbox's inbox is
 *  asked for messages above the highest UID already told about; new ones become one
 *  notification per mailbox. The first check of a mailbox only notes where it stands. */
object Sync {
    private const val JOB_ID = 9_001
    const val CHANNEL = "new_mail"
    private const val INBOX = "INBOX"
    private val executor = Executors.newSingleThreadExecutor()

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "New mail", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val minutes = Prefs.interval(context)
        if (minutes == 0 || Accounts.all(context).isEmpty()) {
            scheduler.cancel(JOB_ID)
            return
        }
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, SyncJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(minutes * 60_000L)
                .setPersisted(true)
                .build(),
        )
    }

    /** Checks every mailbox now; blocking. Returns how many new messages were found. */
    fun checkAll(context: Context): Int = Accounts.all(context).sumOf { runCatching { check(context, it) }.getOrDefault(0) }

    fun check(context: Context, account: Account): Int {
        val password = Secrets.get(context, account.id) ?: return 0
        val store = MailStore.get(context)
        val client = MailClient(account, password)
        val known = store.seenUid(account.id, INBOX)
        val page = client.headers(INBOX, 30)
        store.putHeaders(account.id, INBOX, page)
        val newest = page.maxOfOrNull { it.uid } ?: return 0
        if (known == 0L) {
            store.setSeenUid(account.id, INBOX, newest)
            return 0
        }
        val fresh = page.filter { it.uid > known && !it.seen }
        store.setSeenUid(account.id, INBOX, maxOf(known, newest))
        if (fresh.isNotEmpty()) notify(context, account, fresh.size, fresh.first().from, fresh.first().subject)
        return fresh.size
    }

    private fun notify(context: Context, account: Account, count: Int, from: String, subject: String) {
        val open = PendingIntent.getActivity(
            context, account.id.hashCode(), MessagesActivity.intent(context, account.id, INBOX),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (count == 1) from.ifBlank { account.email } else "$count new · ${account.email}"
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(title)
            .setContentText(if (count == 1) subject else "$from: $subject")
            .setSubText(account.email)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_EMAIL)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(account.id.hashCode(), n)
    }

    fun runAsync(work: () -> Unit) = executor.execute(work)
}

class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Sync.runAsync {
            Sync.checkAll(this)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** After a reboot (the job is persisted, but a change of interval or accounts reschedules it). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Sync.schedule(context)
    }
}
