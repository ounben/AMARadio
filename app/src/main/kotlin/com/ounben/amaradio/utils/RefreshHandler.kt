package com.ounben.amaradio.utils

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.lang.ref.WeakReference

class RefreshHandler {
    companion object {
        private const val TAG = "RefreshHandler"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var runnableDecorator: RunnableDecorator<*>? = null

    fun <T> executePeriodically(task: ObjectBoundRunnable<T>, interval: Long) {
        try {
            runnableDecorator?.let { handler.removeCallbacks(it) }
            val safeInterval = interval.coerceAtLeast(1L)
            val decorator = RunnableDecorator(task, safeInterval)
            runnableDecorator = decorator
            handler.post(decorator)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to schedule periodic refresh task", t)
        }
    }

    fun cancel() {
        try {
            runnableDecorator?.let { handler.removeCallbacks(it) }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to cancel periodic refresh task", t)
        } finally {
            runnableDecorator = null
        }
    }

    private inner class RunnableDecorator<T>(private val runnable: ObjectBoundRunnable<T>, private val interval: Long) : Runnable {
        override fun run() {
            try {
                runnable.run()
            } catch (t: Throwable) {
                Log.e(TAG, "Periodic refresh task threw an exception", t)
            }
            try {
                if (runnable.objectRef.get() != null && !runnable.terminate) {
                    handler.postDelayed(this, interval)
                } else {
                    handler.removeCallbacks(this)
                    runnableDecorator = null
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reschedule periodic refresh task", t)
                runnableDecorator = null
            }
        }
    }

    abstract class ObjectBoundRunnable<T>(obj: T) : Runnable {
        internal val objectRef = WeakReference(obj)
        internal var terminate = false

        override fun run() {
            val obj = objectRef.get()
            if (obj != null) {
                run(obj)
            }
        }

        protected fun terminate() {
            terminate = true
        }

        protected abstract fun run(obj: T)
    }
}
