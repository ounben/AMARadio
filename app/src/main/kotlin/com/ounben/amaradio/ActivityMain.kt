package com.ounben.amaradio

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.preference.PreferenceManager
import com.ounben.amaradio.backup.BackupFileHelper
import com.ounben.amaradio.backup.BackupInspection
import com.ounben.amaradio.backup.BackupManager
import com.ounben.amaradio.service.MediaSessionCallback
import com.ounben.amaradio.service.PlayerService
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.ui.AMARadioTheme
import com.ounben.amaradio.ui.MainScreen
import com.ounben.amaradio.ui.MainViewModel
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.utils.UiScaler
import com.ounben.amaradio.widget.WidgetUpdateHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class ActivityMain : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private data class PendingBackupImport(
        val tempFile: File,
        val displayName: String,
        val inspection: BackupInspection
    )

    private lateinit var mainViewModel: MainViewModel
    private var sharedPref: SharedPreferences? = null
    private var pendingBackupImport by mutableStateOf<PendingBackupImport?>(null)
    private var voiceSearchController: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>? = null
    private val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e("MAIN", "Uncaught coroutine exception in ActivityMain", throwable)
        }
    )

    private val saveM3ULauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val app = application as? AMARadioApp
                if (app == null) {
                    Log.e("MAIN", "M3U save failed: application is not AMARadioApp")
                    return@let
                }
                scope.launch {
                    Log.i("MAIN", "Starting M3U export (All Favorites) to uri=$uri")
                    try {
                        val success = withContext(Dispatchers.IO) {
                            try {
                                val os = BackupFileHelper.openTruncatingOutputStream(this@ActivityMain, uri)
                                if (os == null) {
                                    Log.e("MAIN", "Failed to open output stream for M3U export: $uri")
                                    false
                                } else {
                                    os.use { stream ->
                                        val writer = stream.bufferedWriter(Charsets.UTF_8)
                                        app.favouriteManager.exportM3UFromDb(writer)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e("MAIN", "M3U save failed for uri=$uri", t)
                                false
                            }
                        }
                        if (success) {
                            Log.i("MAIN", "M3U export (All Favorites) succeeded for uri=$uri")
                            Utils.showToast(this@ActivityMain, R.string.notify_save_playlist_ok)
                        } else {
                            Log.w("MAIN", "M3U export (All Favorites) returned false for uri=$uri")
                            Utils.showToast(this@ActivityMain, R.string.notify_save_playlist_nok)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "M3U save handler failed for uri=$uri", t)
                        try {
                            Utils.showToast(this@ActivityMain, R.string.notify_save_playlist_nok)
                        } catch (toastError: Throwable) {
                            Log.w("MAIN", "Failed to show M3U export error toast", toastError)
                        }
                    }
                }
            }
        }
    }

    private val loadM3ULauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val app = application as? AMARadioApp
                if (app == null) {
                    Log.e("MAIN", "M3U load failed: application is not AMARadioApp")
                    return@let
                }
                scope.launch {
                    try {
                        val imported = withContext(Dispatchers.IO) {
                            try {
                                val isStr = contentResolver.openInputStream(uri)
                                if (isStr == null) {
                                    Log.e("MAIN", "Failed to open input stream for M3U import: $uri")
                                    null
                                } else {
                                    isStr.use { stream ->
                                        app.favouriteManager.importM3UWithMetadata(stream.bufferedReader(Charsets.UTF_8))
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e("MAIN", "M3U load failed", t)
                                null
                            }
                        }
                        val loadedStations = imported?.stations
                        if (!loadedStations.isNullOrEmpty()) {
                            val playlistId = imported.amaradioPlaylistId
                            if (!playlistId.isNullOrBlank() && app.favoriteListManager.findListByIdSync(playlistId) == null) {
                                val fallbackName = com.ounben.amaradio.favorites.FavoritePlaylistM3U
                                    .extractPlaylistNameFromFilename(uri.lastPathSegment)
                                    ?: getString(R.string.favorite_list_imported_default_name)
                                val resolvedName = imported.playlistName?.ifBlank { null } ?: fallbackName
                                val (_, finalName) = app.favoriteListManager.importPlaylist(
                                    requestedListId = playlistId,
                                    playlistName = resolvedName,
                                    stations = loadedStations,
                                    replaceExisting = false
                                )
                                val toastMsg = try {
                                    getString(R.string.notify_playlist_imported, finalName, loadedStations.size)
                                } catch (t: Throwable) {
                                    Log.w("MAIN", "Failed to format notify_playlist_imported", t)
                                    "$finalName (${loadedStations.size})"
                                }
                                Utils.showToast(this@ActivityMain, toastMsg)
                            } else {
                                app.favouriteManager.addMultiple(loadedStations)
                                val msg = try {
                                    val template = getString(R.string.notify_load_playlist_ok)
                                    String.format(
                                        java.util.Locale.getDefault(),
                                        template,
                                        loadedStations.size,
                                        "",
                                        uri.lastPathSegment.orEmpty()
                                    )
                                } catch (t: Throwable) {
                                    Log.w("MAIN", "Failed to format notify_load_playlist_ok", t)
                                    "${loadedStations.size}"
                                }
                                Utils.showToast(this@ActivityMain, msg)
                            }
                        } else {
                            Utils.showToast(this@ActivityMain, R.string.notify_load_playlist_nok)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "M3U load handler failed", t)
                        try {
                            Utils.showToast(this@ActivityMain, R.string.notify_load_playlist_nok)
                        } catch (tt: Throwable) {
                            Log.w("MAIN", "Failed to show M3U error toast", tt)
                        }
                    }
                }
            }
        }
    }

    private val exportBackupLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val appContext = applicationContext
                scope.launch {
                    try {
                        val success = withContext(Dispatchers.IO) {
                            try {
                                val os = appContext.contentResolver.openOutputStream(uri)
                                if (os == null) {
                                    Log.e("MAIN", "Failed to open output stream for backup export: $uri")
                                    false
                                } else {
                                    os.use { stream ->
                                        BackupManager.exportBackup(appContext, stream)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e("MAIN", "Backup export failed", t)
                                false
                            }
                        }
                        if (success) Utils.showToast(this@ActivityMain, R.string.backup_export_success)
                        else Utils.showToast(this@ActivityMain, R.string.backup_export_error)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "Backup export handler failed", t)
                        try {
                            Utils.showToast(this@ActivityMain, R.string.backup_export_error)
                        } catch (tt: Throwable) {
                            Log.w("MAIN", "Failed to show backup export error toast", tt)
                        }
                    }
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.data?.let { uri ->
                val appContext = applicationContext
                scope.launch {
                    try {
                        val success = withContext(Dispatchers.IO) {
                            try {
                                val isStr = appContext.contentResolver.openInputStream(uri)
                                if (isStr == null) {
                                    Log.e("MAIN", "Failed to open input stream for backup import: $uri")
                                    false
                                } else {
                                    isStr.use { stream ->
                                        BackupManager.importBackup(appContext, stream)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e("MAIN", "Backup import failed", t)
                                false
                            }
                        }
                        if (success) Utils.showToast(this@ActivityMain, R.string.backup_import_success)
                        else Utils.showToast(this@ActivityMain, R.string.backup_import_error)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "Backup import handler failed", t)
                        try {
                            Utils.showToast(this@ActivityMain, R.string.backup_import_error)
                        } catch (tt: Throwable) {
                            Log.w("MAIN", "Failed to show backup import error toast", tt)
                        }
                    }
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val wrapped = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(newBase)
            val lang = sharedPref.getString("settings_language", "system") ?: "system"
            val localeContext = LocaleUtils.wrapContext(newBase, lang)
            UiScaler.wrapContext(localeContext)
        } catch (t: Throwable) {
            Log.w("MAIN", "attachBaseContext wrapping failed, using base context", t)
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        try {
            enableEdgeToEdge()
        } catch (t: Throwable) {
            Log.w("MAIN", "enableEdgeToEdge failed", t)
        }
        Log.d("MAIN", "onCreate started")

        try {
            try {
                sharedPref = PreferenceManager.getDefaultSharedPreferences(applicationContext)
                sharedPref?.registerOnSharedPreferenceChangeListener(this)
            } catch (t: Throwable) {
                Log.w("MAIN", "Failed to register SharedPreferences listener", t)
            }
            
            mainViewModel = ViewModelProvider(this).get(MainViewModel::class.java)
            
            try {
                PlayerServiceUtil.startService(applicationContext)
            } catch (t: Throwable) {
                Log.w("MAIN", "Failed to start PlayerService from onCreate", t)
            }

            // Eagerly initialize Google Cast background discovery on app launch
            try {
                com.ounben.amaradio.cast.CastManager.getInstance(applicationContext)?.ensureInitializedAsync(applicationContext)
            } catch (t: Throwable) {
                Log.w("MAIN", "CastManager eager initialization failed", t)
            }

            if (intent?.getBooleanExtra(EXTRA_OPENED_IN_NEW_WINDOW, false) != true) {
                try {
                    (application as? AMARadioApp)?.reviewManager?.maybeRequestReview(this)
                } catch (t: Throwable) {
                    Log.w("MAIN", "ReviewManager.maybeRequestReview failed", t)
                }
            }

            setContent {
                AMARadioTheme {
                    MainScreen(
                        onSaveM3U = { triggerSaveM3U() },
                        onLoadM3U = { triggerLoadM3U() },
                        onExportBackup = { triggerExportBackup() },
                        onImportBackup = { triggerImportBackup() }
                    )
                    pendingBackupImport?.let { pending ->
                        AlertDialog(
                            onDismissRequest = { dismissPendingBackupImport() },
                            title = { Text(stringResource(R.string.backup_import_confirm_title)) },
                            text = {
                                Text(
                                    stringResource(
                                        R.string.backup_import_confirm_message,
                                        pending.displayName,
                                        pending.inspection.favoritesCount,
                                        pending.inspection.customStationsCount,
                                        pending.inspection.favoriteListsCount
                                    )
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { confirmPendingBackupImport(pending) }) {
                                    Text(stringResource(R.string.backup_import_confirm_action))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { dismissPendingBackupImport() }) {
                                    Text(stringResource(R.string.action_cancel))
                                }
                            }
                        )
                    }
                }
            }
            
            setupBroadcastReceiver()
            handleIntent(intent)
        } catch (t: Throwable) {
            Log.e("MAIN", "onCreate failed", t)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        if (data == null) return

        val showRecorder = try {
            resources.getBoolean(R.bool.show_recorder_button)
        } catch (_: Exception) {
            false
        }

        val playbackShortcuts = mutableListOf(
            KeyboardShortcutInfo(
                "${getString(R.string.detail_play)} / ${getString(R.string.detail_pause)}",
                KeyEvent.KEYCODE_SPACE,
                0,
            ),
            KeyboardShortcutInfo(
                getString(R.string.description_btn_skip_to_previous),
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.description_btn_skip_to_next),
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.action_shuffle_play),
                KeyEvent.KEYCODE_S,
                KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON,
            ),
        )
        if (showRecorder) {
            playbackShortcuts.add(
                KeyboardShortcutInfo(
                    "${getString(R.string.action_record)} / ${getString(R.string.action_stop_recording)}",
                    KeyEvent.KEYCODE_R,
                    KeyEvent.META_CTRL_ON,
                )
            )
        }
        data.add(KeyboardShortcutGroup(getString(R.string.app_name), playbackShortcuts))

        val navigationShortcuts = listOf(
            KeyboardShortcutInfo(
                getString(R.string.action_search),
                KeyEvent.KEYCODE_F,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.action_search),
                KeyEvent.KEYCODE_SLASH,
                0,
            ),
            KeyboardShortcutInfo(
                getString(R.string.accessibility_close),
                KeyEvent.KEYCODE_ESCAPE,
                0,
            ),
            KeyboardShortcutInfo(
                getString(R.string.nav_item_stations),
                KeyEvent.KEYCODE_1,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.nav_item_starred),
                KeyEvent.KEYCODE_2,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.nav_item_history),
                KeyEvent.KEYCODE_3,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.nav_item_settings),
                KeyEvent.KEYCODE_4,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                "${getString(R.string.action_list_view)} / ${getString(R.string.action_grid_view)}",
                KeyEvent.KEYCODE_G,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(R.string.action_fullscreen_cover),
                KeyEvent.KEYCODE_F11,
                0,
            ),
        )
        data.add(KeyboardShortcutGroup(getString(R.string.nav_item_stations), navigationShortcuts))
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        try {
            when (intent.action) {
                MediaSessionCallback.ACTION_PLAY_STATION_BY_UUID -> {
                    val uuid = intent.getStringExtra(MediaSessionCallback.EXTRA_STATION_UUID)
                    if (!uuid.isNullOrEmpty()) {
                        Log.d("MAIN", "Handling shortcut for station: $uuid")
                        val playIntent = Intent(this, PlayerService::class.java).apply {
                            action = PlayerService.ACTION_PLAY_STATION
                            putExtra(PlayerService.EXTRA_STATION_ID, uuid)
                        }
                        startService(playIntent)
                    }
                    intent.action = null
                }

                android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                    val query = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
                    intent.action = null
                    playFromVoiceSearch(query)
                }

                Intent.ACTION_VIEW -> {
                    val uri = BackupFileHelper.extractIncomingUri(intent) ?: return
                    val mimeType = intent.type
                    intent.action = null
                    handleIncomingViewUri(uri, mimeType)
                }

                Intent.ACTION_SEND -> {
                    val uri = BackupFileHelper.extractIncomingUri(intent) ?: return
                    intent.action = null
                    prepareIncomingBackupImport(uri)
                }
            }
        } catch (t: Throwable) {
            Log.e("MAIN", "Failed to handle incoming intent: ${intent.action}", t)
        }
    }

    private fun handleIncomingViewUri(uri: android.net.Uri, mimeType: String?) {
        scope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) { resolveDisplayName(uri) }
                val isZip = when {
                    BackupFileHelper.isLikelyZipBackup(mimeType, displayName, uri) -> true
                    BackupFileHelper.isLikelyPlaylist(mimeType, displayName, uri) -> false
                    else -> withContext(Dispatchers.IO) {
                        try {
                            contentResolver.openInputStream(uri)?.use { stream ->
                                BackupFileHelper.hasZipMagicHeader(stream)
                            } ?: false
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.w("MAIN", "Failed sniffing header for ACTION_VIEW uri=$uri", t)
                            false
                        }
                    }
                }
                if (isZip) {
                    prepareIncomingBackupImport(uri, displayName)
                } else {
                    importAndPlayPlaylistUri(uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "Failed routing ACTION_VIEW uri=$uri", t)
                Utils.showToast(this@ActivityMain, R.string.backup_import_error)
            }
        }
    }

    private fun prepareIncomingBackupImport(uri: android.net.Uri, preResolvedDisplayName: String? = null) {
        scope.launch {
            try {
                val displayName = preResolvedDisplayName
                    ?: withContext(Dispatchers.IO) { resolveDisplayName(uri) }
                    ?: "backup.zip"
                val tempFile = BackupFileHelper.stageIncomingBackupToTempFile(this@ActivityMain, uri)
                if (tempFile == null) {
                    Utils.showToast(this@ActivityMain, R.string.backup_import_invalid_file)
                    return@launch
                }
                val inspection = withContext(Dispatchers.IO) {
                    try {
                        FileInputStream(tempFile).use { fis ->
                            BackupManager.inspectBackup(fis)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w("MAIN", "Failed inspecting incoming backup $displayName", t)
                        null
                    }
                }
                if (inspection == null) {
                    runCatching { tempFile.delete() }
                    Utils.showToast(this@ActivityMain, R.string.backup_import_invalid_file)
                    return@launch
                }
                pendingBackupImport?.tempFile?.let { previous ->
                    if (previous != tempFile) runCatching { previous.delete() }
                }
                pendingBackupImport = PendingBackupImport(
                    tempFile = tempFile,
                    displayName = displayName,
                    inspection = inspection
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "Failed preparing incoming backup import from uri=$uri", t)
                Utils.showToast(this@ActivityMain, R.string.backup_import_error)
            }
        }
    }

    private fun dismissPendingBackupImport() {
        val current = pendingBackupImport
        pendingBackupImport = null
        current?.tempFile?.let { file ->
            scope.launch(Dispatchers.IO) { runCatching { file.delete() } }
        }
    }

    private fun confirmPendingBackupImport(pending: PendingBackupImport) {
        pendingBackupImport = null
        val appContext = applicationContext
        scope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    try {
                        FileInputStream(pending.tempFile).use { fis ->
                            BackupManager.importBackup(appContext, fis)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "Confirmed backup import failed", t)
                        false
                    } finally {
                        runCatching { pending.tempFile.delete() }
                    }
                }
                Utils.showToast(
                    this@ActivityMain,
                    if (success) R.string.backup_import_success else R.string.backup_import_error
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "Confirmed backup import handler failed", t)
                Utils.showToast(this@ActivityMain, R.string.backup_import_error)
            }
        }
    }

    /**
     * Handles Google Assistant "Play <query> on AMARadio" requests by forwarding the query to
     * the media session, so it is resolved exactly like Android Auto voice commands
     * (MediaSessionCallback.onSetMediaItems). An empty query resumes the last station.
     */
    private fun playFromVoiceSearch(query: String) {
        try {
            voiceSearchController?.let { androidx.media3.session.MediaController.releaseFuture(it) }
            val token = androidx.media3.session.SessionToken(
                this,
                android.content.ComponentName(this, PlayerService::class.java)
            )
            val future = androidx.media3.session.MediaController.Builder(this, token).buildAsync()
            voiceSearchController = future
            future.addListener({
                try {
                    val controller = future.get()
                    val item = androidx.media3.common.MediaItem.Builder()
                        .setRequestMetadata(
                            androidx.media3.common.MediaItem.RequestMetadata.Builder()
                                .setSearchQuery(query)
                                .build()
                        )
                        .build()
                    controller.setMediaItem(item)
                    controller.prepare()
                    controller.play()
                } catch (t: Throwable) {
                    Log.e("MAIN", "Voice search playback failed for query='$query'", t)
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(this))
        } catch (t: Throwable) {
            Log.e("MAIN", "Failed to start voice search playback for query='$query'", t)
        }
    }

    private fun resolveDisplayName(uri: android.net.Uri): String? {
        return try {
            contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            } ?: uri.lastPathSegment
        } catch (t: Throwable) {
            Log.w("MAIN", "Failed resolving display name for uri=$uri", t)
            uri.lastPathSegment
        }
    }

    private fun importAndPlayPlaylistUri(uri: android.net.Uri) {
        val app = application as? AMARadioApp ?: return
        scope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) { resolveDisplayName(uri) }
                val imported = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(uri)?.use { stream ->
                            app.favouriteManager.importM3UWithMetadata(stream.bufferedReader(Charsets.UTF_8))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "Failed importing playlist from ACTION_VIEW uri=$uri", t)
                        null
                    }
                }
                val loadedStations = imported?.stations
                if (!loadedStations.isNullOrEmpty()) {
                    val playlistId = imported.amaradioPlaylistId
                    if (!playlistId.isNullOrBlank() && app.favoriteListManager.findListByIdSync(playlistId) == null) {
                        val fallbackName = com.ounben.amaradio.favorites.FavoritePlaylistM3U
                            .extractPlaylistNameFromFilename(displayName)
                            ?: getString(R.string.favorite_list_imported_default_name)
                        val resolvedName = imported.playlistName?.ifBlank { null } ?: fallbackName
                        val (importedListId, finalName) = app.favoriteListManager.importPlaylist(
                            requestedListId = playlistId,
                            playlistName = resolvedName,
                            stations = loadedStations,
                            replaceExisting = false
                        )
                        val toastMsg = try {
                            getString(R.string.notify_playlist_imported, finalName, loadedStations.size)
                        } catch (_: Throwable) {
                            "$finalName (${loadedStations.size})"
                        }
                        Utils.showToast(this@ActivityMain, toastMsg)

                        val isolated = loadedStations.map { s -> s.copy().apply { playableUrl = s.playableUrl } }
                        val queue = InMemoryStationQueue(
                            applicationContext,
                            isolated,
                            source = com.ounben.amaradio.service.PlaybackSource.SOURCE_FAVORITES,
                            playlistId = importedListId
                        )
                        val firstToPlay = isolated.first().apply { this.queue = queue }
                        PlayerServiceUtil.play(firstToPlay)
                    } else {
                        app.favouriteManager.addMultiple(loadedStations)
                        val msg = try {
                            val template = getString(R.string.notify_load_playlist_ok)
                            String.format(
                                java.util.Locale.getDefault(),
                                template,
                                loadedStations.size,
                                "",
                                displayName.orEmpty()
                            )
                        } catch (_: Throwable) {
                            "${loadedStations.size}"
                        }
                        Utils.showToast(this@ActivityMain, msg)

                        val firstToPlay = loadedStations.first().copy().apply {
                            playableUrl = loadedStations.first().playableUrl
                            queue = app.favouriteManager
                        }
                        PlayerServiceUtil.play(firstToPlay)
                    }
                } else {
                    Utils.showToast(this@ActivityMain, R.string.notify_load_playlist_nok)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "ACTION_VIEW playlist handler failed for uri=$uri", t)
                Utils.showToast(this@ActivityMain, R.string.notify_load_playlist_nok)
            }
        }
    }

    private fun triggerSaveM3U() {
        val launched = BackupFileHelper.launchCreateDocument(
            context = this,
            mimeType = "audio/x-mpegurl",
            fileName = DEFAULT_M3U_EXPORT_NAME
        ) { intent ->
            saveM3ULauncher.launch(intent)
        }
        if (!launched) {
            exportM3UFallback()
        }
    }

    private fun exportM3UFallback() {
        val app = application as? AMARadioApp
        if (app == null) {
            Log.e("MAIN", "M3U fallback export failed: application is not AMARadioApp")
            Utils.showToast(this, R.string.notify_save_playlist_nok)
            return
        }
        scope.launch {
            Log.i("MAIN", "Starting M3U fallback export (All Favorites) as $DEFAULT_M3U_EXPORT_NAME")
            try {
                val result = BackupFileHelper.exportWithFallback(
                    context = this@ActivityMain,
                    fileName = DEFAULT_M3U_EXPORT_NAME,
                    mimeType = "audio/x-mpegurl",
                    chooserTitle = getString(R.string.nav_item_save_playlist)
                ) { stream ->
                    try {
                        app.favouriteManager.exportM3UFromDb(stream.bufferedWriter(Charsets.UTF_8))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("MAIN", "M3U fallback export write failed", t)
                        false
                    }
                }
                when (result) {
                    is BackupFileHelper.FallbackExportResult.SavedToDownloads -> {
                        Log.i("MAIN", "M3U fallback export saved to Downloads: ${result.displayPath}")
                        val msg = try {
                            getString(R.string.playlist_export_saved_downloads, result.displayPath)
                        } catch (_: Throwable) {
                            getString(R.string.notify_save_playlist_ok)
                        }
                        Utils.showToast(this@ActivityMain, msg)
                    }
                    BackupFileHelper.FallbackExportResult.SharedViaChooser -> {
                        Log.i("MAIN", "M3U fallback export shared via chooser")
                    }
                    BackupFileHelper.FallbackExportResult.Failed -> {
                        Log.w("MAIN", "M3U fallback export failed")
                        Utils.showToast(this@ActivityMain, R.string.error_no_file_manager)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "M3U fallback export failed", t)
                try {
                    Utils.showToast(this@ActivityMain, R.string.notify_save_playlist_nok)
                } catch (toastError: Throwable) {
                    Log.w("MAIN", "Failed to show M3U fallback error toast", toastError)
                }
            }
        }
    }

    private fun triggerLoadM3U() {
        val launched = BackupFileHelper.launchOpenFileWithFallback(
            context = this,
            mimeType = "*/*",
            extraMimeTypes = arrayOf(
                "audio/x-mpegurl",
                "audio/mpegurl",
                "application/vnd.apple.mpegurl",
                "application/x-mpegurl",
                "text/plain",
                "application/octet-stream",
                "*/*"
            ),
            chooserTitle = getString(R.string.nav_item_load_playlist)
        ) { intent ->
            loadM3ULauncher.launch(intent)
        }
        if (!launched) {
            Utils.showToast(this, R.string.error_no_file_manager)
        }
    }

    private fun triggerExportBackup() {
        val dateStr = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault()).format(java.util.Date())
        val fileName = "AMARadio_Backup_$dateStr.zip"
        val launched = BackupFileHelper.launchCreateDocument(
            context = this,
            mimeType = "application/zip",
            fileName = fileName
        ) { intent ->
            exportBackupLauncher.launch(intent)
        }
        if (!launched) {
            exportBackupFallback(fileName)
        }
    }

    private fun exportBackupFallback(fileName: String) {
        val appContext = applicationContext
        scope.launch {
            try {
                val result = BackupFileHelper.exportWithFallback(
                    context = this@ActivityMain,
                    fileName = fileName,
                    mimeType = "application/zip",
                    chooserTitle = getString(R.string.settings_export_backup)
                ) { stream ->
                    BackupManager.exportBackup(appContext, stream)
                }
                when (result) {
                    is BackupFileHelper.FallbackExportResult.SavedToDownloads -> {
                        val msg = try {
                            getString(R.string.backup_export_saved_downloads, result.displayPath)
                        } catch (_: Throwable) {
                            getString(R.string.backup_export_success)
                        }
                        Utils.showToast(this@ActivityMain, msg)
                    }
                    BackupFileHelper.FallbackExportResult.SharedViaChooser -> Unit
                    BackupFileHelper.FallbackExportResult.Failed -> {
                        Utils.showToast(this@ActivityMain, R.string.error_no_file_manager)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "Backup fallback export failed", t)
                Utils.showToast(this@ActivityMain, R.string.backup_export_error)
            }
        }
    }

    private fun triggerImportBackup() {
        val launched = BackupFileHelper.launchOpenFileWithFallback(
            context = this,
            mimeType = "*/*",
            chooserTitle = getString(R.string.settings_import_backup)
        ) { intent ->
            importBackupLauncher.launch(intent)
        }
        if (!launched) {
            Utils.showToast(this, R.string.error_no_file_manager)
        }
    }

    private fun setupBroadcastReceiver() {
        scope.launch {
            try {
                AppEventManager.events.collect { intent ->
                    try {
                        when (intent.action) {
                            ACTION_HIDE_LOADING -> if (this@ActivityMain::mainViewModel.isInitialized) mainViewModel.setLoading(false)
                            ACTION_SHOW_LOADING -> if (this@ActivityMain::mainViewModel.isInitialized) mainViewModel.setLoading(true)
                        }
                    } catch (t: Throwable) {
                        Log.w("MAIN", "Failed to process app event: ${intent.action}", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("MAIN", "AppEventManager collector failed", t)
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == "theme_name" || key == "settings_language") {
            try {
                WidgetUpdateHelper.refreshAllWidgets(applicationContext)
            } catch (t: Throwable) {
                Log.w("MAIN", "Failed to refresh widgets on preference change ($key)", t)
            }
            try {
                recreate()
            } catch (t: Throwable) {
                Log.w("MAIN", "Failed to recreate ActivityMain on preference change ($key)", t)
            }
        }
    }

    override fun onDestroy() {
        voiceSearchController?.let { androidx.media3.session.MediaController.releaseFuture(it) }
        voiceSearchController = null
        try {
            sharedPref?.unregisterOnSharedPreferenceChangeListener(this)
        } catch (t: Throwable) {
            Log.w("MAIN", "Failed to unregister SharedPreferences listener", t)
        }
        pendingBackupImport = null
        BackupFileHelper.cleanupStagedImports(applicationContext)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DEFAULT_M3U_EXPORT_NAME = "playlist.m3u"
        const val ACTION_SHOW_LOADING = "com.ounben.amaradio.show_loading"
        const val ACTION_HIDE_LOADING = "com.ounben.amaradio.hide_loading"
        const val EXTRA_OPENED_IN_NEW_WINDOW = "com.ounben.amaradio.extra_opened_in_new_window"
        const val LAUNCH_EQUALIZER_REQUEST = 1
        const val MAX_DYNAMIC_LAUNCHER_SHORTCUTS = 4
        const val FRAGMENT_FROM_BACKSTACK = 777
    }
}
