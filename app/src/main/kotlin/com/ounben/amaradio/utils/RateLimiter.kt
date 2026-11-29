package com.ounben.amaradio.utils

import android.util.Log
import kotlin.math.abs

class RateLimiter(private val limit: Int, private val fullReplenishTime: Long) {
    companion object {
        private const val TAG = "RateLimiter"
    }

    private var available: Double = limit.coerceAtLeast(0).toDouble()
    private var lastTime: Long = System.currentTimeMillis()

    @Synchronized
    fun allowed(): Boolean {
        if (limit <= 0) return false
        if (fullReplenishTime <= 0L) {
            Log.w(TAG, "Invalid fullReplenishTime=$fullReplenishTime; allowing request without throttling")
            return true
        }
        val now = System.currentTimeMillis()
        val replenished = available + abs(now - lastTime).toDouble() * (1.0 / fullReplenishTime) * limit
        available = if (replenished.isFinite()) replenished.coerceAtMost(limit.toDouble()) else limit.toDouble()

        return if (available < 1.0) {
            false
        } else {
            available--
            lastTime = now
            true
        }
    }
}
