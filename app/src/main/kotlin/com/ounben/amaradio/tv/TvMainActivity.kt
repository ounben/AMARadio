package com.ounben.amaradio.tv

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.backup.BackupFileHelper
import com.ounben.amaradio.backup.BackupManager
import com.ounben.amaradio.cast.CastManager
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.ui.PlayerViewModel
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.widget.WidgetUpdateHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated Android TV / Google TV entry point (`LEANBACK_LAUNCHER`).
 * Completely decoupled from Phone/Tablet [com.ounben.amaradio.ActivityMain] and
 * [com.ounben.amaradio.SplashActivity], while reusing all Room databases, Media3 playback
 * services, audio DSP managers, and ViewModels.
 */
class TvMainActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        private const val TAG = "TvMainActivity"
    }

    private lateinit var playerViewModel: PlayerViewModel
    private var sharedPref: SharedPreferences? = null

    private val exportBackupLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val appContext = applicationContext
                lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            BackupFileHelper.openTruncatingOutputStream(appContext, uri)?.use { stream ->
                                BackupManager.exportBackup(appContext, stream)
                            } ?: false
                        }.getOrDefault(false)
                    }
                    Utils.showToast(
                        this@TvMainActivity,
                        if (success) R.string.backup_export_success else R.string.backup_export_error
                    )
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val appContext = applicationContext
                lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                                BackupManager.importBackup(appContext, stream)
                            } ?: false
                        }.getOrDefault(false)
                    }
                    Utils.showToast(
                        this@TvMainActivity,
                        if (success) R.string.backup_import_success else R.string.backup_import_error
                    )
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val wrapped = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(newBase)
            val lang = sharedPref.getString("settings_language", "system") ?: "system"
            LocaleUtils.wrapContext(newBase, lang)
        } catch (t: Throwable) {
            Log.w(TAG, "attachBaseContext locale wrapping failed", t)
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        runCatching { enableEdgeToEdge() }

        sharedPref = PreferenceManager.getDefaultSharedPreferences(this).also {
            it.registerOnSharedPreferenceChangeListener(this)
        }

        playerViewModel = ViewModelProvider(this)[PlayerViewModel::class.java]

        // Pre-warm Room databases off the Main Thread (mirrors SplashActivity)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                AMARadioDatabase.getDatabase(applicationContext).stationDao().getStationCount()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Catalog DB pre-warm failed", t)
            }
            try {
                AMARadioUserDatabase.getDatabase(applicationContext).favoriteDao().getAllFavorites()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "User DB pre-warm failed", t)
            }
        }

        runCatching { PlayerServiceUtil.startService(applicationContext) }
        runCatching { CastManager.getInstance(applicationContext)?.ensureInitializedAsync(applicationContext) }

        setContent {
            AmaradioTvTheme {
                TvAppShell(
                    playerViewModel = playerViewModel,
                    onExportBackup = { triggerExportBackup() },
                    onImportBackup = { triggerImportBackup() },
                    onExitApp = { finish() }
                )
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == "theme_name" || key == "settings_language") {
            runCatching { WidgetUpdateHelper.refreshAllWidgets(applicationContext) }
            runCatching { recreate() }
        }
    }

    override fun onDestroy() {
        runCatching { sharedPref?.unregisterOnSharedPreferenceChangeListener(this) }
        super.onDestroy()
    }

    /**
     * Route Android TV hardware remote media & channel keys directly to Media3 / PlayerViewModel
     * (satisfies Google Play Android TV Quality Guideline TV-PP).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && ::playerViewModel.isInitialized) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    playerViewModel.togglePlayPause()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    playerViewModel.playIfNotPlaying()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_STOP -> {
                    playerViewModel.pausePlayback()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_CHANNEL_UP -> {
                    playerViewModel.skipToNext()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    playerViewModel.skipToPrevious()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun triggerExportBackup() {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "AMARadio_backup_$stamp.zip")
        }
        if (intent.resolveActivity(packageManager) != null) {
            runCatching { exportBackupLauncher.launch(intent) }
        } else {
            Utils.showToast(this, R.string.error_no_file_manager)
        }
    }

    private fun triggerImportBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
        }
        if (intent.resolveActivity(packageManager) != null) {
            runCatching { importBackupLauncher.launch(intent) }
        } else {
            Utils.showToast(this, R.string.error_no_file_manager)
        }
    }
}
