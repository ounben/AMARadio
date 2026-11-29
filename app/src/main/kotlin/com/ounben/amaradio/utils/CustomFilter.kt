package com.ounben.amaradio.utils

import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

abstract class CustomFilter {
    companion object {
        private const val TAG = "CustomFilter"
    }

    private var mDelayer: Delayer? = null
    private val mLock = Any()

    private val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in CustomFilter", throwable)
        }
    )
    private var filterJob: Job? = null
    private val filterRequestId = AtomicInteger(0)

    fun filter(constraint: CharSequence?) {
        filter(constraint, null)
    }

    fun filter(constraint: CharSequence?, listener: FilterListener?) {
        val delayValue = synchronized(mLock) {
            try {
                (mDelayer?.getPostingDelay(constraint) ?: 0L).coerceAtLeast(0L)
            } catch (t: Throwable) {
                Log.w(TAG, "Delayer.getPostingDelay failed", t)
                0L
            }
        }

        filterJob?.cancel()
        val requestId = filterRequestId.incrementAndGet()

        filterJob = scope.launch {
            try {
                if (delayValue > 0L) delay(delayValue.milliseconds)

                val results = withContext(Dispatchers.IO) {
                    try {
                        performFiltering(constraint)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "performFiltering failed", t)
                        FilterResults()
                    }
                }

                // Check if this is still the latest request
                if (requestId == filterRequestId.get()) {
                    try {
                        publishResults(constraint, results)
                    } catch (t: Throwable) {
                        Log.e(TAG, "publishResults failed", t)
                    }
                    try {
                        listener?.onFilterComplete(results.count)
                    } catch (t: Throwable) {
                        Log.e(TAG, "FilterListener.onFilterComplete failed", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Filter execution failed", t)
            }
        }
    }

    protected abstract suspend fun performFiltering(constraint: CharSequence?): FilterResults
    protected abstract fun publishResults(constraint: CharSequence?, results: FilterResults)

    open class FilterResults {
        var values: Any? = null
        var count = 0
    }

    interface FilterListener {
        fun onFilterComplete(count: Int)
    }

    interface Delayer {
        fun getPostingDelay(constraint: CharSequence?): Long
    }
}
