package io.kyrenaios.shixian

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.GeofencingEvent
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

object Schedule {
    private const val HOURLY = 1
    private const val RETRY = 2

    fun start(context: Context) {
        nextHour(context)
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(HOURLY) == null) jobs.schedule(
            job(context, HOURLY).setPeriodic(3_600_000).setPersisted(true).build())
    }

    fun stop(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancelAll()
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(own(context, OwnEvents.HOUR))
        alarms.cancel(own(context, OwnEvents.CHECK))
        Tracker.stop(context)
    }

    /** RTC without WAKEUP: if the phone sleeps through the hour, the redraw happens when it next wakes. */
    fun nextHour(context: Context) {
        val at = ZonedDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, own(context, OwnEvents.HOUR))
        else alarms.set(AlarmManager.RTC, at, own(context, OwnEvents.HOUR))
    }

    fun checkAt(context: Context, at: Long) = context.getSystemService(AlarmManager::class.java)
        .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, own(context, OwnEvents.CHECK))

    /** Runs once as soon as there is a network again. */
    fun retryOnline(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(RETRY) == null) jobs.schedule(job(context, RETRY).setMinimumLatency(60_000).build())
    }

    private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, RefreshJob::class.java))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)

    private fun own(context: Context, action: String) = PendingIntent.getBroadcast(
        context, 0, Intent(context, OwnEvents::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
}

class RefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        app.work { try { Tracker.refresh(this) } finally { jobFinished(params, false) } }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}

class SystemEvents : BroadcastReceiver() {
    private val expected = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
        Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in expected) return
        context.app.work(this) {
            Schedule.start(context)
            context.app.wordsChanged()
            Tracker.refresh(context)
        }
    }
}

class OwnEvents : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.app.work(this) {
        when (intent.action) {
            HOUR -> {
                Schedule.nextHour(context)
                context.app.wordsChanged()
                Tracker.refresh(context)
            }
            CHECK -> Tracker.locate(context)
            FENCE -> GeofencingEvent.fromIntent(intent)?.let { if (!it.hasError()) Tracker.left(context, it.triggeringLocation) }
        }
    }

    companion object {
        const val HOUR = "hour"
        const val CHECK = "check"
        const val FENCE = "fence"
    }
}
