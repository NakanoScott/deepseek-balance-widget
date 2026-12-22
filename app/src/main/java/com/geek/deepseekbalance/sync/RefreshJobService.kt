package com.geek.deepseekbalance.sync

import android.app.job.JobParameters
import android.app.job.JobService
import com.geek.deepseekbalance.data.BalanceRepository

class RefreshJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        BalanceRepository.refreshAsync(applicationContext, isManual = false) {
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        return false
    }
}
