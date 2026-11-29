package com.ounben.amaradio.service

import android.content.Context
import android.util.Log
import androidx.core.os.UserManagerCompat
import androidx.preference.PreferenceManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (!UserManagerCompat.isUserUnlocked(applicationContext)) {
                Log.w(TAG, "Skipping SyncWorker.doWork during Direct Boot (user locked)")
                return@withContext Result.retry()
            }

            val app = applicationContext as? AMARadioApp
            if (app == null) {
                Log.e(TAG, "SyncWorker aborted: applicationContext is not AMARadioApp")
                return@withContext Result.failure()
            }

            val sharedPref = PreferenceManager.getDefaultSharedPreferences(app)

            // Enforce setting only for scheduled periodic or automated background work.
            // If triggered manually, inputData contains "is_manual" = true to bypass this check.
            val isManual = inputData.getBoolean("is_manual", false)
            val defaultSync = app.resources.getBoolean(R.bool.default_auto_db_update)
            val autoSyncEnabled = try {
                sharedPref.getBoolean("settings_auto_db_update", defaultSync)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read settings_auto_db_update, using default=$defaultSync", t)
                defaultSync
            }
            if (!isManual && !autoSyncEnabled) {
                return@withContext Result.success()
            }

            Log.d(TAG, "Starting background database sync (Snapshot or last 1000 fallback)...")
            val sync = com.ounben.amaradio.sync.DatabaseSync(app)
            val success = sync.syncDatabase(mode = "background")

            if (success) {
                Log.d(TAG, "Background sync completed successfully.")
                Result.success()
            } else if (runAttemptCount >= MAX_RETRY_ATTEMPTS) {
                Log.e(TAG, "Background sync failed on all endpoints after $runAttemptCount retries; giving up.")
                Result.failure()
            } else {
                Log.e(TAG, "Background sync failed on all endpoints (attempt ${runAttemptCount + 1}). Scheduling retry.")
                Result.retry()
            }
        } catch (e: CancellationException) {
            Log.i(TAG, "SyncWorker cancelled")
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled error in SyncWorker.doWork", t)
            if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    companion object {
        private const val TAG = "SYNC_DEBUG"
        private const val MAX_RETRY_ATTEMPTS = 3
        const val PERIODIC_WORK_NAME = "radio_database_periodic_sync"
        const val STARTUP_WORK_NAME = "radio_database_startup_sync"

        fun enqueue(context: Context) {
            try {
                val appContext = context.applicationContext ?: context
                if (!UserManagerCompat.isUserUnlocked(appContext)) {
                    Log.w(TAG, "Skipping SyncWorker.enqueue during Direct Boot (user locked)")
                    return
                }
                val workManager = WorkManager.getInstance(appContext)
                val sharedPref = PreferenceManager.getDefaultSharedPreferences(appContext)

                val defaultSync = appContext.resources.getBoolean(R.bool.default_auto_db_update)
                val autoSyncEnabled = try {
                    sharedPref.getBoolean("settings_auto_db_update", defaultSync)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read settings_auto_db_update in enqueue, using default=$defaultSync", t)
                    defaultSync
                }
                if (!autoSyncEnabled) {
                    workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
                    workManager.cancelUniqueWork(STARTUP_WORK_NAME)
                    workManager.cancelUniqueWork("radio_database_sync")
                    workManager.cancelUniqueWork("ImmediateStartupSync")
                    workManager.cancelUniqueWork("StationSync")
                    return
                }

                val baseConstraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                // 1. Check if an immediate startup sync is needed (if last sync > 7 days ago or never)
                val lastSyncStr = try {
                    sharedPref.getString("last_db_sync_time", null)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read last_db_sync_time", t)
                    null
                }
                val needsSyncNow = if (lastSyncStr == null) true else {
                    try {
                        val lastSyncDate = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).parse(lastSyncStr)
                        System.currentTimeMillis() - (lastSyncDate?.time ?: 0L) > 7 * 24 * 60 * 60 * 1000L
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to parse last_db_sync_time='$lastSyncStr', scheduling sync", t)
                        true
                    }
                }

                if (needsSyncNow) {
                    val startupRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                        .setConstraints(baseConstraints)
                        .setInitialDelay(15, TimeUnit.SECONDS)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build()

                    workManager.enqueueUniqueWork(
                        STARTUP_WORK_NAME,
                        ExistingWorkPolicy.KEEP,
                        startupRequest
                    )
                }

                // 2. Regular 7-day periodic background sync (Initial delay 7d to prevent WorkManager from running it immediately on launch)
                val periodicRequest = PeriodicWorkRequestBuilder<SyncWorker>(7, TimeUnit.DAYS)
                    .setConstraints(baseConstraints)
                    .setInitialDelay(7, TimeUnit.DAYS)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()

                workManager.enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    periodicRequest
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to enqueue SyncWorker", t)
            }
        }
    }
}
