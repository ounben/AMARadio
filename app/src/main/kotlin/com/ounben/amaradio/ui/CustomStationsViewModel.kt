package com.ounben.amaradio.ui

import android.app.Application
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.CustomStationManager
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class CustomStationsViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "CustomStationsViewModel"
    }

    private val app = application as AMARadioApp
    private val manager = app.customStationManager
    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(application)

    private val _uiState = MutableStateFlow(LocalStationsViewModel.LocalStationsUiState())
    val uiState: StateFlow<LocalStationsViewModel.LocalStationsUiState> = _uiState.asStateFlow()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "icons_only_favorites_style") {
            refreshGridMode()
        }
    }

    init {
        refreshGridMode()
        try {
            sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }

        viewModelScope.launch {
            try {
                manager.stationsFlow.collect { stations ->
                    _uiState.update { it.copy(stations = stations, filteredStations = stations) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Custom stations flow collection failed", t)
            }
        }
    }

    override fun onCleared() {
        try {
            sharedPref.unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister SharedPreferences listener", t)
        }
    }

    fun refreshGridMode() {
        val isGrid = try {
            sharedPref.getBoolean("icons_only_favorites_style", false)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read grid mode preference", t)
            false
        }
        _uiState.update { it.copy(isGrid = isGrid) }
    }

    fun addCustomStation(name: String, url: String, iconUri: Uri?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Check global database first for existing metadata
                val existingStation = try {
                    val catalogDb = com.ounben.amaradio.database.AMARadioDatabase.getDatabase(app)
                    catalogDb.stationDao().getStationByUrl(url)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to look up catalog metadata for url='$url'", t)
                    null
                }

                val stationUuid = existingStation?.stationUuid ?: CustomStationManager.generateUuidFromUrl(url)
                var finalIconUrl = existingStation?.favicon ?: ""

                // Local image provided by user always wins
                if (iconUri != null) {
                    val savedIcon = saveIconLocally(iconUri, stationUuid)
                    if (savedIcon.isNotEmpty()) {
                        finalIconUrl = savedIcon
                    }
                }

                val station = DataRadioStation(
                    Name = name.ifBlank { existingStation?.name ?: app.getString(com.ounben.amaradio.R.string.nav_item_stations) },
                    StationUuid = stationUuid,
                    StreamUrl = url,
                    IconUrl = finalIconUrl,
                    Country = existingStation?.country ?: "",
                    CountryCode = existingStation?.countryCode ?: "",
                    TagsAll = existingStation?.tags ?: "",
                    Language = existingStation?.language ?: "",
                    Codec = existingStation?.codec ?: "",
                    Bitrate = existingStation?.bitrate ?: 0
                )
                manager.add(station)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to add custom station '$name' ($url)", t)
            }
        }
    }

    fun updateCustomStation(station: DataRadioStation, newIconUri: Uri?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var finalIconUrl = station.IconUrl
                if (newIconUri != null) {
                    val savedIcon = saveIconLocally(newIconUri, station.StationUuid)
                    if (savedIcon.isNotEmpty()) {
                        finalIconUrl = savedIcon
                    }
                }
                val updatedStation = station.copy(IconUrl = finalIconUrl)
                manager.updateStation(updatedStation)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update custom station ${station.StationUuid}", t)
            }
        }
    }

    private suspend fun saveIconLocally(uri: Uri, uuid: String): String = withContext(Dispatchers.IO) {
        var decodedBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        var whiteBitmap: Bitmap? = null
        try {
            val iconDir = File(app.filesDir, "station_icons").apply { if (!exists()) mkdirs() }
            val iconFile = File(iconDir, "$uuid.jpg")

            if (iconFile.exists()) iconFile.delete()

            val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext ""
            if (bytes.isEmpty()) return@withContext ""

            // First decode with inJustDecodeBounds=true to check dimensions
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)

            val maxSize = 512
            val width = options.outWidth
            val height = options.outHeight
            if (width <= 0 || height <= 0) return@withContext ""

            // Calculate sample size
            options.inSampleSize = calculateInSampleSize(options, maxSize, maxSize)
            options.inJustDecodeBounds = false

            decodedBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: return@withContext ""

            val decWidth = decodedBitmap.width
            val decHeight = decodedBitmap.height
            if (decWidth <= 0 || decHeight <= 0) return@withContext ""

            val finalBitmap = if (decWidth > maxSize || decHeight > maxSize) {
                val ratio = decWidth.toFloat() / decHeight.toFloat()
                val (newWidth, newHeight) = if (decWidth > decHeight) {
                    maxSize to (maxSize / ratio).toInt().coerceAtLeast(1)
                } else {
                    (maxSize * ratio).toInt().coerceAtLeast(1) to maxSize
                }
                Bitmap.createScaledBitmap(decodedBitmap, newWidth, newHeight, true).also {
                    if (it !== decodedBitmap) scaledBitmap = it
                }
            } else {
                decodedBitmap
            }

            whiteBitmap = Bitmap.createBitmap(finalBitmap.width, finalBitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(whiteBitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(finalBitmap, 0f, 0f, null)

            FileOutputStream(iconFile).use { output ->
                if (!whiteBitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) {
                    Log.w(TAG, "Failed to compress custom station icon for $uuid")
                    return@withContext ""
                }
            }

            Uri.fromFile(iconFile).buildUpon()
                .appendQueryParameter("t", System.currentTimeMillis().toString())
                .build().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save custom station icon for $uuid", t)
            ""
        } finally {
            try { whiteBitmap?.recycle() } catch (_: Throwable) {}
            try { scaledBitmap?.recycle() } catch (_: Throwable) {}
            try { decodedBitmap?.recycle() } catch (_: Throwable) {}
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    fun reorder(fromIndex: Int, toIndex: Int) {
        try {
            manager.reorder(fromIndex, toIndex)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to reorder custom stations ($fromIndex -> $toIndex)", t)
        }
    }

    fun updateAllOrder(stations: List<DataRadioStation>) {
        try {
            manager.persistOrder(stations)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist custom stations order", t)
        }
    }

    fun remove(uuid: String) {
        try {
            manager.remove(uuid)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to remove custom station $uuid", t)
        }
    }
}
