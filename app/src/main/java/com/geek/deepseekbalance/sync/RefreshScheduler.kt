package com.geek.deepseekbalance.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.geek.deepseekbalance.data.RefreshInterval
import com.geek.deepseekbalance.data.SecureStorage

object RefreshScheduler {

    private const val JOB_ID = 4096

    fun cancel(context: Context) {
        val scheduler = context.applicationContext
            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
        scheduler?.cancel(JOB_ID)
    }

    fun syncSchedule(context: Context) {
        val appContext = context.applicationContext
        val storage = SecureStorage(appContext)
        val interval = storage.getRefreshInterval()
        val hasKey = !storage.getApiKey().isNullOrBlank()
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return

        if (!hasKey || interval == RefreshInterval.MANUAL || interval.millis <= 0L) {
            scheduler.cancel(JOB_ID)
            return
        }

        val component = ComponentName(appContext, RefreshJobService::class.java)
        val flexMs = minOf(30L * 60 * 1000L, interval.millis / 4L)

        val job = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(interval.millis, flexMs)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()

        scheduler.schedule(job)
    }
}
