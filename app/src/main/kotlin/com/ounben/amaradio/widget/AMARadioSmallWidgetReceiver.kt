package com.ounben.amaradio.widget

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class AMARadioSmallWidgetReceiver : GlanceAppWidgetReceiver() {

    companion object {
        private const val TAG = "AMARadioSmallWidgetRcvr"
    }

    override val glanceAppWidget: GlanceAppWidget = AMARadioSmallWidget()

    override fun onReceive(context: Context, intent: Intent) {
        try {
            super.onReceive(context, intent)
        } catch (t: Throwable) {
            val action = runCatching { intent.action }.getOrNull()
            Log.e(TAG, "onReceive failed for action=$action", t)
        }
    }
}
