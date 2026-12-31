package com.example.nexaid

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class SyncIncidentWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = NexAidDatabase.getInstance(applicationContext).incidentDao()
        val pendingIncidents = dao.getPendingSyncIncidents()

        if (pendingIncidents.isEmpty()) {
            return Result.success()
        }

        // Backend abhi offline/unconfigured hai, isliye rows PENDING hi rahengi
        if (!REMOTE_SYNC_ENABLED) {
            return Result.success()
        }

        var hasFailure = false

        for (incident in pendingIncidents) {
            val uploaded = try {
                uploadIncidentToServer(incident)
            } catch (e: Exception) {
                false
            }

            if (uploaded) {
                dao.updateSyncStatus(
                    incidentId = incident.incidentId,
                    status = IncidentEntity.SYNC_SYNCED,
                    syncedAtMs = System.currentTimeMillis()
                )
            } else {
                dao.updateSyncStatus(
                    incidentId = incident.incidentId,
                    status = IncidentEntity.SYNC_FAILED,
                    syncedAtMs = null
                )
                hasFailure = true
            }
        }

        return if (hasFailure && runAttemptCount < MAX_RETRIES) {
            Result.retry()
        } else if (hasFailure) {
            Result.failure()
        } else {
            Result.success()
        }
    }

    private suspend fun uploadIncidentToServer(incident: IncidentEntity): Boolean {
        // TODO: Future backend POST call yahan add karna
        return false
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "nexaid_sync_incidents"
        private const val REMOTE_SYNC_ENABLED = false
        private const val MAX_RETRIES = 3

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncIncidentWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}