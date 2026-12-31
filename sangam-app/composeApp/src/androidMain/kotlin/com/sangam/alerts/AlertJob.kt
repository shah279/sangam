package com.sangam.alerts

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.sangam.data.Repository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val JOB_ID = 1
private const val EVERY_MS = 60 * 60 * 1000L
private val WAKING_HOURS = 8..21

/** Looks for something worth an alert about once an hour, also after a restart. */
class AlertJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            val failed = try {
                checkAlerts(applicationContext)
                false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Sangam", "Alert check failed", e)
                true
            }
            jobFinished(params, failed)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Keeps the job in step with the settings, without restarting one that is already waiting. */
        fun sync(context: Context, wanted: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (!wanted) return scheduler.cancel(JOB_ID)
            if (scheduler.getPendingJob(JOB_ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, AlertJob::class.java))
                    .setPeriodic(EVERY_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}

private suspend fun checkAlerts(context: Context) {
    val store = AlertStore(context)
    val since = store.since
    val now = Clock.System.now()
    val local = now.toLocalDateTime(TimeZone.currentSystemDefault())
    if (since.isEmpty() || local.hour !in WAKING_HOURS || !Notifications.allowed(context)) return

    // Data only changes when the collector has run, so most checks end here.
    val update = "${Repository.lastRun()?.id}/${local.date}"
    if (update == store.checked) return

    findAlerts(Repository.alertData(), since, store.seen, now).forEach {
        Notifications.show(context, it)
        store.markShown(it, now)
    }
    store.checked = update
}
