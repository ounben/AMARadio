package com.ounben.amaradio.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DatabaseUpdate(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "DatabaseUpdate"
        private val syncMutex = Mutex()
        const val KEY_MODE = "mode"
        const val KEY_CURRENT = "current"
        const val KEY_TOTAL = "total"
        const val KEY_FORMATTED = "formatted"
    }

    override suspend fun doWork(): Result {
        val mode = inputData.getString(KEY_MODE) ?: "full"

        if (syncMutex.isLocked) {
            Log.w(TAG, "A sync is already in progress. Skipping.")
            return Result.success()
        }

        return syncMutex.withLock {
            try {
                val sync = DatabaseSync(applicationContext)

                if (!sync.isNetworkAvailable()) {
                    Log.w(TAG, "Skipping DatabaseUpdate (mode=$mode): no internet connection")
                    return@withLock Result.failure(workDataOf("error" to "No internet connection"))
                }

                val success = sync.syncDatabase(mode = mode) { current, total, formattedText ->
                    try {
                        // Update progress in WorkManager
                        setProgressAsync(
                            workDataOf(
                                KEY_CURRENT to current,
                                KEY_TOTAL to total,
                                KEY_FORMATTED to formattedText
                            )
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to update progress", t)
                    }
                }

                if (success) {
                    Result.success()
                } else {
                    Log.w(TAG, "DatabaseUpdate finished with failure (mode=$mode)")
                    Result.failure()
                }
            } catch (e: CancellationException) {
                Log.i(TAG, "DatabaseUpdate cancelled (mode=$mode)")
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Error executing worker (mode=$mode)", t)
                Result.failure(workDataOf("error" to (t.localizedMessage ?: "Sync error")))
            }
        }
    }
}
