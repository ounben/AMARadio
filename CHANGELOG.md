# Changelog
All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/).

## [1.71] - 2026-12-27
### Added
- **Scheduled Recording Time Zone Support (#207, FOSS)**: Added IANA time zone support for scheduled recordings (`RecordingScheduleTimeZoneHelper.kt`, `RecordingScheduleModel.kt`, `RecordingScheduleCoordinator.kt`, `RecordingScheduleUi.kt`, `RecordingScheduleUnitTest.kt`) with automatic station time zone suggestions from country/state metadata, searchable time zone picker, DST-safe scheduling, live device-local conversion previews, and full TalkBack announcements.
- **Android Auto Shuffle & Favorite Actions**: Added Shuffle (honoring the main app's shuffle setting) and add-to-Favorites custom actions to the Android Auto media session (`MediaSessionCallback.kt`, `PlayerService.kt`).
- **Show Favicons Setting (#102)**: Added a setting to enable or disable station favicons across the mobile app, TV settings, widgets, notifications, embedded recording tags, and Cast/FCast (`SettingsScreen.kt`, `SettingsViewModel.kt`, `TvSettingsScreen.kt`, `StationIconProvider.kt`, `Utils.kt`, `PlayerService.kt`, `WidgetImageLoader.kt`, `UtilsTest.kt`).
- **Cast Backend "None" Option (#212)**: Added a `None` option alongside Google Cast and FCast in cast settings (`CastBackend.kt`, `CastManager.kt`, `UnifiedCastButton.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `TvSettingsScreen.kt`, `CastBackendTest.kt`) to completely hide and disable casting.

### Changed
- **Scheduled Recording & Alarm Editor UI**: Aligned `RecordingScheduleEditorSheet`, `ScheduleStationPickerDialog`, and `ScheduleTimeZonePickerDialog` to the AMARadio Filter dialog design with vertical scroll indicators, uniform field labels, `surfaceVariant` controls, and single-row weekday repeat buttons in both `RecordingScheduleUi.kt` and `RadioAlarmUi.kt`.
- **Top Bar Order & Sleep Timer Placement**: Moved the Sleep Timer into the top overflow menu (showing remaining time and active amber highlight) and standardized top bar action order to Search, Recording, and Cast/FCast (`MainTopBar.kt`).
- **ZIP Backup Import Confirmation**: Simplified ZIP backup import count messaging across mobile and TV import dialogs (`BackupManager.kt`, `ActivityMain.kt`, `FavoriteListDialogs.kt`, `AdaptiveDragAndDrop.kt`, `TvMainActivity.kt`, `values-*/strings.xml`).

### Fixed
- **Android Auto Voice Search & Station Search (#206 by @jmozmoz)**: Fixed voice search playback internal errors by caching resolved stations and adding `getOrLoadStationById` fallback; enabled Media3 library search commands and paged `onGetSearchResult`; fixed the `MEDIA_PLAY_FROM_SEARCH` intent filter and forwarding in `ActivityMain`; and improved voice query normalization (spelled-out callsigns, concatenated digits, trailing app-name cleanup, clickcount ranking, cold-start readiness, and empty-list fallback) with unit tests (`AMARadioBrowser.kt`, `MediaSessionCallback.kt`, `ActivityMain.kt`, `AndroidManifest.xml`, `AMARadioBrowserVoiceQueryTest.kt`).
- **Android 15/17 Audio Silence After Pause & Background Resume (#213, #214)**: Released in-app `Equalizer` and `DynamicsProcessing` audio effect sessions symmetrically on `PlayState.Paused` and ensured `startForeground()` runs before `requestAudioFocus()` when resuming from background (`PlayerService.kt`, `InAppEqualizerManager.kt`, `DynamicRangeCompressorManager.kt`).
- **Compose Text Field Autofill Context Menu Crash (#210)**: Prevented `IllegalStateException: LayoutNode should be attached to an owner` crashes on Android 17 (SDK 37) by filtering the Autofill action from Compose text field floating toolbars via `Modifier.disableAutofillContextMenu()` (`ComposeUtils.kt` and text input fields across app and TV dialogs).

## [1.70] - 2026-12-25
### Added
- **Native Android TV / Google TV Interface (#205)**: Added a dedicated 10-foot Leanback experience (`TvMainActivity`, `TvAppShell`, `TvTheme`, `TvDiscoverScreen`, `TvSearchScreen`, `TvFavoritesScreen`, `TvHistoryScreen`, `TvRecordingsAndTimersScreen`, `TvSettingsScreen`, `TvDialogs`, `TvAudioAndDeviceDialogs`, `TvTrackShareDialog`, `TvQrCode`, `TvQrCodeGeneratorTest`) with full D-Pad focus navigation, Grid and List station views, dedicated Search and Track History screens, TV-native dialogs (Equalizer, DRC, Station Gain, Sleep Timer, FCast, Playlists, Grid Picker, and Online Album Art lookup with privacy notice), offline QR code track sharing, vertical scroll indicators (`ScrollNavigation.kt`), aligned mini-player artwork, static fullscreen cover layout, light/dark themes, and new AMARadio TV banner assets (`drawable-*/tv_banner.png`, `docs/Figma/`).

### Changed
- **Native Compose Reorderable Lists & Grids**: Removed the external `sh.calvin.reorderable` dependency (`app/build.gradle`, `gradle/libs.versions.toml`, `NOTICES.md`) and replaced it with a native Jetpack Compose drag-to-reorder implementation (`ReorderableLazy.kt`) supporting 2D grid hit-testing, smooth edge auto-scrolling, and cancel/drop handling, verified by unit tests (`ReorderableLazyTest.kt`).
- **Track Web Search Engine**: Switched the track share dialog's web search link from DuckDuckGo to Google (`Dialogs.kt`).
- **Dependency Updates**: Updated `androidx.media3` (`1.11.2`), `play-services-integrity` (`1.7.0`), `activity-compose` (`1.13.1`), `core-ktx` (`1.20.0`), and `fragment-ktx` (`1.9.2`) in `gradle/libs.versions.toml`.

### Fixed
- **HLS Streams with Video Tracks & HTTP 302 Redirects (#209)**: Explicitly disabled video track selection (`C.TRACK_TYPE_VIDEO`) across all ExoPlayer instances (`ExoPlayerWrapper.kt`, `RecordingPlayer.kt`, `TvAudioAndDeviceDialogs.kt`), configured `AacMuxer` with `FLAG_IGNORE_H264_STREAM`, resolved post-redirect final URIs in `IcyDataSource.getUri()` so relative HLS segments resolve after HTTP 302 redirects, and added hardened error handling and debug logging.
- **M3U Favorites Export Order (#208)**: Fixed *"Export All Favorites"* station ordering and custom order persistence (`FavouriteManager.kt`, `FavoriteListManager.kt`, `CustomStationManager.kt`, `StationSaveManager.kt`, `UserDaos.kt`, `FavoriteListDialogs.kt`, `StationComposables.kt`, `ActivityMain.kt`, `BackupFileHelper.kt`), hardened M3U error handling/logging, and added unit tests (`FavouriteOrderPersistenceTest.kt`).
- **TV D-Pad Long-Press Context Dialog (#205)**: Prevented lingering D-Pad confirm key repeats and `KeyUp` events from immediately closing newly opened station context dialogs in TV Grid View (`TvTheme.kt`, `TvDialogs.kt`).

## [1.69] - 2026-12-18
### Added
- **Equalizer Presets (#146)**: Added built-in audio equalizer presets (`EqualizerPreset.kt`, `InAppEqualizerManager.kt`, `AudioDialogs.kt`) with localized labels across 89 languages and unit tests (`EqualizerPresetTest`).
- **Shake-to-Record & Enhanced Shake Detection (#195)**: Added **Start / Stop Recording** as a shake gesture action (`ShakeActionMode.RECORD`, FOSS) with distinct multi-pulse start/stop haptic patterns (`ShakeHapticStyle`), hardened 3-peak opposing-direction detection and higher sensitivity thresholds to avoid false triggers when setting the phone down, simplified `ShakeSettingsDialog`, and expanded unit tests (`ShakeDetectorUnitTest`).
- **Android 8/9 Recording Storage & SAF Fallback (#201)**: Added `RecordingStorageHelper` (`RecordingStorageHelper.kt`, `MediaWriter.kt`, `RecordManager.kt`, `RecordingsTab.kt`, `RecordingScheduleUi.kt`, `RecordButtonWithTimer.kt`, `Dialogs.kt`, `RecordDao.kt`) with Android 8 (SDK 26) SAF folder handling, automatic app-internal storage fallback, hardened error handling/logging, localized strings across 89 languages, and unit tests (`RecordingStorageHelperTest`).
- **Complete Backup v5 & Head-Unit Import Fallbacks**: Upgraded `BackupManager` to v5 with type-safe backup/restore of all app settings (`settingTypes`), Room `station_audio_settings` merge, post-restore refresh for locale/proxy/sync/equalizer/widgets, and full `radioAlarms` + `recordingSchedules` backup/restore (`RadioAlarmCoordinator`, `RecordingScheduleCoordinator`, `InAppEqualizerManager`); added `BackupFileHelper` with `ACTION_GET_CONTENT` and export fallbacks for car head units without system `documentsui`, plus `ACTION_VIEW` / `ACTION_SEND` `.zip` import with `backup.json` inspection and confirmation dialog (`ActivityMain`, `FavoriteListDialogs`, `BackupFileHelperTest`, `BackupManagerSettingsTest`).

### Changed
- **Adaptive Player UI & Static Fullscreen Cover (#186)**: Improved fullscreen cover, side panel, and player screens (`PlayerScreens.kt`, `MainScreen.kt`, `AdaptiveLayout.kt`, `AdaptivePreviews.kt`, `FullscreenCoverOverlay.kt`) with left-aligned text, equal 2-line title and artist typography, and `TextMeasurer`-locked static slot heights and artwork positioning so cover art and text rows never jump on station switches or delayed metadata.
- **Localization & Documentation (#191, #195)**: Updated DRC/Compressor terminology and synchronized all new Equalizer, Recorder, Shake, and Backup strings across 89 supported languages (`values-*/strings.xml`), and added Google Play privacy policy text (`docs/Privacy/PrivacyPolicy_GooglePlay.txt`).

### Fixed
- **Shuffle & Shake List Scope (#195)**: Fixed stale closures and Settings-screen fallback in `MainScreen` shuffle/shake (`ShakeSettings.resolveEffectiveListRoute`), ensuring Shuffle selects from the active list **only** in Favorites while picking from the full station database across Stations (Local and all Filter tabs), History, and Search.
- **Stations Active Tab Restoration**: Hoisted `FilterViewModel` to `MainScreen`, restricted `TabsScreen` auto-scrolling strictly to explicit `+` add-tab taps instead of async Room DB loads, and preserved `activeStationsSubTab` when navigating back from Favorites to Stations (`MainScreen.kt`, `MainViewModel.kt`, `TabsScreen.kt`).

## [1.68] - 2026-12-15
### Added
- **Dynamic Range Compression / Night Mode (#188, #191)**: Added crash-safe real-time Dynamic Range Compression & Limiting (`DynamicRangeCompressorManager.kt`, `DynamicRangeCompressionDialog`, `StationDrcDialog`) powered by Android API 28+ `DynamicsProcessing` (1-band fullband MBC + Limiter) alongside `InAppEqualizerManager` and `VolumeNormalizationAudioProcessor`, with **Off**, **Gentle / Balanced**, and **Night Mode (Strong)** presets, global and per-station Room overrides (`StationAudioManager`, `StationAudioEntity`), explicit `AudioEffect.setEnabled` status checks, debug-gated logging, localized strings across 89 languages, and unit tests (`DynamicRangeCompressorTest`).
- **Shake Gesture to Skip or Play Random Station (#195)**: Added configurable shake gesture controls (`ShakeDetector.kt`, `ShakeSettings.kt`, `ShakeSettingsDialog.kt`, `MainScreen.kt`, `PlayerService.kt`, `StationDao.kt`) with **Off**, **Next station**, and **Random station** (from current list or entire station database — also aiding fast TalkBack browsing), adjustable sensitivity (**Low**, **Medium**, **High**), optional **Work in background / screen off** while playing, **Ignore while recording**, and **Haptic feedback**, complete with hardened error handling/logging, localized strings across 89 languages, and unit tests (`ShakeDetectorUnitTest`).
- **Modular HLS & ID3 Stream Metadata Extraction (#198)**: Added a decoupled, general metadata normalization layer (`NormalizedTrackMetadata.kt`, `TrackMetadataNormalizer.kt`, `MetadataHandler.kt`, `StreamLiveInfo.fromStructured`) that extracts artist, track, album, and validated cover art URLs from standard ID3 frames (`TIT2`, `TPE1`, `TPE2`, `TALB`), ID3 grouping (`TIT1`), and structured `TEXT`/`TXXX`/comment JSON or key-value payloads (prioritizing active/present tracks while excluding `future`/commercial entries), alongside Vorbis comments and `MediaMetadata` fallbacks, with `Locale.ROOT`-safe handling, stale-title cleanup (`ExoPlayerWrapper.kt`, `RadioPlayer.kt`), and unit tests (`TrackMetadataNormalizerTest`, `MetadataHandlerTest`).

### Changed
- **UI Theme Consistency, Contrast & Icons (#194)**: Unified icon tints to `onSurface` across top bar, dialogs, filters, settings, recorder, and player views (`MainTopBar.kt`, `Dialogs.kt`, `SettingsScreen.kt`, `FilterScreen.kt`, `StationComposables.kt`, `RecordingsTab.kt`, etc.), switched the sleep timer icon to `Icons.Filled.Bedtime`, improved settings title (`onSurface`) and player artist/title contrast (`PlayerScreens.kt`, `TabletopPlayerScreen.kt`, `FullscreenCoverOverlay.kt`), and added vertical scroll indicators to `ShakeSettingsDialog` and `StationOptionsDialog`.
- **JDK / JVM 25 Upgrade**: Upgraded Java/Kotlin compilation target and GitHub Actions / F-Droid reproducible build workflows (`app/build.gradle`, `.github/workflows/AMARadio-FOSS-ci.yml`, `.github/workflows/fdroid.yml`, `F-Droid_reproducible_build_testserver.md`) from JDK 21 to JVM 25.
- **Release Signing & Privacy Policy**: Encapsulated release signing configuration via `AMARADIO_KEYSTORE_*` environment variables / local `keystore.properties` (leaving release builds unsigned in CI and F-Droid reproducible builds) and updated `PrivacyPolicy.md` for v1.68.

### Fixed
- **Android 15+ Media3 Codec Release Leak Prevention**: Overrode `DefaultRenderersFactory.buildAudioRenderers(...)` in `ExoPlayerWrapper.kt` to instantiate `MediaCodecAudioRenderer` with `loudnessCodecController = null`, preventing the Media3 1.11.1 `LoudnessCodecController.removeMediaCodec()` leak path before `codec.release()` on API 35+ while keeping in-app loudness normalization (`VolumeNormalizationAudioProcessor`) and DRC intact.
- **TalkBack Accessibility Semantics (#168)**: Removed `clearAndSetSemantics` overrides across player, station, filter, fullscreen cover, tabletop, and audio output views (`PlayerScreens.kt`, `TabletopPlayerScreen.kt`, `FullscreenCoverOverlay.kt`, `StationComposables.kt`, `MainScreen.kt`, `FilterScreen.kt`, `AudioOutputSwitcher.kt`) so TalkBack preserves full child accessibility nodes and actions.
- **Station Favicon Tap Pass-Through with Drag & Drop**: Replaced `Modifier.dragAndDropSource` in `AdaptiveDragAndDrop.kt` with a custom `StationDragSourceNode` so tapping station favicons in List and Grid views works reliably without being intercepted by drag gestures.
- **Scheduled Recording Duration Field Cursor & Focus**: Fixed cursor positioning and numeric focus behavior in the `RecordingScheduleUi` Minutes input field (with unit tests in `RecordingScheduleUnitTest`).

## [1.67] - 2026-12-14
### Added
- **Adaptive Large-Screen & Multi-Pane UI (#186)**: Upgraded AMARadio to Google Play Adaptive App Quality Tier 1 across phones, foldables, tablets, Chromebooks, and desktop windows using Material 3 Adaptive (`WindowSizeClass`, `NavigationSuiteScaffold`, `SupportingPaneScaffold`, `AdaptiveLayout.kt`), switching seamlessly between a bottom navigation bar (`Compact`), navigation rail (`Medium` / landscape), and collapsible permanent navigation drawer (`Expanded`) alongside a resizable, collapsible `SidePanelPlayer` pane, centered readable widths (`840dp` max), bounded dialogs/bottom sheets, and two-pane layouts in `StarredScreen` (playlists sidebar + stations) and `SettingsScreen` (categories + About/Server Info).
- **Foldable Postures & Hinge Awareness (#186)**: Added `WindowInfoTracker` / `FoldingFeature` posture detection (`rememberFoldablePostureState`), a dedicated split-screen `TabletopPlayerScreen` for horizontal `HALF_OPENED` tabletop posture (distance-readable cover art and live metadata above the hinge, unobstructed hinge gap, large controls and quick Favorites/Track History/History tabs below), and hinge-aligned `Book` posture splitting the station list and player across vertical folds.
- **Desktop Input, Keyboard Shortcuts, Hover & Right-Click (#186)**: Added `AdaptiveInput.kt` with high-contrast `AmaradioAmber` keyboard focus rings, hover states, pointer hand cursors, tooltips (`AmaradioTooltip`), right-click context menus on station items, `>= 48dp` interactive touch targets, and global shortcuts (`Space`, `Ctrl+F` / `/`, `Esc`, `Ctrl+Left/Right`, `Ctrl+1..4`, `Ctrl+G`, `Ctrl+R`, `Ctrl+Shift+S`, `F11`) exposed via `ActivityMain.onProvideKeyboardShortcuts`.
- **Multi-Instance, Multitasking, File Handler, Audio Switcher & Fullscreen Cover (#186)**: Enabled Android Multi-Instance support (`PROPERTY_SUPPORTS_MULTI_INSTANCE_SYSTEM_UI`, *"Open in new window"* action with `FLAG_ACTIVITY_LAUNCH_ADJACENT` sharing `PlayerService` safely), adjacent multi-window external URL launching, `ACTION_VIEW` file-handler intents for `.m3u` / `.m3u8` / `.pls` playlists, native System Audio Output Switcher (`AudioOutputSwitcher.kt` via `MediaRouter2.showSystemOutputSwitcher()` with fallback dialog), and immersive Fullscreen Cover Mode (`FullscreenCoverOverlay.kt` via `Activity.requestFullscreenMode()`).
- **In-App & Cross-App Drag & Drop (#186)**: Added `AdaptiveDragAndDrop.kt` supporting touch, mouse, and stylus drag-and-drop: drag stations onto the Favorites navigation item, onto favorite playlist rows/chips (`FavoriteListManager.addStationToList`), onto the `SidePanelPlayer`/`MiniPlayer` to play immediately, or out to other apps as `"Station Name – Stream-URL"`; drop external HTTP(S) stream URLs (opening a prefilled `AddEditCustomStationDialog` with direct Play/Save) or single/batch `.m3u`/`.m3u8`/`.pls` files into AMARadio using `requestDragAndDropPermissions`.
- **Multi-Device Compose Previews & Adaptive Unit Tests (#186)**: Added `@PreviewScreenSizes`, Foldable Tabletop/Book, Desktop, and `SidePanelPlayer` Compose previews (`AdaptivePreviews.kt`) and JUnit 5 tests (`AdaptiveLayoutTest.kt`) covering breakpoints, navigation suite resolution, foldable postures, content padding, and drag-and-drop helpers.

### Changed
- **Adaptive State Preservation & Dynamic Insets (#186)**: Migrated transient UI, filter, dialog, and player states to `rememberSaveable`, replaced hardcoded MiniPlayer/RecordingStatusBar bottom offsets with measured dynamic padding, updated `AndroidManifest.xml` for full resizability, and synchronized all new adaptive UI strings across 89 supported languages (`values-*/strings.xml`).

## [1.66] - 2026-12-13
### Added
- **Previous/Next Order After Restart Setting (#193 by @jmozmoz)**: Added *Startup behaviour → Previous/next after restart* (`PlaybackSource`, `SettingsScreen`, `SettingsViewModel`), keeping *"Playback history (classic)"* as the default while *"List the station was played from"* restores the last station together with its source list (favorites, favorite playlists, custom & local filter lists, playback history, or custom stations) across app restarts, widgets, alarms, media keys, and Android Auto, with localized strings across 89 languages and unit tests (`PlaybackSourceUnitTest`). Originally contributed by @jmozmoz (ported from the RadioDroid fork by @xueshi86).

### Fixed
- **Duplicate Media Key Skips (#193 by @jmozmoz)**: Ignored repeated skip requests within 300 ms when media keys start `PlayerService`, ensuring a single key press skips one station.
- **Android Auto Reconnection After Swiping App Away**: Updated `PlayerService` (`onTaskRemoved`, `ensureMediaSession`, `onBind`) to unbind cleanly on task removal, recreate `MediaLibrarySession` on demand, and never return the internal AIDL binder for `MediaBrowserService`/`MediaLibraryService`/`MediaSessionService` intents.
- **Queue Restoration, Filter Lists & Isolated Copies (#193)**: Resolved cold-start restore races across `PlayerService`, `MediaSessionCallback`, `PlayerViewModel`, and `FavoriteListManager`; unified filter/local list loading and sorting (`PlaybackSource`, `AMARadioBrowser`, `FilterScreen`, `TabsScreen`); isolated station copies in `StarredScreen`, `CustomStationsTab`, and `MainScreen` shuffle; aligned `customStationManager` fallbacks; and hardened `PlaybackSource` error handling and debug logging.
- **Auto-Load Filter Lists After Backup Import**: Automatically reloads and populates all configured custom filter tabs (including language-only filters) immediately after `BackupManager.importBackup()` without manual re-confirmation, and invalidates cached filter queues.

## [1.65] - 2026-12-12
### Added
- **Radio Alarm Fallback Wake-Up Tone**: Added `RadioAlarmFallbackTone` with a 25-second playback watchdog in `PlayerService` so if a scheduled radio alarm cannot play its station (empty URL, startup/player error, denied audio focus, or connection stall), a looping alarm warning tone automatically plays on `AudioAttributes.USAGE_ALARM` (system alarm ringtone with `ToneGenerator` fallback, `PARTIAL_WAKE_LOCK`, and 5-minute safety auto-stop) along with a high-priority `CATEGORY_ALARM` **Stop** notification (`RadioAlarmReceiver.ACTION_STOP_FALLBACK_TONE`) and an in-app **Stop** dialog (`MainScreen.kt`).
- **Scheduled Recording "Play Audio" Option (FOSS)**: Added an optional `playAudio` ("Play audio") toggle in `RecordingScheduleEditorSheet`, `RecordingScheduleCoordinator`, `RecordingScheduleReceivers`, `PlayerService`, and `RecordManager` (with unit tests in `RecordingScheduleUnitTest`) allowing scheduled recordings to play live audio aloud while recording.
- **Quick Unlimited Recording via Long-Press (FOSS)**: Updated `RecordButtonWithTimer` (`Modifier.combinedClickable` with accessible `onLongClickLabel`) so long-pressing the record button immediately starts an unlimited recording in both standard touch and TalkBack modes.

### Changed
- **Auto-Removal of Completed One-Shot Scheduled Recordings**: Automatically removes elapsed/completed one-shot scheduled recordings from the Scheduled Recordings overview (`RecordingScheduleCoordinator`, `RecordingScheduleModel`, `RecordingScheduleUi`, `RecordingScheduleUnitTest`).
- **Scheduled Recording & Alarm Editor Accessibility & Layout**: Updated `AccessibleTimePickerDialog` to default to keyboard time entry (`TimeInput`), distributed duration preset buttons (`30m`, `60m`, `120m`) evenly across the full width with an always-visible static Minutes input field, refined localized editor labels (`Minutes`, `Start time`, etc.), unified `"Custom"` labels to `label_custom`, and synchronized all new alarm/recorder strings across 89 supported languages (`values-*/strings.xml`).
- **CI & F-Droid Reproducible Build Workflow**: Added and refined the F-Droid reproducible APK verification workflow (`.github/workflows/fdroid.yml`) and renamed the FOSS CI workflow to `AMARadio-FOSS-ci.yml`.

### Fixed
- **HLS Playback via `.pls` / `.m3u` Playlists (#192)**: Added `PlaylistParser.isHlsContent` detection and `forceHls` propagation across `PlayStationTask`, `RadioPlayer`, `PlayerWrapper`, `ExoPlayerWrapper`, and `MediaPlayerWrapper` (with unit tests in `PlaylistParserTest`) so `.pls`/`.m3u` URLs delivering HLS manifests play reliably.
- **HLS Audio Streams with Embedded H.264 MPEG-TS Tracks**: Configured `DefaultHlsExtractorFactory` with `DefaultTsPayloadReaderFactory.FLAG_IGNORE_H264_STREAM` in `ExoPlayerWrapper` to fix playback of HLS radio streams containing H.264 TS payloads (such as Chinese HLS stations).

## [1.64] - 2026-12-08
### Added
- **Radio Alarm Clock**: Added a dedicated full-screen radio alarm manager (`RadioAlarmScreen`, `RadioAlarmEditorSheet`, `RadioAlarmManager`, `RadioAlarmReceiver`, `RadioAlarmBootReceiver`) available in both FOSS and Google Play builds, featuring one-shot date and repeating weekday alarms, per-alarm enable/disable switches sorted strictly by clock time, tap-to-edit and delete confirmation dialogs, Doze-resilient `AlarmManager.setAlarmClock` wakeup with `RadioAlarmWakeLock` and network readiness wait before starting `PlayerService`, and unit tests (`RadioAlarmUnitTest`).
- **Scheduled Radio Recordings (#104, FOSS)**: Implemented exact-time scheduled background recordings (`RecordingScheduleScreen`, `RecordingScheduleEditorSheet`, `RecordingScheduleManager`, `RecordingScheduleReceiver`, `RecordingScheduleBootReceiver`) supporting one-shot and repeating weekday schedules (including overnight midnight rollovers), per-schedule enable/disable switches sorted strictly by clock time, two-step station source filtering (Current, Favorites, Playlists, Recent, Custom), backup stop alarms, persistent failure tracking & notifications (`RecordingScheduleFailure`, `FailedScheduledRecordingCard` in `RecordingsTab` and `RecordingScheduleScreen`), live end-time / remaining-time display in `RecordingStatusBar`, and unit tests (`RecordingScheduleUnitTest`).
- **F-Droid Reproducible Build Guide (#187)**: Added verification documentation for reproducible FOSS builds (`F-Droid_reproducible_build_testserver.md`).

### Changed
- **Unified Alarm & Scheduled Recording UI & TalkBack Accessibility**: Aligned both screens and editors to AMARadio's color scheme (`onSurface` action icons in cards and `RecordButtonWithTimer` dropdown), `8dp` styling, `24dp` icons, visible `ScrollNavigationButtons`, static editor sheet height (keeping the date selector visible and grayed out when repeat is enabled), and clear TalkBack labels (`action_add_alarm`, `accessibility_date_disabled_repeat`, and full localized weekday names).
- **Player Cover Padding, Shuffle Button & Settings Ordering**: Refined player cover padding (`8dp` in `PlayerScreens.kt`), shuffle button layout (`MainScreen.kt`), and Appearance settings order for shuffle and scroll navigation toggles (`SettingsScreen.kt`).
- **Dependencies & Android 17 Predictive Back Update (#190)**: Updated Kotlin Gradle Plugin (`2.5.0`), Compose BOM (`2026.12.00`), `androidx.navigationevent` (`1.2.0`), `core-ktx` (`1.19.1`), `window` (`1.5.1`), `sqlite` (`2.7.1`), and `fragment` (`1.9.1`).
- **Global Localization Audit & Sync**: Translated and LLM-audited all new Scheduled Recording, Radio Alarm, and TalkBack strings across 89 supported language resource folders (`values-*/strings.xml`).

### Fixed
- **Bottom Navigation from Overlay Screens**: Popped transient overlay routes (`Alarm` and `ScheduledRecordings`) before switching bottom navigation tabs in `MainScreen.kt`.

## [1.63] - 2026-12-04
### Added
- **Contextual Shuffle Button**: Introduced a bottom-right floating shuffle button (`Icons.Default.Shuffle`) that immediately picks and plays a random station from the current scope (active catalog, selected favorite playlist, playback history, or filter tab) without reordering the displayed station list (`ScrollNavigation.kt`, `MainScreen.kt`, `StationDao.kt`).
- **Google Cast & FCast Artwork Server (#183)**: Implemented a local LAN artwork HTTP server (`CastArtworkServer.kt`) to stream album covers, web favicons, and generated station logos with unique `stationUuid` cache-busting parameters to Google Cast and FCast receivers.
- **Custom Google Cast Styling**: Applied AMARadio's brand Amber theme to Google Cast route picker dialogs and volume controls (`styles.xml`, `CastButton.kt`).

### Changed
- **Ultra-Fast Pre-Populated SQLite Database Snapshot Sync**: Upgraded full catalog sync in `DatabaseSync.kt` to download and atomically swap pre-indexed SQLite database archives (`stations.db.gz`) in 1–2 seconds with fallback CDN redundancy (`radiobrowser-fallback.ounben.com`).
- **Dual Export Tools**: Updated Python export tooling (`exporter.py` in VPS Docker and `export_mariadb_to_sqlite.py`) to generate pre-indexed `stations.db.gz` archives alongside JSON GZIP snapshots with 1-to-1 table parity and pre-populated `TagCache` and `LanguageCache` tables.
- **Appearance Settings Reorganization**: Moved shuffle button and scroll navigation button opt-out toggles into the Appearance category (`SettingsScreen.kt`, `SettingsViewModel.kt`) and synchronized translations across 89 languages.
- **Custom Station Layout Fix**: Adjusted `CustomStationsTab` floating action button padding to prevent overlap with bottom-right navigation buttons.

### Fixed
- **M3U Toast Exception Handling (#184)**: Added safe exception catching around M3U playlist import/export toast announcements.

## [1.62] - 2026-11-30
### Changed
- **Radio-Browser API Sync & Server Paging Optimization**: Increased API paging `limit` to 1,000 stations per chunk (`DatabaseSync.kt`, `DatabaseLoader.kt`), reducing API requests by over 60% for full database synchronization.
- **Server Failover & Redundancy Hardening**: Added `de2.api.radio-browser.info` alongside `de1.api.radio-browser.info` as an official fallback server (`RadioBrowserServerManager.kt`), enabling automatic server rotation when primary endpoints are unreachable.
- **Incremental Sync & Statistics Isolation**: Isolated incremental database sync (`json/stations/lastchange`) and server statistics (`json/stats`) to official `radio-browser.info` endpoints, preventing mirror fallback requests for background delta updates and displaying a clean error message (`"radio-browser.info is currently unreachable"`) when official servers are offline.
- **FCast Configuration in Play Flavor**: Refined `CastBackend` available backends to restrict the Google Play build flavor exclusively to Google Cast while retaining native FCast support in the FOSS build flavor.

## [1.61] - 2026-11-30
### Added
- **Playlist Import & Export (#118)**: Added M3U playlist import and export functionality (`FavoritePlaylistM3U`, `FavoriteListDialogs`, `FavoriteListManager`, `StationSaveManager`) allowing users to backup, restore, and share favorite station lists as `.m3u` files with unit tests in `FavoritePlaylistM3UTest`.
- **Track & Station Share Dialog**: Introduced a unified `ShareDialog` (`Dialogs.kt`) supporting direct track sharing (Apple Music, YouTube Music, MusicBrainz lookup links, plain text) and station details, accessible directly from the player screens and by tapping entries in `TrackHistory`.
- **Multi-Source Cover Art Fallbacks (#175)**: Enhanced `CoverArtLookupService` with iTunes and MusicBrainz fallback routing, along with static stream cover detection for station streams (e.g., SomaFM Indie Pop Rocks) to replace static logos with track artwork.
- **Top & Bottom Scroll Navigation Buttons**: Added quick `ScrollNavigation` buttons (`StationComposables.kt`, `FavoriteListDialogs.kt`) to quickly scroll to the top or bottom of any long list across station lists and dialogs.
- **Tag Search Chips & Country Flags in Fullscreen Player**: Added clickable tag chips to immediately search for stations with that tag, and added country flags directly in the Fullscreen Player views.
- **TalkBack Toast Accessibility (#168)**: Implemented `ToastAnnouncementBus` to properly announce status and action messages to TalkBack screen readers with appropriate accessibility importance.

### Changed
- **Global Localization Audit & Sync**: Updated string resource translations across 89 supported language resource folders (`values-*/strings.xml`).

## [1.60] - 2026-11-29
### Added
- **Android Auto Grid / List View Setting**: Added a dedicated `settings_android_auto_layout` preference in `SettingsScreen`, `SettingsViewModel`, and `AMARadioBrowser` (with unit tests in `AMARadioBrowserMediaIdTest`) allowing users to choose between Grid View and List View for playable station lists in Android Auto.
- **Custom Slider & Bottom Sheet Audio/Cast Controls**: Introduced `AmaradioSlider` and migrated `StationGainDialog`, `InAppEqualizerDialog` (`AudioDialogs.kt`), and `FCastConnectedDialog` (`FCastDeviceDialog.kt`) to Material 3 `ModalBottomSheet`s with consistent slider interactions and accessible TalkBack volume announcements (`fcast_volume`, #168).
- **Global Localization Audit & Sync**: Audited and synchronized all new UI, audio, album art, FCast, and Android Auto strings across all 89 language resource folders (`values-*/strings.xml`).

### Changed
- **App-Wide Resilience & Error Handling (#180)**: Hardened exception handling, null/IO guards, and safe fallbacks across all modules (`FCast`, `Google Cast`, `CoverArt`, `Recorder`, `Widget`, `Backup`, `DatabaseSync`, `Utils`, `Database`, `Audio`, `Data`, `TrackHistory`, `PlaylistParser`/M3U, `Service`, `Station`, `UI`, and core `App` classes).
- **UI Scaling Refinement (#170)**: Refined `UiScaler` (`80%`–`125%` in `5%` steps) with an updated slider UI in `SettingsScreen`, proportional `LocalDensity` scaling in `Theme.kt` preserving system `fontScale`, and layout adjustments across `Dialogs.kt`, `RecordingPlayer.kt`, and `ActivityMain.kt`.
- **Dialog Typography, Top Bar & Settings Polish**: Added `AmaradioTypography` (`Hyphens.Auto` + `LineBreak.Heading`) in `Theme.kt` to prevent single-character orphans in dialog titles across all languages, updated `MainTopBar` (`rememberTextMeasurer` + `BoxWithConstraints`) to automatically hide the `"AMARadio"` title text (retaining the cat icon with accessible `contentDescription`) when horizontal space is insufficient, removed the header album icon from `CoverArtSettingsDialog`, moved the RadioBrowser click counter option to the top of the **Other** section in `SettingsScreen`, and normalized line endings/EOF in `countries.json` (#171).

### Fixed
- **Cold-Start, FCast & Station-Switch Loud Audio Burst**: Eliminated transient loud playback bursts on cold start, FCast transitions, and station switches by adding a 60 ms priming mute and 150 ms quadratic fade-in ramp in `VolumeNormalizationAudioProcessor` (with unit tests in `VolumeNormalizationAudioProcessorTest`), pre-allocating `audioSessionId` synchronously with `StationAudioManager.onSettingsLoaded()`, preventing premature `PlayState.Playing` transitions in `ExoPlayerWrapper`, removing the forced `volume = 1.0` reset in `FCastManager.play()`, and offloading `Media3Utils` artwork decoding onto `Dispatchers.IO`.

## [1.59] - 2026-11-29
### Added
- **FCast Open-Source Casting Support (#133)**: Implemented native FCast v3 TCP protocol support (`FCastProtocol`, `FCastClient`, `FCastManager`, `FCastPlayerWrapper`) available in both Play and FOSS builds, including `_fcast._tcp.` mDNS discovery via Android `NsdManager` (`FCastDiscovery`), manual host/IP:port connection with last-host persistence, remote play/stop and volume control (`FCastDeviceDialog`), station favicon `thumbnailUrl` forwarding, and Media3 `SimpleBasePlayer` integration for seamless notification, lockscreen, and MediaSession synchronization.
- **Unified Cast Backend Selection (#133)**: Added `CastBackend` (`GOOGLE_CAST` / `FCAST`, selectable in `SettingsScreen` on Play builds and defaulting to FCast on FOSS builds) and `UnifiedCastButton` with Android 17+ `ACCESS_LOCAL_NETWORK` permission handling (moved into the shared main `AndroidManifest.xml`).
- **FCast Protocol Unit Tests (#133)**: Added `FCastProtocolTest` covering little-endian packet framing, v3 `PlayMessage` metadata serialization, MIME type detection, manual endpoint parsing (IPv4/IPv6/hostnames), `CastBackend` resolution, and an end-to-end loopback TCP handshake/playback/volume/keepalive test.

### Fixed
- **FCast Remote Playback Polish (#133)**: Deduplicated periodic receiver `PlaybackUpdate` heartbeats and unchanged `VolumeUpdate` callbacks in `FCastPlayerWrapper`, throttled volume slider updates with echo-settle guarding in `FCastDeviceDialog`, skipped local buffer polling and `InAppEqualizerManager` / `AudioEffect` session updates while casting remotely (`!currentPlayer.isLocal`), and reset `cachedAudioSessionId` when switching between local and remote players in `RadioPlayer`.

## [1.58] - 2026-11-28
### Added
- **Online Album Art Lookup & Stream Cover Extraction (#175)**: Added `CoverArtLookupService` supporting opt-in cover art lookup via MusicBrainz Cover Art Archive (with MusicBrainz-compliant `User-Agent` and `1.2s` rate limiting), iTunes Search API, or MusicBrainz + iTunes fallback, combined with a 3-step lookup cascade (stream-embedded `StreamUrl` artwork → album lookup → artist + title lookup), in-memory & disk caching, and live cover display in MiniPlayer, FullPlayer, SidePanelPlayer, MediaSession notifications, and Android Auto.
- **Dedicated Album Art Settings Dialog & Tab Activation Prompt (#175)**: Added `CoverArtSettingsDialog` with a master toggle, provider radio buttons, and an explicit privacy notice card; added a clickable hint card in the Album Art tab when online cover art lookup is turned off so users can enable MusicBrainz or iTunes directly from the player.
- **Player Tabs for Album Art & Track History**: Split the expanded player into dedicated **Album Art** and **Track History** tabs (`PlayerScreens.kt`) showing full artwork alongside persistent song history entries with saved album covers.
- **Persistent Track History Cover Cache**: Added `TrackCoverStorage` (`filesDir/track_covers/`, 10 MB cache cap) and capped `TrackHistoryEntry` (`MAX_HISTORY_ITEMS_IN_TABLE`) to the latest 200 entries with automatic cover cleanup on truncation and deletion.
- **Stream Status Indicator & Screen Reader Announcements (#168)**: Propagated specific playback error and warning resource IDs across `IPlayerService.aidl`, `PlayerService`, `PlayerServiceUtil`, and `PlayerViewModel` to show human-readable connection/error states directly in the player status row (`PlayerStatusRow` in MiniPlayer, FullPlayer, and SidePanelPlayer) and announce playback status transitions via `PlaybackStatusLiveRegion` in `MainScreen`.
- **Unit Tests**: Added `CoverArtLookupServiceTest`, `TrackCoverStorageTest`, and expanded `IcyDataSourceTest` and `AMARadioBrowserMediaIdTest`.

### Changed
- **Android Auto Unified Station List Queues**: Unified Android Auto station media IDs (`lststation_<listId>|<stationUuid>`) across Local, Filter, Favorites, History, Custom, and Search lists in `AMARadioBrowser`, `MediaSessionCallback`, and `PlayerService` so steering-wheel Next/Previous stays within the selected list.
- **ICY & Stream Metadata Parsing**: Removed the `1.2s` metadata throttling delay in `MetadataHandler`, switched `StreamLiveInfo` to a `data class` for reliable Compose recomposition, and improved title/artist regex parsing (including Unicode modifier dash `˗` and apostrophes `'`) and `StreamUrl` extraction in `IcyDataSource`.
- **Linked Notification & Audio Focus Settings**: Linked `settings_remove_notification_on_stop` and `settings_auto_resume_audio_focus` in `SettingsScreen` (`SettingsSwitch` with `enabled` state and hint) and `PlayerService` (`isAutoResumeAudioFocusEnabled`) so auto-resume is disabled while dismissing the notification on stop is active.

### Fixed
- **Background Audio Focus Denied Error with Dismiss Notification on Stop**: Released audio focus immediately on `FOCUS_LOSS_TRANSIENT` when `settings_remove_notification_on_stop` (or disabled auto-resume) is active and prevented premature `stopForeground` during `PlayState.PrePlaying` in `PlayerService`, eliminating Android 15+ *"Request for audio focus was not granted by the system"* toasts when returning to the homescreen after interrupting apps (e.g. TikTok).
- **TalkBack Blank Placeholder Readout (#168)**: Added `Modifier.clearAndSetSemantics {}` to empty placeholder lines in `PlayerScreens.kt` so TalkBack no longer reads `"Leertaste"` / `"space"` while keeping vertical player layout alignment stable.

## [1.57] - 2026-11-28
### Added
- **Automatic Volume Normalization & Per-Station Gain (#146)**: Added a Media3 `BaseAudioProcessor` (`VolumeNormalizationAudioProcessor`) in `ExoPlayerWrapper` combining optional real-time loudness normalization (high-pass filtered RMS targeting `-16 dBFS`, `-45 dBFS` silence gate, fast attack / slow release anti-pumping envelope, learned per-station start gain) with additive per-station manual gain (`-12 dB` to `+12 dB` in `0.5 dB` steps) and a smooth `tanh` soft-knee peak limiter (`-1 dBFS` threshold, `0.99` ceiling). Accessible via Settings (`Volume normalization` toggle) and each station's long-click menu (`StationOptionsDialog` → `StationGainDialog`) with live audio preview and Room/Backup persistence (`StationAudioEntity`, `StationAudioManager`, Room DB v10/v11, `BackupManager` v4).
- **Built-In 5-Band Equalizer with Per-Station Overrides (#146)**: Added a crash-safe built-in 5-band Equalizer (`InAppEqualizerManager`, `InAppEqualizerDialog`) powered by `android.media.audiofx.Equalizer` supporting global settings (accessible from the top-right overflow menu in `MainTopBar` and `SettingsScreen`) as well as optional per-station EQ overrides in `StationOptionsDialog` (automatically switching profiles on station transitions in `PlayerService` and `RadioPlayer`, with Room and ZIP backup persistence).
- **Audio Processor Unit Tests**: Added `VolumeNormalizationAudioProcessorTest` covering passthrough, standalone manual gain, fast attack on loud signals, slow release with silence gate, additive auto + manual gain with soft-limiter peak safety, learned gain persistence, and EQ band serialization.

### Fixed
- **Audio Session ID Propagation**: Exposed the active playback `audioSessionId` across `IPlayerService.aidl`, `PlayerService`, `PlayerServiceUtil`, and `RadioPlayer`, added `AudioEffect.EXTRA_CONTENT_TYPE = CONTENT_TYPE_MUSIC` to session broadcasts, and switched AMARadio's Equalizer UI exclusively to the built-in equalizer to avoid inconsistent OEM equalizer intents across Android devices.

## [1.56] - 2026-11-28
### Added
- **Android Auto Favorite Playlists (#118)**: Integrated custom favorite playlists directly into Android Auto's Favorites tab (`AMARadioBrowser`, `Media3Utils`, `ic_playlist_white_24dp`) with browsable playlist folders (`Name (count)`), localized "All" group header (`EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE`), ordered playlist station browsing (`playlist_<id>`), playlist-aware `InMemoryStationQueue` playback for steering-wheel Next/Previous (`MediaSessionCallback`, `PlayerService.buildPlaylistStationWithQueue`), voice-command playlist matching (`resolvePlaybackByKeywords`), live `notifyChildrenChanged` sync on playlist DB updates, and unit tests (`AMARadioBrowserMediaIdTest`).

### Changed
- **Android Auto Grid View for Stations**: Switched Android Auto playable station overviews (Local, Favorites, Playlists, History, Filters, Search) to Grid View (`EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM`) while keeping browsable folders (playlists and filter groups) in Category List View (`EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM`) via `LibraryParams.extras` in `AMARadioBrowser.onGetLibraryRoot` and `Media3Utils.buildFolderMetadata`.

## [1.55] - 2026-11-28
### Added
- **Playlist-Capable Full Widget (`AMARadioFullWidget`)**: Added a compact, block-styled playlist filter bar (`PlaylistFilterBar`) below the Favorites/History tabs with quick `<`/`>` playlist cycling and an inline scrollable `LazyColumn` playlist picker (`PlaylistPickerRow`), independent per-widget-instance filter and tab state via Glance `ActionCallback`s (`SwitchTabActionCallback`, `TogglePlaylistPickerActionCallback`, `SelectPlaylistActionCallback`, `CyclePlaylistActionCallback`), live Room database observation for playlists and playlist items (`WidgetUpdateHelper`), RemoteViews-safe vector icons, R8 keep rules for `WidgetPlaylistSummary`, and playlist-aware `InMemoryStationQueue` playback in `PlayerService` (`EXTRA_PLAYLIST_ID`).
- **Always-Visible AMARadio Amber Widget Scrollbar**: Styled Glance's `ListView` (`Glance.AppWidget.List` in `styles.xml`) with `widget_scrollbar_thumb.xml`, `fadeScrollbars="false"`, `insideOverlay`, and `smoothScrollbar="true"` so the widget scrollbar matches AMARadio's in-app `verticalScrollbar`.

### Changed
- **Single-Source-of-Truth Widget Theming**: Exported shared `AmaradioDarkColorScheme` and `AmaradioLightColorScheme` from `Theme.kt` and bridged `WidgetTheme` directly to them (respecting the in-app Dark/Light/System theme preference), migrated both `AMARadioFullWidget` and `AMARadioSmallWidget` to `GlanceTheme.colors`, aligned `colors.xml` `amaradioAmber` to `#FF8F00`, and triggered immediate widget refreshes in `ActivityMain` on theme or language changes.
- **Consistent Outline-Style Active Filters**: Replaced solid Amber fills on active filter controls with a clean neutral surface, solid `AmaradioAmber` border (`1.5dp` in app, `2dp` in widget), and bold Amber text/icons across `FavoritePlaylistFilterBar`, `RecordingsTab`, and `AMARadioFullWidget`, matching `FilterScreen`.

## [1.54] - 2026-11-28
### Added
- **Favorite Playlists (#118)**: Added custom favorite playlists (`FavoriteListManager`, `FavoriteListDialogs`, Room DB v9 `FavoriteListEntity`/`FavoriteListItemEntity`) with a playlist filter bar (`FavoritePlaylistFilterBar`), playlist management (`ManageFavoriteListsDialog`, `CreateEditFavoriteListDialog`, `DeleteFavoriteListConfirmDialog`), station assignment (`AssignFavoriteListsDialog`, `ManagePlaylistStationsDialog`), per-playlist station ordering, TalkBack-friendly playlist reordering (`PlaylistPositionPickerDialog`), ZIP backup/restore integration (`BackupManager`), and unit tests (`FavoriteListHelperTest`).
- **Scroll-to-Top & Scroll-to-Bottom Navigation (#168)**: Renamed `ScrollToTop.kt` to `ScrollNavigation.kt` and expanded the bottom-right control into stacked `48dp` Scroll-to-Top and Scroll-to-Bottom buttons (`ScrollNavigationButtons`) with instant list/scroll jumping (`scrollToItem`/`scrollTo`), localized `action_scroll_to_bottom` label, and coverage extended to `AboutScreen`.
- **Always-Visible AMARadio Amber Scroll Indicator**: Added a subtle, always-visible AMARadio Amber vertical scrollbar (`Modifier.verticalScrollbar`) on the right edge across all `LazyColumn`, `LazyVerticalGrid`, and `verticalScroll` views (including station tabs, favorites, playlists, recordings, filter, settings, server info, about screen, and proxy dialog).
- **Screen Reader List Count & Scroll Range Accessibility (#168)**: Added `ListAccessibility.kt` providing explicit `CollectionInfo`/`CollectionItemInfo` semantics across all lists and grids and emitting standard Android `TYPE_VIEW_SCROLLED` events (`fromIndex`, `toIndex`, `itemCount`, `eventTime`) directly from the virtual scrollable `LazyColumn`/`LazyVerticalGrid` node (via `RootForTest.semanticsOwner`) with TalkBack-aligned timing, enabling TalkBack and Jieshuo to announce item positions and visible scroll ranges.
- **Global Localization Update**: Synchronized all new Playlist and scroll navigation string keys across all 89 language resource folders.

### Changed
- **Unified Delete Icon & Playlist Styling**: Standardized delete actions across `MainTopBar`, `CustomStationsTab`, `RecordingsTab`, `FilterScreen`, `Dialogs`, and `FavoriteListDialogs` using the new `delete_24.xml` vector drawable, and aligned playlist dialogs and chips with AMARadio theme colors (#118).

### Fixed
- **Duplicate TalkBack Reorder Button Announcement (#168)**: Merged nested drag-handle containers into a single interactive `Box` with `Role.Button` and merged semantics in `StationComposables` and `FavoriteListDialogs` so screen readers announce the reorder control once instead of twice.

## [1.53] - 2026-11-27
### Added
- **Live Recording Status Bar (`RecordingStatusBar`)**: Displays a compact status bar directly above the MiniPlayer, FullPlayer, and landscape SidePanelPlayer while a background recording is active, showing a record indicator, truncated station name, live elapsed time, file size (`KB`/`MB`), accessible spoken duration for TalkBack, and a direct stop button.
- **Active Recording Replacement Warning**: Starting a recording on another station while a recording is already active now shows a confirmation dialog (`ReplaceRecordingWarningDialog`); confirming cleanly stops and saves the running recording and immediately starts recording the new stream via isolated `RecordingSession` instances in `RecordManager`.
- **Always-Visible Scroll-to-Top Button (#168)**: Added a persistent bottom-right `ScrollToTopButton` across station lists, favorites, history, recordings, and settings that smoothly scrolls to the top, restores TalkBack focus to the first item, and dynamically stays clear of the MiniPlayer and Recording Status Bar.
- **Recording Player Playback Speed & Skip Controls (#168)**: Added playback speed selection (`0.5x`–`2.0x` with 1x reset), 15-second rewind/forward controls, and accessible TalkBack seekbar announcements in `RecordingPlayer`.
- **TV & Multi-Track HLS Stream Recording**: Added dynamic HLS playlist detection, MPEG-TS/fMP4 video-track stripping, and lossless audio extraction (`AacMuxer`, `HlsResolver`, `FormatParser`) for TV streams (e.g. MSNBC).
- **Recorder Timing & Container Unit Tests (#116)**: Migrated unit tests to `app/src/test/kotlin` and added `RecorderTimingFixesTest.kt` covering MP3 frame timing, Ogg granulepos/CRC32 handling, MPEG-TS multi-frame PES demuxing, and M4A 64-bit `mdat` cover-art chunk offset shifting.
- **Global Localization Update**: Synchronized 18 new UI and accessibility string keys (including `accessibility_sleep_timer_active_remaining`) across all 89 language resource folders.

### Changed
- **Top Bar Sleep Timer & TalkBack Active State (#168)**: Moved the Sleep Timer button into the main TopBar (using `ic_timer_play_24dp` with Amber tint when active and localized TalkBack remaining-duration `stateDescription` via ICU `MeasureFormat` + `accessibility_sleep_timer_active_remaining`) and moved the Filter shortcut into the overflow menu.
- **Custom Stations Add Button Layout**: Repositioned the Add Station FAB in `CustomStationsTab` to the left of `ScrollToTopButton` so the scroll-to-top button remains in its fixed bottom-right position without overlap.
- **Recording Pipeline & Player Overhaul**: Reworked recording finalization via collision-free temporary `.part` files, exact MP3 frame scanning with fresh Xing/Info seek headers (`Mp3FrameHelper`), Ogg page re-zeroing (`OggStreamHandler`), and `RecordingPlayer` duration/seeking synchronization.
- **Standardized Record Button Styling & Accessibility (#168)**: Aligned the record button color with standard AMARadio `onSurface` icon styling, added localized ICU `MeasureFormat` TalkBack announcements (`1 hour`, `2 hours`, `5 minutes`, etc.) to timer menus in `RecordButtonWithTimer` and `StationOptionsDialog` as well as `RecordingStatusBar`, and improved TalkBack labels and clear buttons for station and date filters in `RecordingsTab`.

### Fixed
- **AudioFocus Main-Thread ANR & Duplicate Playback Start (#178)**: Offloaded `AudioManager.requestAudioFocus` and `abandonAudioFocusRequest` Binder IPCs in `PlayerService` to a serialized background dispatcher (`Dispatchers.IO.limitedParallelism(1)`) with generation/cancellation guards (preventing ANRs during `AudioService`/`AudioFlinger` stalls while preserving Android Auto, Cast, and metered-warning cooldown behavior), and removed the redundant `Play()` call after `SetStation()` in `PlayerServiceUtil.play` and `GetRealLinkAndPlayTask`.
- **Sleep Timer TalkBack Decimal Readout & Touch Target Size (#168)**: Fixed the off-by-one `steps` calculation in `SleepTimerDialog` (`maxMinutes - minMinutes - 1` + integer rounding) so the slider snaps to exact 1-minute steps without fractional TalkBack announcements (e.g. `15.88` / `17.86`), added localized ICU `MeasureFormat` TalkBack descriptions for all preset chips (`5 min`–`2 h`) and slider values, and increased all dialog buttons/chips to at least `48dp` height for Google Play Pre-Launch Report compliance.
- **WorkManager Direct Boot Crash (#177)**: Removed `android:directBootAware="true"` from `StationIconProvider`, guarded `SyncWorker.enqueue` with `UserManagerCompat.isUserUnlocked`, and switched `WorkManager` to on-demand initialization with an `InitializationExceptionHandler` in `AMARadioApp` to prevent `ForceStopRunnable` background crashes during Direct Boot on Android 16.
- **HLS MPEG-TS Multi-Frame PES Playback Errors**: Replaced Android `MediaExtractor` for MPEG-TS inputs in `AacMuxer` with Media3 `TsExtractor(MODE_HLS)` to split multi-frame PES packets into individual AAC frames with zero-based monotonic timestamps, fixing `UnexpectedDiscontinuityException` and external player (Musicolet) playback (e.g. BBC Radio 2).
- **Silent Fast-Start M4A Recordings After Cover Art Embedding**: Updated MP4 box parsing in `TagEmbedder` to handle 64-bit `mdat` (`size == 1`) boxes and recursively shift `stco`/`co64` chunk offsets whenever `moov` precedes `mdat` (e.g. BBC CWR).
- **User Room DB Startup Race Condition (#167)**: Awaited `AMARadioApp.userDbMigrationJob` in `StationSaveManager` and `PlayerService` so cold-start playback and station loading wait for Room DB initialization/migration.

## [1.52] - 2026-11-21
### Added
- **TalkBack Position-Picker Dialog for Favorites Reordering (#168)**: Tapping or double-tapping the reorder drag handle in the Favorites tab opens a direct `PositionPickerDialog` (`1` to `N`) with explicit position announcements (*"2. Radio Paradiso (current), Radio button, selected"*). Long-press & drag remains fully functional for sighted users.
- **Dedicated Clear Buttons in Filter Form (#168)**: Added dedicated, always-visible 'X' clear buttons next to every form field in `FilterScreen`.
- **TalkBack Single-Swipe Form Field Focus (#168)**: Refactored `CustomFilterField` and `DropdownFilterField` semantics so TalkBack navigates directly into form text fields in a single swipe without duplicate "None" node announcements.
- **Smart Focus on Blank Filter Tab Name (#168)**: Tapping "Filter anwenden" with a blank tab name automatically scrolls to the top of the form, opens the soft keyboard, and places focus directly into the "Tab umbenennen" field.
- **Recording Playback TalkBack Labels (#168)**: Added dedicated TalkBack action labels for recording playback (`action_play_recording` / `action_pause_recording`) to prevent confusion with the main radio player.
- **Global Localization Update**: Synchronized all 7 new string keys across 88 language resource folders.

### Changed
- **Top Menu Search Query Retention (#164, #168)**: Search query and search results list remain active on screen when starting a radio station, allowing users to sample multiple stations without re-typing their search.
- **Non-Draggable Filter BottomSheet**: Locked `ModalBottomSheet` from being accidentally dismissed on swipe-down gestures (`confirmValueChange = { targetValue -> targetValue != SheetValue.Hidden }`, `dragHandle = null`), using an explicit Navigation Back Arrow button instead.
- **TalkBack Single-Flow Selection Lists**: Refactored country selection rows in `MultiSearchableSelectionDialog` and `SearchableSelectionDialog` to use native `Modifier.toggleable(role = Role.Checkbox)` for seamless announcement without artificial delays (*"Andorra, Checkbox, unchecked"*).
- **Dependency Updates**: Updated Gradle (`9.5.3`), Jetpack Compose BOM (`2026.11.01`), Lifecycle (`2.11.1`), Lifecycle Compose (`2.11.1`), and Kotlinx Serialization JSON (`1.13.0`).

### Fixed
- **Lazy List Boundary Clipping (#168)**: Applied `clipToBounds()` and bottom `contentPadding` to `LazyColumn` and `LazyVerticalGrid` so TalkBack swiping cleanly scrolls through all list items above the MiniPlayer.

## [1.51] - 2026-11-21
### Added
- **Backup & Restore Includes Settings & Custom Filters (#172)**: Extended ZIP backup and restore format to include all App Settings (`SharedPreferences`) and Custom Filter Tabs (`filter_tab` SQLite table) with full backward compatibility for older backup files.
- **Enhanced Accessibility & TalkBack Announcements (#168)**:
  - Fixed country flag emoji reading in station lists, filter dialogs, and players by passing localized country names instead of raw Unicode character codes ("1f1e9 1f1ea").
  - Fixed double-reading on player controls using `clearAndSetSemantics` and updated player buttons to clean `PlayCircle` / `PauseCircle` icons.
  - Added native `Role.Switch` and `ToggleableState` semantics to Settings switches for automatic localized On/Off state announcements.
  - Emitted system-level `TYPE_ANNOUNCEMENT` accessibility events for Toasts ("Recording saved", "Favorites deleted", "History deleted").
  - Isolated Accessibility traversal when Fullscreen Player is open to prevent TalkBack focus leakage to background station lists.
  - Separated immediate recording start/stop from a dedicated 48dp x 48dp timer button with localized "Stop recording" (`action_stop_recording`) and "Unlimited" (`timer_infinite`) strings.

### Changed
- **Playback Navigation & Queue Management (#174)**:
  - Attached `InMemoryStationQueue` snapshots to active station lists so Next (`>|`) and Previous (`|<`) buttons cycle through the current tab's stations without switching to Favorites.
  - Standardized Statistics / Server Info screen tabs to match the exact AMARadio tab bar background (`secondary`) and Amber indicator style.

### Fixed
- **History Ping-Pong Navigation Loop (#174)**: Fixed a bug where playing a station from history updated its timestamp and moved it to Index 0, causing Next (`>|`) and Previous (`|<`) to loop endlessly between two stations.
- **History Deletion Synchronization**: Deleting history now clears both station history (`station_history`) and track history (`song_history`).
- **Sequential ZIP Restore (#173)**: Fixed a thread race condition during ZIP import that caused random favorite station order by enforcing sequential `addMultiple` processing.
- **Active Filter Field Highlighting**: Active/filled filter fields in `FilterScreen` highlight with an Amber border, Amber icon, and Amber bold text.

## [1.50] - 2026-11-20
### Added
- **Complete Accessibility Audit (#168)**: Added explicit Compose `.semantics { contentDescription = ... }` labels to all interactive UI components, player controls, reorder drag handles across 23 languages, and recording filter chips for full screen reader (TalkBack) and Google Play Console Accessibility Scanner compliance.

## [1.49] - 2026-11-16
### Added
- **Lossless Direct ADTS AAC Stream Recording**: Replaced fragile M4A container encapsulation with direct, lossless ADTS `.aac` file recording (`audio/aac`), eliminating 0-byte file corruptions and ensuring 100% full audio capture on all AAC/AAC+ streams.
- **Search Query Retention & Smart Cursor Positioning**: Retains the user's typed search query when clicking on stations or temporarily closing search, automatically re-running the search and placing the text cursor at the end of the query (`TextRange(searchQuery.length)`) upon reopening search.
- **Google Play Flavor Build Isolation**: Implemented `show_recorder_button` Gradle build flavor boolean resource (`play` = `false`, `foss` = `true`), hiding recording buttons and tabs in the Google Play Store build while keeping 100% of the recorder backend code intact in the project.
- **Local Database Update**: Updated offline station cache database `radio_browser_database.db` to 2026-11-16.

### Changed
- **Lifecycle-Aware State Collection (#160)**: Refactored 15 UI screens and Composables to use `collectAsStateWithLifecycle()`, automatically pausing UI Flow collection when the app is backgrounded or the screen is off to save battery and CPU cycles.
- **UI Streamlining in Favorites Tab (#163)**: Removed redundant yellow favorite star icons from list items in the Favorites tab to give clean, prominent space to the reordering drag handle (`Icons.Default.DragHandle`).
- **Global Localization Audit**: Fully updated translations across 89 language resource folders with complete coverage for new UI strings and proper noun corrections.

### Fixed
- **Multi-Word Tag Filtering (#162)**: Fixed SQL query matching in `StationDao.kt` for tags containing spaces (e.g., `"public radio"`, `"classic rock"`), ensuring `REPLACE(lower(...), ' ', '')` is applied to both database tags and filter search parameters.
- **Locale-Invariant Country Codes & Formats (#161)**: Updated country code and recording format string transformations to use `Locale.ROOT`, preventing Turkish/Azerbaijani Dotted-I bugs (`i` $\rightarrow$ `İ`) in flag emojis and audio format labels.
- **Native AudioTrack Crash Prevention (#158)**: Configured `DefaultAudioSink` with `OFFLOAD_MODE_DISABLED` and enforced 16-bit PCM output (`setEnableFloatOutput(false)`), eliminating native `__memcpy_aarch64_simd` crashes on Android 17 / Pixel 8 Pro devices.
- **External Player Exception Guard (#159)**: Wrapped external player launches in `PlayStationTask` with `try-catch (ActivityNotFoundException)`, displaying a clean notification (`R.string.error_external_player_not_found`) if no external audio player app is installed.

## [1.48] - 2026-11-10
### Added
- **OGG Stream Recording & Synchronization**: Added live Ogg stream BOS (Beginning of Stream) page synchronization, zero-basing granulepos values, and recalculating 32-bit Ogg page CRC32 checksums (RFC 3533 polynomial `0x04C11DB7`) to ensure recorded `.ogg` files start at sample 0 and pass FFmpeg, VLC, and Musicolet validation without CRC mismatches.
- **OggFLAC Codec Detection & Extension Mapping**: Added Ogg packet payload analysis (`\x01vorbis`, `OpusHead`, `\x7fFLAC` / `fLaC`) in `FormatParser.kt` to detect OggFLAC streams, mapping them to standard `.oga` extension for seamless hardware/software decoder routing.
- **Full Player Favorite Removal Confirmation**: Added a confirmation dialog (`R.string.detail_unstar`) when tapping the filled favorite star in the Fullscreen Player, preventing accidental deletion of favorite stations.

### Changed
- **MediaStore Duration Normalization**: Ensured `MediaStore.Audio.Media.DURATION` and SQLite recording table duration always use measured `wallClockDurationMs` (e.g. 14s instead of live Icecast server uptime 22h), resolving 22-hour duration displays across external audio players.
- **Gradle Wrapper Upgrade**: Updated Gradle build toolchain to version `9.5.1`.

### Fixed
- **MP3 Preroll & Xing Header Neutralization**: Automatically neutralizes Xing/Info VBR headers in Frame 0 of MP3 files containing preroll ads, preventing ExoPlayer and C++ `MediaPlayerNative` from capping playback and seeking to 2.8 seconds.
- **Raw ADTS AAC Constant Bitrate Seeking**: Configured `AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING` in Media3 ExoPlayer, enabling fluid timeline scrubbing and timestamp jumps for raw `.aac` recordings (e.g. *Fox News Radio*).
- **Filename Special Character Sanitization**: Enhanced filename sanitization (`sanitizeFileName`) to strip special characters (like `!`, `#`, `$`, `%`) from station names (e.g. *Dance Wave!*), preventing MediaStore `.pending` file locks.
- **Android 10 / Legacy Storage Fallback**: Added explicit directory creation (`targetDir.mkdirs()`) for legacy Android 8.0/9.0 (API < 29) devices without requiring `WRITE_EXTERNAL_STORAGE` manifest permissions on Scoped Storage.

## [1.47] - 2026-10-31
### Added
- **Lossless Live Stream Recording Engine**: Added real-time, lossless radio stream recording (`.mp3` & `.m4a`/`.aac`) directly to Android MediaStore (`Music/AMARadio/<StationName>/`) with an independent background service (`RecordService`) and notification controls.
- **Standalone Thread-Decoupled Recording Architecture**: Implemented a thread-decoupled Producer/Consumer engine (`ThreadDecoupledRecorder`) with a 256 KB in-memory ring queue and high-priority native Java thread (`Thread.MAX_PRIORITY`), completely isolating background stream recording from ExoPlayer station switches, GC pauses, and CPU spikes.
- **Timer & Auto-Stop Controls**: Integrated recording timer choices (`5 min`, `15 min`, `30 min`, `1 h`, `2 h`, `∞ Infinite`) directly into the Player control bar, Top Bar, and station long-press options menu.
- **Embedded ID3v2 Cover Art & Station Metadata**: Automatically embeds local cached station artwork (`station_icons/$stationUuid.jpg` or generated placeholder) into recorded MP3 audio files (`ID3v2.3 APIC`) without performing external network downloads. Saves full station metadata into the `recordings` table.
- **Floating Recording Player Window (`RecordingPlayer.kt`)**: Added a dedicated, floating playback window (`RecordingPlayerDialog`) with a real-time seekbar/timeline slider, station artwork, +10s/-10s skip controls, interactive song chapter navigation, and automatic restart on playback completion.
- **HLS (.m3u8) Stream Recorder**: Added real-time HLS playlist parsing (`HlsResolver.kt`) to stream and save raw audio segments loss-lessly without writing playlist text headers into audio files.
- **Automatic Storage Reconciliation**: Added automatic background scanning on opening the Recordings tab to detect and purge orphaned database entries for audio files deleted externally via File Managers or Google Files.

### Changed
- **Isolated OkHttp Recorder Client**: Configured a dedicated, isolated `OkHttpClient` instance with its own `ConnectionPool` and `Dispatcher` for recording, eliminating socket stalls and network contention when changing stations in the radio player.
- **Android Auto Media Resumption Fix**: Pre-initialized `PlayerService.itsCurrentStation` on cold start and added fallback to `app.historyManager.first` in `MediaSessionCallback.onPlaybackResumption`, ensuring Android Auto always resumes the exact most recently played station from AMARadio's history table instead of stale system-cached items.
- **100% Offline Raw Resource Loading**: Replaced dynamic string reflection (`getIdentifier`) in `FilterViewModel.kt` with direct resource IDs (`R.raw.radio_browser_country_cache`, `R.raw.radio_browser_tag_cache`, `R.raw.radio_browser_language_cache`), preventing R8 resource shrinker stripping and eliminating unwanted fallback network calls to `json/countrycodes`.
- **GZIP Fallback API Pause**: Added a 200 ms delay between sequential 1,000-station chunk fetches in `DatabaseSync.performApiFullSync()` to prevent rate-limiting on Radio-Browser servers.
- **About Screen VersionCode & Website Link**: Added dynamic `versionCode` display (e.g. `Version: 1.47 (173)`) and clickable website link (`https://www.amaradio.org`) in `AboutScreen.kt`.

### Fixed
- **Audio Frame Dropout & Crackling Prevention**: Eliminated audio frame dropouts and clicking in recorded MP3 files by enforcing exact byte reading (`RecordIcyStream`) and removing `Icy-MetaData: 1` headers from live recording requests.
- **Musicolet & MediaExtractor Compatibility (`w=0 e=4`)**: Encapsulated raw ADTS AAC streams into M4A/MP4 containers (`.m4a` / `audio/mp4`) via `AacMuxer.kt` and eliminated post-stream FileDescriptor truncation, resolving container parsing errors across external players.
- **AAC ADTS Magic Byte Detection**: Updated bitwise syncword masking in `FormatParser.kt` to evaluate layer bits (`(b1 and 0x06) == 0x00`) and station database codecs (`station.Codec`), accurately distinguishing ADTS AAC from MP3.
- **ExoPlayer Timeline Seeking for AAC/MP3**: Configured `AdtsExtractor` (`FLAG_ENABLE_CONSTANT_BITRATE_SEEKING`) and `Mp3Extractor` (`FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS`) flags in `RecordingPlayerDialog`, enabling smooth timeline seeking and timestamp jumps for all recorded files.
- **Graceful Disk Full Handling**: Added `onDiskError` exception handling in `ThreadDecoupledRecorder` to gracefully stop recording and finalize partial audio files cleanly if physical phone storage runs out (`ENOSPC`), displaying a clear user notification (`R.string.database_error_no_space`).

## [1.46] - 2026-10-23
### Added
- **Multi-Tag Filter Engine & Logical Operators**: Added support for up to 3 filter tags with dynamic logical operators (`AND`, `OR`, `NOT`) in the local offline database (`StationDao.kt`), allowing advanced genre filtering (e.g. `pop` AND `80s`, or excluding genres with `NOT`).
- **Codec & Bitrate Filtering**: Added dedicated Codec selection (`MP3`, `AAC`, `AAC+`, `OGG`, `FLAC`) and Bitrate selection (`32` to `320 kbps`) with flexible operators (`>=`, `=`, `<=`) using compact, instant dropdown fields.
- **Multi-Country Selection for Filter Tabs**: Implemented `MultiSearchableSelectionDialog` with checkboxes in the Filter Tab sheet, enabling multi-country selection (e.g., `DE`, `CH`, `AT`) with fast local `OR` database queries.
- **Local Country Preference in Settings**: Added a "Local Country" preference setting allowing users to manually set their preferred local region (e.g. `CH`, `US`, `ZA`, `DZ`) or stick to `System Default`. Updates both app tab labels and Android Auto root folders dynamically.
- **Seamless Stream Transfer to Cast**: Implemented automatic, seamless stream handoff from local phone speaker to Chromecast when connecting to a Cast device during active playback.

### Changed
- **Cast Protocol & Metadata Optimization**: Refactored Google Cast loading to use direct `RemoteMediaClient.load()` with `MEDIA_TYPE_GENERIC` (0), `STREAM_TYPE_LIVE`, and exact DB station titles, eliminating `Invalid Request` errors and stale WebSocket buffers.
- **Unified Cast Logging**: Standardized all Cast logging tags across `CastManager`, `CastPlayerWrapper`, `CastButton`, and `RadioPlayer` to the concise `ama_cast_<filename>` format ($\le 23$ characters).
- **Standardized UI Dialog Theming**: Uniformed all Compose dialogs (History Delete, Custom Station, Sleep Timer, Filter Delete, Proxy Settings) to the standardized AMARadio theme (`AmaradioAmber` primary actions, `SolidRedError` delete actions, `onSurfaceVariant` cancel buttons).
- **Search & Selection Dialog Prioritization**: Upgraded search and sorting in category selection dialogs (Tags, Countries, Languages, Codecs) to a 4-tier priority system (Exact $\rightarrow$ Starts With $\rightarrow$ Word Boundary $\rightarrow$ Substring) with station count tie-breaking.

### Fixed
- **Whole-Word Tag Matching**: Replaced substring `LIKE '%tag%'` matching in `StationDao.kt` with exact word boundary matching (`instr`), preventing partial matches like tag `"rap"` matching `"discography"` or `"trap"`.
- **Material 3 TabRow Crash Prevention**: Fixed a potential `IndexOutOfBoundsException: Index: 0, Size: 0` in `SecondaryScrollableTabRow` (`TabRow.kt:622`) during page transitions or tab updates by enforcing non-empty guards and safe index bounds in `TabsScreen.kt`, `HistoryScreen.kt`, and `StarredScreen.kt`.
- **Android 13+ Predictive Back Callback**: Added `android:enableOnBackInvokedCallback="true"` in `AndroidManifest.xml` to support Android 13+ Predictive Back gestures and eliminate system warnings.
- **Direct App Info Details Navigation**: Updated `openBatteryOrAppSettings` in `Utils.kt` to launch `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` with fallback to general settings and toast notification.
- **Selection List Key Uniqueness**: Fixed `IllegalArgumentException: Key ... was already used` in `LazyColumn` during language/region changes by enforcing unique indexed keys in selection lists.

## [1.45] - 2026-10-21
### Added
- **Android 17 Local Network Permission**: Added `ACCESS_LOCAL_NETWORK` permission declaration and on-demand permission dialog for Google Cast discovery on Android 17 (API 37).
- **Dynamic Battery Optimization Setting**: Added a dynamic warning entry in Settings when background playback is restricted, featuring a prominent red warning icon that disappears automatically once unrestricted access is granted.

### Changed
- **7-Day Database Sync Interval**: Configured WorkManager background database update schedule and startup sync threshold to a fixed 7-day interval.
- **Direct System Battery Settings Navigation**: Updated battery optimization setting clicks to launch Android's system battery settings via a robust three-tier fallback chain without requiring high-risk manifest permissions.

### Fixed
- **Database Broken Station Filtering**: Fixed Room entity mapping bug in `StationMapper.kt` where `LastCheckOK` was hardcoded to `1`, ensuring offline/broken stations (`LastCheckOK = 0`) are properly filtered out of all lists and search tabs.
- **Playlist Resolution Memory Safety**: Fixed a potential `OutOfMemoryError` in `PlayStationTask` when parsing large or malformed playlists by enforcing a 128 KB byte limit and catching `Throwable` errors.

## [1.44] - 2026-10-18
### Added
- **Google Cast & DLNA Discovery (Android 13–17 & One UI 9)**: Full integration with AndroidX Media3 Cast and Google Play Services Cast SDK. Added `CHANGE_WIFI_MULTICAST_STATE` and `NEARBY_WIFI_DEVICES` permissions to discover remote Chromecast, Smart TVs, and DLNA speakers in local Wi-Fi networks.
- **On-Demand Permission Overlay**: Implemented `CastButtonWithPermission` with a transparent click overlay that requests `NEARBY_WIFI_DEVICES` (or location permission on legacy Android) strictly on-demand when tapping the Cast button, keeping app startup 100% quiet and pop-up free.

### Changed
- **Wi-Fi MulticastLock**: Added active `WifiManager.MulticastLock` management in `PlayerService` during Wi-Fi playback/scanning, preventing Android 14+ / One UI 9 battery optimization from dropping mDNS/SSDP discovery signals.
- **Favicon & Station Logo Styling**: Removed rounded corners from station logos and expanded logo rendering to fill the full height of list items (`52dp` height) with a clean white background for transparent PNGs.
- **Filter UI Refinement**: Streamlined the top sticky filter header button padding by 50% for a sleek, compact layout, and hid the station count display in the country selection dialog.

### Fixed
- **CastButton Theme Integration**: Wrapped native `MediaRouteButton` with dynamic `ContextThemeWrapper` (`Theme_AppCompat_NoActionBar` vs `Theme_AppCompat_Light_NoActionBar`) so the Cast icon and picker dialog automatically match Dark and Light mode.

## [1.43] - 2026-10-18
### Added
- **Complete Localization & Legacy Locale Sync**: Comprehensive audit, correction, and translation across all 88 supported languages in `values-*/strings.xml`, ensuring 100% domain-specific terminology for Internet Radio and Android System UI (including legacy codes `values-iw`, `values-in`, `values-ji`).

### Changed
- **UI Theme & Color Standardization**: Standardized Material 3 `ColorScheme` in `Theme.kt`, forcing all progress indicators, containers, and dialogs to `AmaradioAmber` and neutral grays, eliminating M3 baseline violet/purple fallback tints.
- **Solid Red Delete Styling**: Updated Delete actions and confirmation dialogs with 100% solid, opaque red (`SolidRedError` `#FF3333` / `#D32F2F`) replacing M3 pastel pink/rosa fallback colors.
- **Security & Cryptography Modernization**: Replaced legacy MD5 hashing in `Utils.kt` with SHA-256 for local feed cache filenames (`cache_<sha256>`), eliminating security/linter warnings.

### Fixed
- **Play/Pause UI Lag & ANR Prevention**: Moved `audioManager.getStreamVolume()` from the Main (UI) thread to `Dispatchers.IO` in `PlayerViewModel`, eliminating Binder IPC thread blocks on OPlus/OPPO/OnePlus/Xiaomi devices.
- **Database Asset Cleanup**: Cleaned up pre-packaged database assets (`radio_browser_database.db`), removing duplicate entries and ensuring `LastCheckOK = 1`.

## [1.42] - 2026-10-10
### Added
- **Full Backup & Restore (ZIP)**: Added a complete backup and restore feature in Settings (`AMARadio_Backup.zip`). Preserves Favorites, Custom Stations, and local station icons (`$uuid.jpg`), restoring custom stations back to the Custom Tab with full editing capabilities intact.
- **High-Performance GZIP Snapshot Database Sync**: Implemented a ultra-fast primary database sync engine fetching compressed CDN snapshots (`stations.json.gz`).
- **Automated & Scheduled Background Updates**: Added WorkManager background scheduling for database updates (15s post-startup check when outdated and 24h periodic sync).

### Changed
- **Zero-RAM Stream Parsing & DB Throttling**: Stream-decodes 60,000+ stations directly from GZIP input streams without giant memory allocations, writing to Room DB in 5,000-item atomic transactions with a 200ms throttle delay between chunks to relieve CPU/eMMC load.
- **Settings UI Refinement**: Streamlined Database settings with a single "Update Database" button and live status/error feedback.

### Fixed
- **API Sync Failover**: Added automatic failover mid-stream to backup mirrors (`radiobrowser.ounben.com`) and incremental `lastchange` fallback (last 1,000 stations) if the snapshot CDN is unreachable.
- **Silent Notification Channels**: Fixed notification channel sound settings on Android 13+ to ensure playback state updates do not trigger system alert chimes.

## [1.41] - 2026-10-03
### Added
- **Active Station Highlighting**: The currently playing radio station is now cleanly highlighted in amber (`AmaradioAmber`) across all station lists and reorderable grids.
- **Audio Focus Resume Toggle**: Added a user setting in Player options to control whether playback automatically resumes after losing audio focus (e.g. phone calls, alarms, or other audio interruptions).
- **Automated Localization**: Synchronized missing translation keys across all 74 supported languages using automated translation scripts.
- **M3U Playlist Examples**: Included pre-configured M3U playlist sample files for China streams.

### Fixed
- **Notification Dismissal on App Close**: Swiping the app away from recent apps now immediately stops playback, releases the MediaSession, and dismisses the media control notification from the lockscreen and Quick Settings.
- **SQL Database Import Scripts**: Added clean database import scripts for AMARadio data.

## [1.40] - 2026-09-27
### Changed
- **Privacy & Storage Modernization**: Removed deprecated `WRITE_EXTERNAL_STORAGE` permission requirement from `AndroidManifest.xml` in favor of full Storage Access Framework (SAF) integration for playlist import/export.

### Fixed
- **Filter Dialog Performance & ANR Fix**: Optimized search sorting in `SearchableSelectionDialog` for `TagCache` and categories by pre-computing item relevance scores prior to sorting, eliminating CPU freezes on large datasets.

## [1.39] - 2026-09-27
### Fixed
- **Country Code Fallback & Offline Resilience**: Implemented a local database fallback to `US` when a device's detected country code is missing or invalid (e.g. `XU`), preventing empty screens and eliminating unnecessary online API calls.
- **TabRow Crash Safeguard**: Ensured the main tab screen always maintains a valid local tab state, eliminating potential `IndexOutOfBoundsException` layout crashes in Compose `ScrollableTabRow`.

## [1.38] - 2026-09-27
### Changed
- **Dependencies Updated**: Updated `androidx.navigation:navigation-compose` to `2.10.2`, `androidx.work:work-runtime-ktx` to `2.12.0`, and Gradle build tools to `9.4.1`.
- **Codebase Cleanup**: Removed deprecated legacy RadioDroid XML views and redundant resources.
- **Documentation & Metadata**: Updated `README.md` with official F-Droid badges, UML diagrams, and corrected LICENSE file links.

## [1.37] - 2026-09-16
### Added
- **F-Droid Reproducible Build Pipeline**: Hardened the entire compilation chain to enable byte-accurate APK verification for F-Droid. 
- **F-Droid VCS & Resource Determinism**: Deactivated unstable native resource crunching and compiler-inserted compilation environment trails (`vcsInfo`), guaranteeing consistent builds regardless of the machine's host operating system or folder naming structures.

### Changed
- **F-Droid Streamlined About Screen**: Simplified the version metadata presentation in the About screen. Extraneous local build compilation timestamps and volatile repository hashes were removed in favor of a clean, distraction-free display of the pure application version identifier.

## [1.36] - 2026-09-14
DB 20260916
### Added
- **F-Droid Build Compliance**: Prepped project settings for official F-Droid catalog indexing. Disabled the external Java-toolchain reflection wrapper (`foojay-resolver`) in `settings.gradle` to comply with F-Droid's strict source-built, offline-reproducible binary requirements.
- **Fastlane Store Metadata**: Configured a complete automated app store directory (`fastlane/metadata/android/en-US/`) containing standardized titles, short summaries, keywords, and a comprehensive app description.

### Fixed
- **Instant Manual Sync Bypass**: Corrected database update behavior under the newly introduced FOSS isolation guidelines. Forcing an immediate refresh via "Update Database Now" now instantly fires and runs to completion, ignoring whether global background background data syncing is actively disabled.
- **Kryptographic Build Security**: Hardened the local Gradle Wrapper infrastructure by baking the official SHA-256 distribution hash checksum into the gradle properties, completely securing remote environment downloads against Man-in-the-Middle (MitM) attacks.
- **Flavor-Aware CI/CD Workflow**: Upgraded the internal GitHub Actions automation logic to properly target, build, and archive the individual `foss` and `play` debug artifacts into cleanly separated output files.

## [1.35] - 2026-09-14
### Added
- **Build Flavors (FOSS & Play Split)**: Separated the app into `foss` (pure open-source, no proprietary dependencies) and `play` flavors.
    - Isolated Google Cast, Google Play Integrity, and Play In-App Reviews strictly within the `play` flavor.
    - Added flavor-aware settings like "Background Data Sync" (opt-in for FOSS, opt-out for Play).
    - Custom GitHub star prompts and review redirection links implemented specifically for FOSS users.
- **Dynamic Startup Action**: Upgraded the "Start Behavior" feature. Users can now robustly choose their initial view (Stations, Favorites, History, or Last View) with **"Last View"** as the clean new default.

### Fixed
- **Robust Setting Keys**: Migrated the "Start action" configuration from fragile, localized strings to technical, language-independent internal keys, preventing breakage when switching system languages.
- **Automated Upgrades**: Built-in silent migration routine to convert old localized settings values to the new robust format without losing user preferences.
- **74-Language Localization Sync**: Automated cross-synchronization of all missing translations and newly added flavor-specific text properties across all 74 supported languages using the Google Translate API.

## [1.34] - 2026-09-13
### Fixed
- **Full Player Favorite Sync**: Resolved an issue where favoriting a station from the full-screen player resulted in incomplete metadata (missing bitrate, codec, etc.) in the Starred tab. The app now automatically upgrades lightweight player objects to full data entries using local database lookup.

## [1.33] - 2026-09-13
### Fixed
- **Media3 Stability**: Resolved a critical `IllegalStateException` (thread safety) by synchronizing Player and Session on the Main Thread. This prevents background crashes during metadata updates.
- **System Media Control Sync**: Fixed the "Two-Click" issue in the Android Media Player (Lockscreen/Quick Settings). Pause and Play buttons now respond instantly on the first tap.
- **Metadata Precision**: Cleaned up the notification and lockscreen metadata. Line 2 now only shows the active song title (no fallbacks to "Radio" or station details). 
- **Notification Updates**: Metadata now synchronizes instantly upon song change without requiring manual interaction or playback toggle.

## [1.32] - 2026-09-12
### Fixed
- **App Icon Shortcuts**: Resolved issue where selecting a station via app icon shortcuts would not trigger playback.
- **Filter Tab Sorting**: Native SQL-level sorting for Name (case-insensitive), Votes, Clicks, and Last Change. Resolved inconsistencies between RAM cache and DB state.
- **Search Consistency**: Standardized search and sort behavior across the main UI and Android Auto (Media Browser).

### Added
- **Multi-Word Filter Search**: Enhanced local filter search to support multiple keywords simultaneously.

### Changed
- **Increased Station Limits**: Local filter results now display up to 500 stations (previously 300).
- **Dependency Infrastructure**: Updated to Media3 1.11.1, Room 2.8.5, Navigation-Compose 2.10.1, and Kotlin Gradle Plugin 2.4.20.

## [1.31] - 2026-09-01
### Added
- **Hebrew & Indonesian Locale Fix**: Added `values-iw` and `values-id` resource directories and updated `LocaleUtils` for legacy ISO locale support.

### Changed
- **Custom Station Dialog UI**: Right-aligned "Select Image" button in `AddEditCustomStationDialog`.
- **Dependency Update**: Updated Android Gradle Plugin version to 9.4.0 in Version Catalog.

## [1.30] - 2026-09-01
### Added
- **Native Reorderable Drag & Drop**: Integrated `sh.calvin.reorderable` (v3.1.0) for smooth list and grid reordering in Compose.
    - Material `DragHandle` icon positioned at right (list) and top-left (grid).
    - Resolved gesture conflicts with context menus.
- **Resilient M3U Import**: Overhauled `importM3U` for 100% offline support. Queries local DBs (Catalog, Custom, Favorites, History) before network calls and parses standard `#EXTINF` metadata directly.
- **Custom Station Image Downsampling**: Local images automatically scaled to max 512x512 JPEG on save.
- **Full 74-Language Localization Sync**: Synchronized and translated all missing string resources across all 74 supported language files via Google Translate API.

### Changed
- **Cross-Database Synchronization**: Custom station edits and deletions automatically sync across `custom_station`, `station_favourite`, and `station_history` tables.
- **Local Link Resolution**: `Utils.getRealStationLink` and `StationActions.share` query local DBs first instead of hitting online APIs.
- **Gradle 10 Readiness**: Centralized repositories in `settings.gradle`, updated Gradle Wrapper to 9.7.1, AGP to 9.3.2, and removed deprecated flags.

## [1.29] - 2026-08-29
### Fixed
- **MP3 Preroll & Stream Continuity**: Resolved a critical issue where some stations (e.g., Radio Intereconomía) would stop playing after a few seconds of advertisement.
    - **Icecast/Shoutcast Negotiation**: Enforced mandatory ICY metadata headers to ensure servers deliver unbounded live streams instead of finite files.
    - **Resilient MP3 Extraction**: Hardened the MP3 extractor against sync frame corruptions (MPEG "Header missing") that typically occur at the boundary between ads and live content.
    - **Infinite Stream Handling**: Configured the player to treat radio streams as strictly unbounded, ignoring misleading `Content-Length` headers from ad-insertion servers.
- **Metadata Stability**: Fixed a "flickering" issue where track information would briefly appear and then disappear.
    - Implemented intelligent filtering to prioritize live stream metadata over static station info.
    - Added guards to prevent UI updates when metadata contains only the station name or redundant internal IDs.
### Added
- **Global Session Persistence**: Introduced a centralized `CookieJar` for the entire application. This allows ad-servers to recognize active sessions across reconnects, preventing repetitive advertisement loops.
- **Enhanced Player Recovery**: Added a targeted recovery mechanism for `STATE_ENDED` events on live streams, ensuring instant resumption if a server forcibly closes a connection after a segment.

## [1.28] - 2026-08-29
### Added
- **Custom Stations Feature**: Complete implementation of a new "Custom" tab allowing users to manage their own personal radio streams.
    - **Full CRUD Support**: Add, edit, and delete custom stations with user-defined names and stream URLs.
    - **Local Icon Management**: Support for picking local images from the device gallery. Icons are automatically scaled and stored permanently in a protected internal directory for 100% reliability in Widgets and Android Auto.
    - **Native Drag & Drop Reordering**: Integrated the modern **Jetpack Compose 1.7 Drag & Drop API**. Users can now intuitively sort their custom list using a dedicated "Swap Vert" handle.
    - **Optimistic UI Architecture**: Leverages `SnapshotStateList` and local memory buffering to provide 0ms latency during reordering, with background SQL persistence to prevent UI stuttering.
    - **Smart Metadata Integration**: Custom stations are fully matched against the global catalog. If a stream URL exists in the database, the app automatically inherits official metadata, tags, and languages.
    - **Unified Grid & List Design**: Full support for both Grid and List view modes, following the app's established "Flat Design" principles.
### Changed
- **Media3 Performance Optimization**: Successfully migrated the Media3 Artwork loading system to the **Coil** image loading framework. 
    - This eliminates redundant "naked" HTTP downloads by the system and utilizes the app's existing high-performance disk and memory caches.
    - Improved memory management through automated downsampling, preventing OOM issues on lower-end devices during station transitions.

## [1.26] - 2026-08-23
### Added
- **Extended Metadata Support**: Full support for **Ogg Vorbis** and **Opus** stream metadata.
    - Dynamically extracts Artist and Title information from Vorbis Comments and processed Media3 metadata fields.
    - Seamlessly integrated into the existing metadata pipeline, ensuring high compatibility with Android Auto and system notifications.
    - Centralized parsing logic in a new `MetadataHandler` for better maintainability and robustness across different player types (Local and Cast).
- **Chained Stream Support**: Enhanced handling of Ogg "chained" streams, allowing for instant track title updates during continuous playback without requiring a stream restart.

## [1.25] - 2026-08-19
### Added
- **Google Cast (Chromecast) Support**: Full integration with the modern **Media3 Cast** framework. 
    - Stream your favorite stations directly to Chromecast-enabled TVs and speakers.
    - Features a native **MediaRouteButton** in the top toolbar for seamless device discovery and connection.
    - Automatic player hand-off between local device and remote Cast receiver.
- **Smart Metadata Cleaning**: Implemented a specialized extraction logic for technical stream metadata (specifically for **iHeartRadio** and **Kiss FM**). Technical tags like `text="..."` are now automatically cleaned to show only the pure Artist and Song Title.
- **Startup Resilience (Gate-System)**: Introduced an atomic loading gate (`isLoadedFromDb`) in the Filter Tabs logic. This prevents a race condition where empty initial states could accidentally overwrite existing user data in the database during slow system startups.

### Changed
- **Optimized Pager Initialization**: Refined the tab pager state to be more robust during the transition from loading to displaying content.

## [1.24] - 2026-08-14
### Added
- **Media Control Restoration**: Re-enabled and stabilized "Next" and "Previous" skip buttons in the Android System Notification and Lockscreen player. 
- **Intelligent Queue Fallback**: Implemented an automatic queue discovery system. Stations started via search or widgets now automatically use the History or Favorites list as a backup queue for skip operations.
- **Modernized Core Infrastructure**: Upgraded to **Gradle 9.7.0** and updated key dependencies including **Media3 (1.11.0)** and **Compose BOM (2026.08.00)** for improved performance and security.

### Fixed
- **MediaSession Command Routing**: Corrected a mapping issue where skip commands were occasionally rejected by the system due to strict Media3 live-stream policies.

## [1.23] - 2026-08-11
### Added
- **Anti-Ghost-Task Architecture**: Migrated Widget interactions to direct service starts. This permanently resolves the "black screen" ghost task issue in Android 15 Recents (especially on Oppo/Realme devices).
- **Hardenend Widget Sync**: Implemented a sequential update model (Mutex) and prioritized state-tracking to prevent sporadic "hanging" of track info or play/pause icons.
- **Optimized Android Auto Browser**: 
    - Restructured hierarchy to respect the 4-folder limit (Lokal, Filter, Favorites, History).
    - Implemented "Pagination-First" metadata building, ensuring high-quality icons load instantly even in large local lists (300+ stations).
- **Synchronized Tab State**: Switching tabs in the widget now correctly preserves and refreshes the current player status without flickering.

### Fixed
- **Widget Stop Reliability**: Resolved an issue where track data remained visible after stopping playback from the widget.
- **Localization**: Standardized "No Results" messages in widgets using localized system strings.

## [1.22] - 2026-08-05
### Fixed
- **Trackhistory Stability**: Resolved a potential `NullPointerException` and crash in the history list by implementing safe paging-item peeking and unique fallback keys.
- **Crash Prevention (Widget Background Start)**: Resolved a `BackgroundServiceStartNotAllowedException` that occurred when starting playback from the home screen widget after the app had been in the background for a long time. The app now uses modern foreground service initialization for all widget actions.
- **Layout Stability (120Hz/Android 16)**: Fixed a critical `IllegalArgumentException` in the subcomposition layer. Optimized lazy lists and pagers with unique keys and explicit content types to ensure smooth performance on high-refresh-rate devices.
- **API Traffic Throttling**: Implemented a 5-second "cooldown" for station click reporting. This prevents duplicate network calls and protects community API resources while maintaining accurate station rankings.

## [1.21] - 2026-08-04
### Fixed
- **ANR Prevention (Network I/O)**: Resolved a critical Main-thread block in `PlayStationTask` by offloading network response processing and stream reading to the `Dispatchers.IO` background thread.
- **Widget Performance Optimization**: Hardened the `WidgetUpdateHelper` with a smart state-filtering mechanism. This prevents redundant "Update Storms" and potential system drosseling while maintaining 100% data consistency.

## [1.20] - 2026-07-31
### Fixed
- **Crash Prevention (ActivityNotFoundException)**: Implemented robust safety nets for all external intents. The app no longer crashes if a system component (like a file manager or web browser) is missing or disabled; instead, it provides clear user feedback.
- **MediaSession Stability**: Resolved a critical `IllegalStateException` ("Session ID must be unique") by implementing dynamic, timestamp-based session IDs. This prevents race conditions during rapid service restarts on specific hardware (e.g., Xiaomi/Redmi).

## [1.19] - 2026-07-31
### Added
- **Jetpack Glance Home Screen Widgets**: Introduced two modern, high-performance widgets for the Android Home Screen.
    - **AMARadio Compact (4x1)**: Sleek player controls with real-time station info.
    - **AMARadio Player (4x3)**: Full-featured widget with player controls and a scrollable list of Favorites/History.
- **Push-Model Sync Architecture**: Implemented a reactive state-push mechanism that updates widget lists in less than 200ms when favorites are added or playback changes.
- **Live Track Metadata**: Widgets now display real-time song information (Artist - Title) during playback, with an automatic fallback to genre tags when idle.
- **Themed Professional Previews**: Replaced generic app icons in the widget picker with realistic, adaptive XML-based previews that respect System Light/Dark modes.
- **Anti-Trampoline Interaction**: Migrated all widget clicks to an explicit broadcast system, eliminating UI lags and "Invisible Activity" hangs found in standard Glance implementations.

### Changed
- **SQL-First Initialization**: Completely removed the legacy `fallback_stations.json` system. The app now performs an intelligent local SQL query on the first start to provide the most popular stations for the user's specific region.
- **Optimized UI Responsiveness**: Reduced internal synchronization delays to 150ms for a near-instant feedback loop between the app and the system launcher.

## [1.18] - 2026-07-30
### Added
- **Dual-Database Architecture**: Implemented a strict separation between the global station catalog (`radio_browser_database.db`) and personal user data (`user_data.db`). This ensures user settings are never lost during global database updates.
- **SQL Migration**: Migrated Favorites, Station History, and Filter Tabs from legacy JSON storage to high-performance SQL tables.
- **Improved Android Auto Sync**: Lists in the vehicle now use direct SQL queries and Room flows, ensuring 100% consistency with the smartphone app.
- **Real-time Update Signals**: Implemented reactive triggers to immediately refresh Android Auto displays when history or favorites change on the smartphone.
- **Optimized Car History**: Added a smart 10-station limit for the history folder in Android Auto to enhance driver safety and focus.

### Fixed
- **Filter Tab Stability**: Resolved a critical issue where editing filters caused UI flickering and temporary loss of search results by implementing atomic SQL transactions and smart state merging.
- **History Sync Lag**: Eliminated the delay between starting a station on the phone and seeing it in the car's history list.

## [1.17] - 2026-07-30
### Added
- **Android Auto Stability (Media-Anchor)**: Implemented a robust "Media-Anchor" system to prevent session disconnects during station transitions. The app now strictly reports a loading state instead of falling into IDLE (0), ensuring the player window remains active in the car.
- **HLS/TS Stream Support**: Re-enabled and optimized Transport Stream (.ts) support for HLS-based radio stations (e.g., Radio Italia).
- **Nested Browser Hierarchy**: Reorganized the Android Auto browser for better clarity. Filters and custom tabs are now grouped in a dedicated "Discover" folder, while Favorites and History remain instantly accessible.
- **Compact List UI**: Refined the look of folders in the vehicle display to match the sleek station list style (List-mode instead of Grid-mode).

### Changed
- **Optimized Car Metadata**: Reordered track information for better readability behind the wheel. The **Station Name** is now the primary focus (Line 1), while the current song title follows in the second line.
- **Direct History Retrieval**: Simplified the synchronization between the smartphone and the vehicle. Android Auto now queries the station history directly from the local SQL storage whenever a folder is opened, ensuring 100% consistency.
- **Media Type Normalization**: Standardized the entire metadata pipeline to use the `MUSIC` (1) media type, resolving compatibility issues on Android 15, 16, and 17 where the specialized `RADIO_STATION` (21) type was occasionally rejected.

### Fixed
- **"Gray Player" Elimination**: Resolved the issue where the car display would momentarily go empty during station switches by implementing a persistent metadata "vaccination" logic.
- **Hardware Decoder Resilience**: Increased the grace period during codec handovers (MP3 <-> AAC) to 250ms, preventing `C2_CORRUPTED` errors on modern hardware chipsets.

## [1.16] - 2026-07-29
### Added
- **Modern Build Infrastructure**: Fully migrated to **Android Gradle Plugin 9.0** and **Target SDK 37 (Android 17)** standards.
- **Kotlin Integration**: Transitioned to built-in Kotlin support, removing legacy plugins for better build performance.
- **Edge-to-Edge System Design**: Refined the UI to strictly follow modern Android standards with transparent system bars and automatic `WindowInsets` handling.

## [1.15] - 2026-07-25
### Added
- **SQL Metadata Architecture**: Migrated Genre-Tags and Languages to a high-performance local SQL cache (`TagCache` and `LanguageCache`). This allows for instant, offline filter suggestions and supports massive datasets (e.g., 11,000+ tags) without performance degradation.
- **Community Support (Click Counting)**: Integrated an asynchronous "Fire & Forget" reporting mechanism for the official radio-browser.info API. Playing a station now supports its global ranking via the official click count system.
- **Expanded Results**: Increased the maximum number of stations displayed in searches and country lists from 100 to **300**, providing a broader selection for users.

### Fixed
- **Database Schema Integrity**: Resolved a `IllegalStateException` related to SQL index ordering (`DESC` vs `ASC`) in the pre-packaged database.

## [1.14] - 2026-07-24
### Added
- **Icon Baking Engine**: Implemented a proactive background processing system for station logos. The app now automatically "bakes" (downloads and resizes) icons to a local cache, ensuring 100% icon coverage and instant delivery to System Notifications and Bluetooth units.
- **Enhanced Search Weighted Scoring**: Significant overhaul of the search algorithm in Filters. "Starts-with" matches and word boundaries are now heavily prioritized (e.g., "Sweden" or "Switzerland" appear first when searching "sch"), drastically improving relevance for countries and tags.
- **Adaptive UI Scrolling**: Searchable dialogs (Country, Language, Tag) now automatically scroll back to the top when the search query changes, ensuring the most relevant results are always visible.

### Changed
- **Modern Build Infrastructure**: Fully migrated to **Android Gradle Plugin 9.0** standards.
- **Kotlin Integration**: Transitioned to built-in Kotlin support, removing legacy plugins for better build performance and future compatibility.
- **Edge-to-Edge System Design**: Refined the UI to strictly follow modern Android 15 standards with transparent system bars and automatic `WindowInsets` handling.
- **Internal Cleanup**: Removed deprecated icon usage and replaced them with official `AutoMirrored` Material versions.

### Fixed
- **Audio Engine Stabilization**: Hardened the ExoPlayer wrapper with an explicit hardware-stop and thread-grace-period mechanism. This resolves "pipelineFull" and MediaCodec overflow errors during rapid station switching.
- **Android 14+ Compatibility**: Fixed a potential crash (`ForegroundServiceStartNotAllowedException`) by implementing a safer foreground state transition for the Player Service.
- **UI Stability**: Resolved a fatal `IndexOutOfBoundsException` when deleting custom filter tabs by implementing safe index coercion in the TabRow components.
- **Database Resilience**: Updated Room configuration to use the modern parameterized `fallbackToDestructiveMigration` API.


## [1.13] - 2026-07-19
### Added
- **Room Database Optimization**: `StationUuid` is now the primary key for reliable updates (`REPLACE` strategy). Redundant `StationID` removed.
- **Enhanced Synchronization Logic**: Switched to the API endpoint `json/stations/lastchange`.
- **Intelligent Update Triggers**: Automatic database sync 5 minutes after app start if the last sync is older than 24 hours.
- **Statistics Expansion**: New "Local Database" tab showing the count of functional stations, last sync timestamp, and a list of the 5 most recent changes (interactive).
- **Strict Data Filtering**: All local lists (search, filter, countries) now only display stations with a positive availability status (`LastCheckOK = 1`).

### Changed
- **UI Cleanup**: Removed Proxy settings and "Show broken stations" option from the user interface.
- **Layout Corrections**: Fixed vertical centering of elements in the settings menu.
- **Sync Parameters**: Background synchronization increased to 1000 stations per run.

## [1.12] - 2026-07-15
### Changed
- **Automotive OS Compatibility**: Removed explicit Android Automotive OS (Standalone) compatibility descriptors from the manifest and resource files. This ensures the app is primarily targeted as a high-performance Android Auto (Smartphone-connected) media application, avoiding redundant Standalone-Automotive review processes while maintaining full vehicle head-unit support via Android Auto.

## [1.11] - 2026-07-15
### Added
- **Dynamic Station Placeholders**:
    - Implemented a sophisticated fallback system for stations missing official logos.
    - **Intelligent Text Extraction**: Automatically detects and displays relevant identifiers (e.g., "2" from "WDR 2", "RA" from "Rock Antenne").
    - **Deterministic Coloring**: Each station is assigned one of seven high-contrast Material Design colors based on its unique UUID, ensuring a consistent and professional look.
    - **Universal Integration**: These dynamic placeholders are now visible in the Smartphone UI, System Notifications, and Android Auto head units.
- **Proactive Playback Warnings**:
    - **Connection Guard**: Added an instant alert if a user tries to start playback without an active internet connection.
    - **Volume Monitor**: Warns the user if playback is started while the media volume is set to zero, preventing "silent play" confusion.

### Changed
- **Enhanced Visual Consistency**: Replaced generic radio icons with the new dynamic placeholders throughout the app's history and station lists.
- **UI Performance**: Optimized the bitmap generation logic for placeholders to ensure perfectly smooth scrolling in large lists.

## [1.10] - 2026-07-15
### Added
- **Local-First Database Architecture**:
    - Integrated a high-performance **Room Database** for all station management.
    - **Instant Search**: All searches (Manual, Filter, Local) now query the local database first, providing near-instant results even offline.
    - **Pre-populated Database**: The app now ships with a 70MB high-quality snapshot of the radio-browser database, ensuring thousands of stations are available immediately after installation.
    - **Automated Background Sync**: A new `SyncWorker` periodically updates the local database with the latest 1000 changes from the global API using an intelligent server cascade.
- **Enhanced Android Auto Experience**:
    - Simplified and stabilized folder structure mirroring the smartphone app.
    - **Station Tabs**: "Local" and custom filter tabs are now directly accessible as folders.
    - **Icon Integration**: Added high-contrast Material icons for Stations, Favorites, and History in the car display.
    - **Offline Browsing**: Android Auto menus now load instantly from the local Room database, eliminating loading delays while driving.
- **Resilient Background Sync**:
    - Implemented an intelligent server cascade (Official -> Rotation -> Mirror) for background updates.
    - Optimized sync triggers: Runs daily on any connection (WLAN/Mobile) with a 30-minute startup delay to ensure app stability.

### Changed
- **Performance Optimization**: Completely removed the need for real-time JSON parsing of large station lists during navigation.
- **Play Stability**: Hardened the playback logic in Android Auto by decoupling browser navigation from the internal PlayStationTask.

## [0.99.9] - 2026-07-04
### Added
- **Android Auto Integration**:
    - Full support for Android Auto and Automotive OS.
    - Specialized Media Browser: Favorited stations and history are now directly accessible from the vehicle's head unit.
    - Filter Tabs as Folders: Your personal genre and country filters from the app now appear as browsable folders in the car.
    - Optimized "Now Playing" UI: Large, readable titles and controls designed for safe operation while driving.
    - Intelligent Metadata Splitting: Automatically detects and splits ICY metadata into separate Title and Artist fields for a professional look in the car display.
- **GitHub CI Workflow**:
    - Added an optimized automation pipeline for GitHub Actions.
    - Features rapid builds using Java 21 and Gradle caching, and automated APK artifact generation.

### Fixed
- **Automotive Player Stability**: Resolved issues where playback controls (Play/Pause) and track information were occasionally missing in certain vehicle systems by implementing proactive player preparation and extended Media3 command sets.
- **Metadata Synchronization**: Improved the reliability of artwork and title updates across the MediaSession and system notifications.

## [0.99.8] - 2026-07-04
### Fixed
- **App Bundle Language Support**: Configured the build system to include all language resources in the App Bundle (AAB). This fixes the issue where in-app language switching wouldn't work when installed via the Google Play Store due to language-based APK splitting.
- **Language Selection Stability**: Fixed a sync issue between the settings menu and the internal locale manager by using a consistent SharedPreferences context.
- **Activity Compatibility**: Modernized `ActivityMain` by migrating to `AppCompatActivity` for better support of per-app language preferences.

## [0.99.7] - 2026-07-04
### Added
- **In-App Review Integration**:
    - Integrated Google Play In-App Review API for seamless user feedback.
    - Added a non-intrusive "Rate AMARadio" option at the top of the settings menu.
    - Implemented intelligent review logic: Automated prompts appear only after 100 significant actions (playing stations or adding favorites) with a 7-day cooldown.
    - Comprehensive localization for review prompts in over 30 languages.
    - Integrated a robust fallback mechanism that redirects to the Play Store if the API is unavailable.

## [0.99.6] - 2026-06-30
### Added
- **Global Accessibility (TalkBack)**:
    - Optimized the entire UI for blind and visually impaired users.
    - Implemented semantic grouping for radio stations, providing clear, narrated summaries instead of fragmented clicks.
    - Added "speaking" status icons for favorites and search states.
    - Localized accessibility descriptions across all 74 supported languages.
- **New Languages (African Region)**:
    - Added full support for **Afrikaans (af)**, **Amharic (am)**, **Swahili (sw)**, and **isiZulu (zu)**.

### Changed
- **Stability**: Finalized language management and improved locale switching reliability on older Android devices.
- **Resource Optimization**: Minor cleanup of string resources and localized assets.
- **Automated Build Naming**: Configured Gradle to automatically name App Bundles and APKs using the "AMARadio_Version" format for better release management.

## [0.99.5] - 2026-06-30
### Added
- **Language Selection**:
    - Introduced a new "Language" setting in the appearance menu.
    - Users can now manually override the system language and choose from over 25 supported languages.
    - Added a persistent locale management system that ensures the selected language is applied across app restarts.
- **Enhanced Localization**:
    - Updated native language names in the selection list for better accessibility.
    - Integrated proper `AppCompatDelegate` per-app language support.

## [0.99.4] - 2026-06-30
### Added
- **Language Support**:
    - Added full support for **Japanese (ja)** and **Hindi (hi)** with complete translations of all app features.
    - Completed and updated the **Arabic (ar)** translation.
- **Visual Branding**:
    - Updated the Splash Screen with the brand's Amber color for the "AMARadio" title.
    - Added the version number to the Splash Screen for easier identification.
    - Modernized the logo presentation with rounded corners in both the Splash Screen and the main Toolbar.
- **Improved Navigation**:
    - Added a dedicated Back button to the Statistics and About screens within the settings.
    - Optimized the bottom navigation behavior: clicking "Settings" while in a sub-screen now returns you directly to the main settings menu.
- **Play Integrity Migration**: Replaced the deprecated SafetyNet Attestation API with the modern **Play Integrity API**. This ensures long-term support for device and app integrity checks.
- **System Privacy Compliance**: Added formal `attributionTag` declaration in the manifest and implemented `AttributionContext` for all media operations. This resolves system-level "attributionTag not declared" errors on modern Android versions (API 31+).

### Fixed
- **Player Stability**: Resolved a race condition where the player would occasionally stop immediately after starting a new station. The "Idle" state from a stopping station no longer interferes with the "PrePlaying" state of a new one.
- **Audio Focus Management**: Hardened the audio focus logic to ensure AMARadio reliably stops when other media apps (like YouTube or TikTok) start playing. 
- **Automatic Media Handling**: Enabled modern Media3 automatic focus management, providing a more consistent behavior when competing with system sounds or other media players.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

## [0.99.3] - 2026-06-29
### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Stream Compatibility**: Implemented a robust playlist resolver that automatically handles `.m3u` and `.pls` files. This fixes playback for many stations (e.g., SRF Musikwelle) that were previously failing with container errors.
- **Clean Audio Engine**: Rewrote the ICY metadata filter to be byte-accurate. By stripping metadata before it reaches the player and hiding the `icy-metaint` header from ExoPlayer, we've eliminated the "start-stop" stuttering and "UnrecognizedInputFormatException" errors.
- **Server Connectivity**: 
    - Standardized the User-Agent to "AMARadio" to ensure compatibility with restrictive radio servers.
    - Added a `HEAD`-to-GET interceptor to support servers that fail on header-only probes.
    - Integrated dynamic timeouts (Connect/Read) directly into the stream initialization from app settings.

### Changed
- **Metadata Resilience**: Switched to a regex-based ICY parser, making title and artist detection more reliable across various international encoding standards.

## [0.99.2] - 2026-06-25
### Added
- **Instant UI Experience**: Migrated to an Activity-scoped ViewModel architecture and a persistent `hide/show` fragment navigation. This eliminates flickering and makes switching between Stations, Favorites, and History instantaneous.
- **Background Pre-Rendering**: Implemented a staged background initialization that "warms up" all app sections (including the full player drawer) shortly after startup, ensuring they are ready before the first click.
- **Offline Filter Metadata**: Integrated a comprehensive local database of 11,000 genre tags, countries, and languages. The Advanced Filter now provides instant, ranked suggestions (by station count) even without an internet connection.

### Changed
- **Smart Caching**: Refactored the API cache to use MD5-hashed, server-independent storage. Repeat visits to countries or search results are now loaded instantly from disk regardless of server rotation.
- **Performance Optimization**: 
    - Optimized Jetpack Compose list rendering using stable UUID keys and background data processing, completely eliminating "skipped frames" during scrolling.
    - Decoupled playback start from background storage tasks (History/Favorites) for a faster "Play" response.
- **Data Resilience**: Implemented a "lightweight copy" mechanism for inter-process communication to prevent `TransactionTooLargeException` crashes when handling stations with extensive metadata or Chinese characters.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Favorites Management**: Fully restored and modernized the Favorites Import/Export (M3U) functionality with support for large lists and UTF-8 encoding.
- **Stability**: 
    - Resolved critical 60-second UI freezes (ANR) caused by redundant layout transitions in the navigation bar.
    - Fixed a fatal build error (Lint) related to RecyclerView size constraints in the full-screen player.
    - Unified the "Grid/List" view toggle behavior to be consistent and reactive across the entire app.
- **Clean Code**: Removed obsolete classes (e.g., `StationsFilter`) and dozens of unused legacy functions, reducing technical debt.

## [0.99.1] - 2026-06-23
### Added
- **Modern Build Configuration**: Upgraded `compileSdkVersion` and `targetSdkVersion` to **37** (Android 15) and transitioned to **Java 21** and **JVM 21** for better performance and modern API support.
- **Enhanced Release Security**: Enabled `minifyEnabled` and `shrinkResources` in the release build to protect the code and reduce APK size.
- **TV Compatibility**: Improved app visibility on Ethernet-only Android TV devices by explicitly declaring Wi-Fi as a non-mandatory feature.

### Changed
- **Code Modernization**:
    - Replaced the deprecated `kotlinOptions` with the modern `kotlin.compilerOptions` DSL in `build.gradle`.
    - Fully migrated from the deprecated `adapterPosition` to `bindingAdapterPosition` for more reliable RecyclerView item interactions.
    - Standardized internal function naming from PascalCase to standard Kotlin **camelCase** (e.g., `RefreshListGui` -> `refreshListGui`).
- **Optimization**:
    - Replaced inefficient `notifyDataSetChanged()` calls with `DiffUtil` in `ItemAdapterStation` and `ItemAdapterCategory`, resulting in smoother animations and better list performance.
    - Optimized connectivity checks by removing legacy `BroadcastReceiver` logic in favor of the modern `NetworkCallback` API.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Stability & Cleanliness**:
    - Resolved over 50 lint warnings, including redundant safe calls, unnecessary non-null assertions, and qualified names.
    - Improved resource management by ensuring all I/O operations in `StreamProxy` are correctly wrapped in `withContext(Dispatchers.IO)` and resources are properly closed.
    - Fixed a long-standing issue where the "Pause on headset disconnect" feature would fail on certain Android versions due to missing receiver registration.
    - Removed dozens of unused functions, imports, and variables across the entire project.
- **Media Session**: Hardened `PlayerService` with proper Media3 permissions and removed the deprecated `MediaButtonReceiver` in favor of internal Media3 handling.
- **UI Refinement**: Replaced manual "..." strings with the proper ellipsis character (&#8230;) in all translations.

## [0.99] - 2026-06-22
### Added
- **Resilient Network Cascade**: Implemented a fail-over mechanism for API requests. If the primary `radio-browser.info` servers are unreachable (503, timeout), the app automatically switches to the `radiobrowser.ounben.com` mirror.
- **Asynchronous Search**: Migrated the station filtering and search engine to Kotlin Coroutines. Searches now run on `Dispatchers.IO`, keeping the UI perfectly fluid during heavy network activity.
- **Audio Thread Prioritization**: Introduced a dedicated high-priority "AudioThread" (`THREAD_PRIORITY_URGENT_AUDIO`). Both ExoPlayer and the internal player logic now run on this thread to eliminate stuttering caused by background system processes.

### Changed
- **Sturdier Buffer Management**: Significantly increased player buffers (50s min, 100s max) and enabled `setPrioritizeTimeOverSizeThresholds`. This provides much better stability on devices with aggressive CPU throttling (Xiaomi/Oplus).
- **Persistent Media Resources**: The player now keeps hardware resources (MediaCodec, AudioTrack) active during temporary buffering or idle states, preventing the "clicks" and silence gaps caused by hardware re-initialization.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Stability Fixes**:
  - Resolved a `NullPointerException` in `ViewPager.onSaveInstanceState` related to IME (keyboard) layout changes.
  - Fixed a critical `IllegalStateException` where the player was accessed from the wrong thread during notification updates.
- **MediaRouter Debouncing**: Implemented filtering for redundant system "pings" to the MediaRouter, preventing unnecessary audio stack resets.
- **Navigation Resilience**: Switched critical fragment transactions to `commitAllowingStateLoss()` to prevent crashes during rapid navigation or state-saving cycles.
- **System Service Hardening**: Implemented safe casting (`as?`) and null-safety for all system services (`UiModeManager`, `PowerManager`, `AudioManager`, `TelephonyManager`, `ConnectivityManager`). This prevents `ClassCastException` on devices with customized Android frameworks.
- **Application Context Robustness**: Fixed a critical crash in `AMARadioApp.onCreate` by ensuring thread-safe dispatcher initialization and adding defensive checks for application context casting.
- **Memory Leak Prevention**: Refactored `PlayerServiceUtil` to use `applicationContext` instead of potentially leaking `Activity` contexts. Implemented defensive null-checks and safe unbinding logic to ensure long-term process stability.
- **Reflection Cleanup**: Completely removed all direct usage of Java Reflection (`Method.invoke`, `Field.get`) to improve stability on devices with aggressive manufacturer-specific optimizations (Oplus/Realme) and to ensure compatibility with modern Android runtime restrictions.
- **UI & Adapter Stability**: Hardened `ItemAdapterStatistics` and `FragmentTabs` against null layout inflators and missing hardware features (e.g., tablets without SIM slots).

### Removed
- **Alarm Clock Feature**: Completely removed the integrated alarm clock functionality. This decision was made to ensure 100% stability across all Android devices, as modern background execution limits and manufacturer-specific "app freezers" (e.g., Oplus/Xiaomi) often compromised the reliability of background alarms. AMARadio now focuses exclusively on high-performance radio streaming.

## [0.98] - 2026-06-15
### Changed
- **Target SDK 36 (Android 16)**: Finalized the migration to Android 16 to meet the latest Play Store requirements.
- **Privacy Audit**: Completed a full audit of app permissions and dependencies. Verified that the app is 100% Java-free and utilizes only essential permissions.
- **Notification Refinement**: Set the notification category to `CATEGORY_TRANSPORT` for improved system-level media handling.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Foreground Service Compliance**: Optimized the service start logic to strictly comply with Android 15+ background start restrictions, preventing potential crashes when starting playback.
- **Alarm Logic**: Cleaned up legacy `AlarmManager` checks to ensure seamless operation on API 33-36 without unnecessary user prompts.

## [0.97] - 2026-06-15
### Added
- **AndroidX Media3 Migration**: Completed the transition of the entire media playback and session architecture to the modern Media3 framework.
- **Library Browser**: Re-implemented the Media Library Service to support improved media browsing and Android Auto integration.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Type Safety**: Resolved several generic and type-related compilation errors in the service layer.
- **Stability**: Fixed a critical crash during session initialization by ensuring the player is created on the main thread.

## [0.96] - 2026-06-13
### Added
- **New Branding "El Gato"**: Completely updated the app logo to the new "El Gato" design across the Splash screen, Toolbar, and Shortcuts.
- **Improved UI Scaling in Settings**: All icons in the settings menu now strictly follow a 24dp base size and scale dynamically with the global "UI Scaling" preference.
- **Visual Feedback**: Active stations in Grid View are now highlighted with a sleek **4dp orange border** for better visibility.
- **Toolbar Styling**: Refined the main toolbar title to 18dp Bold with optimized spacing (8dp margin) to prevent cutoff at high UI scales.

### Changed
- **Feature Cleanup**: Completely **removed the "Recording" feature** (including AIDL and UI assets) to streamline the app and improve stability.
- **Modernized Full Screen Player**: Simplified the layout by removing unnecessary bitrate/network info, focusing on centered controls and station details.
- **System UI**: Implemented `enableEdgeToEdge` with a forced white status bar style for consistent high contrast across all themes.
- **Unified Station Icons**: Standardized the radio placeholder icon to a consistent light gray and unified the loading logic to prevent flickering or incorrect images when scrolling.
- **Service Management**: Optimized the background service to promote itself to the foreground only when active, improving battery life and system compliance.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Stability**: 
    - Resolved a critical crash (`TransactionTooLargeException`) when minimizing the app with large station lists.
    - Fixed a **StackOverflow crash** in the Alarm tab caused by decoupled listener logic.
    - Fixed the "Black Screen" issue when expanding the full-screen player from the mini-player.
    - Corrected foreground service handling to prevent background crashes on Android 12, 13, and 14.
- **Localization**: 
    - Implemented **localized country names** (e.g., "Deutschland" instead of "Germany") across the entire app.
    - Fixed a critical crash in the Portuguese (Brazil) translation caused by a formatting error.
    - Fixed a typo in the Splash Screen and "About" text where "100%" was incorrectly displayed as "100%%" across multiple languages.
- **Audio Focus**: Fixed a conflict where the internal player and the service would fight over audio control, causing sudden stops.
- **Interactivity**: Made the mini-player station icon clickable to expand the full-screen player.
- **Search Weighted Scoring**: Improved local search results using a new weighted scoring system (Exact matches > Prefixes > Word starts).

## [0.95] - 2026-06-12
### Added
- **Integrated Station Search in Filter**: You can now search for station names directly within the Advanced Filter tab, combining it with Country, Language, and Tag filters.
- **Improved Tag Support**: Expanded the local tag database to **10,000 entries**, ensuring specialized genres like "Phonk" are easily found.
- **Smart Suggestions**: Added "contains" search logic to all filter dropdowns (Country, Language, Tag). Results are now ranked by relevance, prioritizing exact matches and word starts.
- **UI Drag Handles**: Added visual drag handles to the mini-player and track detail dialogs to indicate they can be swiped.
- **Enhanced Track Details**: The track history info dialog now displays Title, Artist, and Duration in a modern, structured layout.

### Changed
- **Modernized Notifications**: Replaced old-style gray Toasts with sleek, theme-colored Material Snackbars.
- **Optimized Full Screen Player**: Removed unused album art to provide immediate focus on station details and tags.
- **Toolbar Refinement**: 
    - Fixed the title to a static "AMARadio" across all tabs and languages for better branding.
    - Improved title visibility in Dark Mode (now uses brand orange).
    - Maximized search field space by automatically hiding all other icons during search.
    - Compacted icon spacing for a cleaner look on all screen sizes.
- **System Integration**: Fixed layout issues where the app was partially covered by system bars (YouTube-style). The toolbar now remains fixed at the top for a smoother scrolling experience.
- **Navigation Icon**: Updated the stations list icon in the bottom menu to a radio symbol for better clarity.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Search Reliability**: Resolved an issue where specific stations (like "Tlemcen") were buried by mid-word matches. Search results are now intelligently ranked.
- **Stability**: Removed the crash-prone Lyrics feature and fixed image loading errors.
- **Build Quality**: Resolved over 150 Android Lint errors and modernized project configurations.

### Security
- **Increased Minimum SDK**: Now targeting Android 8.0 (API 26) as the minimum version to support modern security and performance features.
- **Privacy**: Removed Last.fm integration and related API key settings.

## [0.94] - 2026-06-12
### Added
- **Storage Access Framework (SAF)**: Replaced custom file dialogs with the native Android Storage Access Framework for better security and system integration.

### Changed
- **Image Loading**: Switched from Picasso to Coil for more efficient and modern image loading.
- **String Matching**: Replaced `fuzzywuzzy` with Apache Commons Text for improved search and similarity calculations.
- **Dependency Cleanup**: Removed deprecated `legacy-support-v4` library.
- **Build System**: Updated Gradle to the latest version.

## [0.93] - 2026-06-11
### Added
- **New Grid View**: 
    - Introduced a modern grid-based layout for station lists (Stations, Favorites, and History).
    - Added a Grid/List toggle in the top toolbar using official Material Design icons.
    - Integrated a clickable favorite star directly onto station images in the grid view.
- **Dynamic Grid Scaling**: Grid layout automatically adjusts column counts and item sizes based on the "UI Scaling" preference.

### Changed
- **Toolbar Refinement**: Optimized the top toolbar to feature the cat logo and dynamic title on the left, with the loading progress bar and menu actions on the right.
- **Unified View Management**: Replaced legacy "icons only" favorites style with a global view mode that persists across the entire app.

## [0.92] - 2026-06-11
### Added
- **New Branding "Radio Cat"**:
    - Completely redesigned the app icon featuring a cat image combined with a modern radio symbol.
    - Integrated the cat image as a permanent logo in the top-left of the toolbar.
- **Emoji Flags**: Replaced all 250+ country flag PNG graphics with native Unicode emojis. This reduces APK size and ensures sharp rendering at any zoom level.
- **Material Design Placeholders**: Stations without a logo now feature a sleek Material radio vector icon instead of the old photo symbol.

### Changed
- **Vector Migration**: Deleted all legacy PNG icons (Play, Pause, Stop, Skip, View mode, Filter) and replaced them with official Google Material vector drawables.
- **UI Optimization**: Flag emoji size now automatically adapts to station text size (130% scaling for visual balance).
- **Clean Toolbar**: Repositioned the loading progress bar to accommodate the new cat logo and fixed the double title issue in Settings.

## [0.91] - 2026-06-09
### Changed
- **Migration to KSP**: Migrated the entire project from `kapt` to `Kotlin Symbol Processing (KSP)`. This results in faster build times and better Kotlin compatibility for the Room database.
- **Native UI Components**: Replaced third-party libraries `MaterialPopupMenu` and `SearchPreference` with native AndroidX components for better performance and system integration.
- **Settings Overhaul**: 
    - Flattened the settings structure to a single, easily scrollable page.
    - Added Material icons to every individual setting for better visual guidance.
    - Implemented automatic icon tinting that adapts to the current theme (Light/Dark).
    - Unified the "Compact mode" setting into the "UI Scaling" selection.
- **User Experience**: 
    - Station icons now consistently trigger playback when clicked.
    - Favoriting stations is now exclusively handled by the dedicated star icon to prevent accidental triggers.
    - Standardized all settings icons to a uniform size (24dp).

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Settings Stability**: Fixed issues where selection menus (Theme, UI Scaling) would not appear on certain devices.
- **UI Scaling**: Improved the reliability of the "recreate" logic when changing UI scale or themes, preventing potential app freezes.
- **Dark Mode Visibility**: Fixed invisible icons in settings when using Dark Mode.

## [0.9] - 2026-06-09
### Changed
- **Official Material Icons**: Completely replaced the third-party `Android-Iconics` library with official Google Material Icons (Vector Drawables). This results in faster app startup and a smaller APK size.
- **UI Standardization**: Replaced all custom icon components with native Android `ImageButton` and `ImageView` components for better system compatibility and performance.
- **Enhanced Animations**: Modernized the "swipe-to-delete" visual feedback using native Material drawables.

## [0.89] - 2026-06-09
### Changed
- **Migration to AndroidX Media3**: Upgraded the streaming engine to the latest `androidx.media3:media3-exoplayer` (v1.5.1). This provides better performance, improved stream stability, and full compatibility with the latest Android standards.
- **Dependency Refresh**: Updated core libraries (AppCompat, Material, Lifecycle, OkHttp) to their latest stable versions.
- **Android SDK Update**: Now targeting Android 15 (API 37) to ensure maximum security and support for new devices.
- **Code Modernization**: Replaced deprecated navigation and back-button logic with modern Android Architecture components (`OnBackPressedDispatcher`).

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Build System**: Resolved several compilation errors and warnings related to library updates and Kotlin 1.9 compatibility.
- **Stability**: Fixed potential crashes when handling intents and improved null-safety in the ExoPlayer wrapper.

## [0.88] - 2026-06-08
### Added
- **Advanced Filtering**: New dedicated "Filter" tab with search by Country (with flags/names), Language, and Tags.
- **Search Persistence**: Filter settings are now saved and restored upon app restart.
- **Global Filter Access**: Added a new filter icon in the top toolbar for quick access from any screen.
- **Enhanced UI Components**: 
    - Redesigned filter fields with "Clear" buttons and icons.
    - Updated settings icon to a standard "gear" symbol across the app.
    - Improved cursor visibility using the app's accent color in input fields.
- **User Experience**: Station images now act as play buttons, while the star icon exclusively handles favorites to prevent accidental removals.
- **Placeholders**: Added placeholder icons for stations without logos to ensure a stable and consistent layout.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- **Settings**: Fixed the "About AMARadio" link in settings which was previously non-responsive.
- **Layout Integrity**: Resolved overlapping issues in the filter screen when using high UI scaling.
- **CI/CD**: Fixed resource naming inconsistencies to ensure successful builds in GitHub Actions environments.

## [0.87] - 2026-06-08
### Added
- Dynamic UI Scaling: New setting to adjust font and button sizes for better accessibility.
- Black Splash Screen: Modernized startup with a black design and "Ad-Free & Private" promise.
- Accessibility: Scalable play buttons and navigation icons.
- Personal touch: Integrated the story of AMARadio's origin (developed for the developer's mother) to ensure a trustworthy, ad-free promise.

### Changed
- Complete Codebase Migration: 100% of the project migrated from Java to Kotlin.
- Improved Favorites: Redesigned star icon with a larger touch area and distinct visual states.
- Documentation: Major update to GitHub README with store badges and clearer info.
- Standards: Uniform project structure and file naming for better GitHub Workflow compatibility.

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Connectivity: Resolved a loop issue with metered connection warnings on mobile data.
- UI Layout: Fixed small player being partially covered by the system navigation bar.
- Build/Test: Resolved several resource naming conflicts and JUnit 5 test configuration issues.

## [0.86] - 2023-09-28
### Added
- Auto stop support for auto start-play

### Changed
- Enabled android tv again
- Distribute package as AAB on play store from now on
- Sorting of entries from loaded files is now the same as the file

## [0.85] - 2023-09-27
### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Building works again
- File dialog on android 13 uses system dialog and works now

### Added
- Translations: norwegian(nb), basque(eu)

### Changed
- Server fallback should work now even when the server return 502

## [0.84] - 2020-12-28
### Added
- Refreshable favorites and history lists
- Mark removed stations red, and broken stations yellow
- Translation updates
- Adaptive launcher icon
- Testing framework
- Stop button to MPD
- Very basic android TV support
- LastFM Api key changeable by user in settings menu

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Recording in android 10
- Correctly display audio players in list of external play
- Play audio warnings as music and not as alarm
- False negatives in hls stream detection

## [0.83] - 2020-04-15
### Changed
- "Remove from favorites" usability
- Track history with icons disabled (#774)

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Added fallback if dns resolve does not return anything
- Fix state updating of record button (#785)
- Show previously picked time when editing alarm's time (#784)
- Start recording after storage permissions are granted (#783)

## [0.82] - 2020-03-07
### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Audio focus on pause
- Sudden stop of playback after it beeing resumed after connection loss

### Changed
- Swap station name and track name in full screen player

## [0.81] - 2020-03-03
### Added
- Export history to m3u

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Make sure all.api.radio-browser.info is not used directly
- Play time in fullscreen player
- Some crashes
- Stop notification relaunch after stop
- External player interactions
- Autostart of notification

### Changed
- Library: material 1.2.0-alpha05
- Library: gson 2.8.6
- Library: cast 18.1.0
- Library: lifecycle 2.2.0
- Library: searchpreference 2.0.0

## [0.80] - 2020-02-10
### Added
- Fullscreen player
- Password support for MPD
- Show warning for use of metered connections
- Flag symbols in countries tab
- History of the played tracks
- Stations search now shows results as you type
- Option to resume on wired or bluetooth device reconnection

### Changed
- **Translation Maintenance**:
    - Performed a comprehensive cleanup of localized strings across all languages, removing obsolete entries for retired features (MPD, Alarm Clock, Recording).
    - Fully modernized the **Basque (eu)** translation, bringing it up to date with all recent UI features and settings.
    - Standardized resource naming across the project, ensuring all languages use `strings.xml` consistency.
    - Replaced manual "..." with proper ellipsis characters in several language files for better typography.

### Fixed
- Connection issues with android 4 for most people

### Changed
- Library: OKhttp 3.12.8
- Library: Cast 18.0.0
- Use countrycode field from API instead of country field
- Reworked user interface for MPD which now allows explicit management of several servers
- Improved user interface of recordings

### Removed
- Server selection from settings. There is an automatic fallback now.
- Old main server is not used anymore (www.radio-browser.info/webservice)
