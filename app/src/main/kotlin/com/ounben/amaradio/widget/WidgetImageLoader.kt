package com.ounben.amaradio.widget

import android.content.Context
import android.util.Log
import androidx.glance.ImageProvider
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.utils.StationIconProvider

object WidgetImageLoader {
    private const val TAG = "WidgetImageLoader"

    /**
     * Returns an ImageProvider using the App's internal StationIconProvider (ContentProvider).
     * This handles Caching, Downloading and Placeholders in a robust way.
     */
    fun getStationImage(
        context: Context,
        stationUuid: String,
        stationName: String,
        remoteUrl: String? = null
    ): ImageProvider {
        return try {
            val uri = StationIconProvider.getIconUri(
                uuid = stationUuid,
                name = stationName,
                remoteUrl = remoteUrl,
                allowRemoteIcons = Utils.shouldLoadIcons(context)
            )
            // Explicitly use the factory function for Uris from glance-appwidget
            androidx.glance.appwidget.ImageProvider(uri)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to build station ImageProvider for uuid=$stationUuid", t)
            ImageProvider(R.drawable.ic_radio_24dp)
        }
    }
}
