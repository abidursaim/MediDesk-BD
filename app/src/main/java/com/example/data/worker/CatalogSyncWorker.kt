package com.example.data.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.DEFAULT_REMOTE_CATALOG_URL
import com.example.data.remote.RemoteCatalogSyncClient
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that downloads and batch-upserts the remote Bangladesh
 * medicine catalog JSON into Room every 48 hours (and on first launch if empty).
 */
class CatalogSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getInstance(applicationContext).medicineDao()
        val settingsStore = SettingsStore(applicationContext)
        val settings = settingsStore.settingsFlow.first()

        val configuredUrl = inputData.getString(KEY_REMOTE_URL)
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) && !it.endsWith("/data/medicines.json", ignoreCase = true) }
            ?: settings.remoteCatalogUrl
                .trim()
                .takeIf { it.startsWith("https://", ignoreCase = true) && !it.endsWith("/data/medicines.json", ignoreCase = true) }
            ?: return Result.success()

        val syncClient = RemoteCatalogSyncClient()
        val outcome = syncClient.downloadAndSyncCatalog(
            dao = dao,
            remoteUrl = configuredUrl,
            onProgress = { progress ->
                setProgressAsync(
                    workDataOf(
                        KEY_PROGRESS_COUNT to progress.syncedCount,
                        KEY_PROGRESS_TOTAL to progress.expectedTotal,
                    ),
                )
            },
        )

        return outcome.fold(
            onSuccess = { summary ->
                settingsStore.markFullCatalogSynced(
                    totalInRoom = summary.totalInRoom,
                    checkedAt = System.currentTimeMillis(),
                )
                Result.success(
                    workDataOf(
                        KEY_RESULT_SYNCED to summary.syncedCount,
                        KEY_RESULT_TOTAL to summary.totalInRoom,
                    ),
                )
            },
            onFailure = {
                if (runAttemptCount < 2) Result.retry() else Result.failure()
            },
        )
    }

    companion object {
        const val PERIODIC_WORK_NAME = "medidesk_catalog_sync_48h"
        const val ONE_TIME_WORK_NAME = "medidesk_catalog_sync_now"
        const val KEY_REMOTE_URL = "remote_catalog_url"
        const val KEY_PROGRESS_COUNT = "progress_count"
        const val KEY_PROGRESS_TOTAL = "progress_total"
        const val KEY_RESULT_SYNCED = "result_synced"
        const val KEY_RESULT_TOTAL = "result_total"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CatalogSyncWorker>(48L, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        PERIODIC_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request,
                    )
            }
        }

        fun enqueueImmediateSync(
            context: Context,
            remoteUrl: String = DEFAULT_REMOTE_CATALOG_URL,
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_REMOTE_URL to remoteUrl))
                .build()
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        ONE_TIME_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        request,
                    )
            }
        }
    }
}
