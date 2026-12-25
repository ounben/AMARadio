package com.ounben.amaradio.utils

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.service.MediaSessionCallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val INVALID_CONTENT_ID: Long = -1

@SuppressLint("RestrictedApi")
class TvChannelManager(val app: AMARadioApp) {
    private val attributedContext = Utils.getAttributedContext(app)
    private val helper = PreviewChannelHelper(attributedContext)
    private var channelId = INVALID_CONTENT_ID
    private val scope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in TvChannelManager", throwable)
        }
    )

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            scope.launch {
                try {
                    channelId = try {
                        helper.allChannels.firstOrNull()?.id ?: createDefaultChannel()
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to query or create TV preview channel", t)
                        INVALID_CONTENT_ID
                    }

                    if (channelId != INVALID_CONTENT_ID) {
                        combine(
                            app.favouriteManager.stationsFlow,
                            Utils.observeLoadIcons(app)
                        ) { _, _ -> Unit }.collect {
                            publishStarred()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "TvChannelManager initialization/observation failed", t)
                }
            }
        }
    }

    private fun createDefaultChannel(): Long = try {
        val channel = with(PreviewChannel.Builder()) {
            setDisplayName(app.getString(R.string.app_name))
            setDescription(app.getString(R.string.app_name))
            setAppLinkIntent(Intent(app, ActivityMain::class.java))
            AppCompatResources.getDrawable(app, R.mipmap.ic_elgato_launcher)?.toBitmap()?.also { logo ->
                setLogo(logo)
            }
            build()
        }
        helper.publishChannel(channel)
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to create TV preview channel", t)
        INVALID_CONTENT_ID
    }

    @RequiresApi(26)
    private fun getPreviewPrograms(): List<PreviewProgram> = try {
        val cursor = app.contentResolver.query(
            TvContractCompat.PreviewPrograms.CONTENT_URI,
            PreviewProgram.PROJECTION,
            null,
            null,
            null
        )
        cursor?.use { c ->
            val list = ArrayList<PreviewProgram>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                try {
                    list.add(PreviewProgram.fromCursor(c))
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read PreviewProgram row from cursor", t)
                }
            }
            list
        } ?: emptyList()
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to query TV preview programs", t)
        emptyList()
    }

    @SuppressLint("NewApi")
    private fun publishStarred() {
        if (channelId == INVALID_CONTENT_ID) return

        try {
            val starredPrograms = getPreviewPrograms()
                .associateBy { it.contentId }
                .toMutableMap()

            val favorites = app.favouriteManager.getList()
            favorites.forEach { station ->
                try {
                    val existingProgram = starredPrograms[station.StationUuid]
                    val programBuilder = existingProgram?.let {
                        PreviewProgram.Builder(it)
                    } ?: PreviewProgram.Builder()

                    val intent = Intent(
                        MediaSessionCallback.ACTION_PLAY_STATION_BY_UUID,
                        null,
                        app,
                        ActivityMain::class.java
                    ).putExtra(MediaSessionCallback.EXTRA_STATION_UUID, station.StationUuid)

                    val program = with(programBuilder) {
                        setChannelId(channelId)
                        setContentId(station.StationUuid)
                        setType(TvContractCompat.PreviewPrograms.TYPE_STATION)
                        setTitle(station.Name)
                        val effectiveIconUrl = Utils.resolveEffectiveStationIconUrl(app, station.IconUrl)
                        val iconUri = if (effectiveIconUrl != null) {
                            effectiveIconUrl.toUri()
                        } else {
                            StationIconProvider.getIconUri(
                                uuid = station.StationUuid,
                                name = station.Name,
                                remoteUrl = null,
                                allowRemoteIcons = false
                            )
                        }
                        setPosterArtUri(iconUri)
                        setLogoUri(iconUri)
                        setIntent(intent)
                        setLive(true)
                        build()
                    }

                    if (existingProgram == null) {
                        Log.d(TAG, "Adding $station")
                        helper.publishPreviewProgram(program)
                    } else {
                        Log.d(TAG, "Updating $station")
                        helper.updatePreviewProgram(existingProgram.id, program)
                        starredPrograms.remove(existingProgram.contentId)
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to publish/update TV program for station ${station.StationUuid}", t)
                }
            }

            for (program in starredPrograms.values) {
                try {
                    Log.d(TAG, "Deleting programme $program")
                    helper.deletePreviewProgram(program.id)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to delete obsolete TV program id=${program.id}", t)
                }
            }

            if (favorites.isNotEmpty()) {
                try {
                    Log.d(TAG, "Requesting channel to be browseable")
                    TvContractCompat.requestChannelBrowsable(app, channelId)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to request TV channel browsable", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "publishStarred failed", t)
        }
    }

    companion object {
        private val TAG = TvChannelManager::class.java.simpleName
    }
}
