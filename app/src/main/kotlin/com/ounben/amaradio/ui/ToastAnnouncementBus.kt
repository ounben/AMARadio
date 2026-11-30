package com.ounben.amaradio.ui

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Central bus for routing app-level toast messages to a root-level Compose polite live-region
 * so TalkBack / Jieshuo queue and speak them even when a dialog dismissal or activity transition
 * (e.g., SAF file picker -> MainTopBar) interrupts Android's native Toast accessibility event.
 */
object ToastAnnouncementBus {
    private val sequence = AtomicLong(0L)
    private val _announcements = MutableStateFlow<Pair<Long, String>?>(null)
    val announcements: StateFlow<Pair<Long, String>?> = _announcements.asStateFlow()

    fun announce(message: String) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        // Combine current timestamp with a monotonic counter so rapid identical messages
        // within the same millisecond are still treated as distinct emissions.
        val token = (System.currentTimeMillis() * 1_000L) + (sequence.incrementAndGet() % 1_000L)
        _announcements.value = token to trimmed
    }

    fun clear(token: Long) {
        val current = _announcements.value
        if (current != null && current.first == token) {
            _announcements.value = null
        }
    }
}

fun showAppToast(
    context: Context,
    message: String,
    duration: Int = Toast.LENGTH_SHORT,
) {
    try {
        Toast.makeText(context, message, duration).show()
    } catch (t: Throwable) {
        Log.w("ToastAnnouncementBus", "Failed to show toast", t)
    }
    ToastAnnouncementBus.announce(message)
}

fun showAppToast(
    context: Context,
    @StringRes resId: Int,
    duration: Int = Toast.LENGTH_SHORT,
) {
    try {
        val message = context.resources.getString(resId)
        showAppToast(context, message, duration)
    } catch (t: Throwable) {
        Log.w("ToastAnnouncementBus", "Failed to show toast (resId=$resId)", t)
    }
}
