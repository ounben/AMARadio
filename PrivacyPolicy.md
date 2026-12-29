# Privacy Policy for AMARadio

Last updated: 2026-12-15 (App version 1.68)

Online version: [https://ounben.com/amaradio/privacy-policy-for-amaradio/](https://ounben.com/amaradio/privacy-policy-for-amaradio/) | Website: [https://amaradio.org/](https://amaradio.org/)

Welcome to AMARadio! We are committed to protecting your privacy. This Privacy Policy explains what data AMARadio does (and does not) process, which network requests the app makes, and how the **FOSS** (F-Droid / GitHub) and **Google Play** editions differ.

## 1. Summary & Data We Do Not Collect

AMARadio is a free, open-source, ad-free internet radio player.

- **No user accounts or registration**
- **No advertising SDKs or advertising IDs**
- **No analytics, behavioral tracking, or crash-reporting telemetry**
- **No location access** (`ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` are explicitly removed from the app manifest)
- **No sale or sharing of personal data**

## 2. Data Stored Locally on Your Device

All user preferences and app data are stored locally on your device and are never uploaded to developer-controlled servers:

- Favorite stations, custom playlists, custom stations, and custom filters
- Station playback history and track history (including cached cover images stored in app-private storage)
- Per-station audio settings (manual and automatic loudness normalization gains, equalizer profiles, and Dynamic Range Compression overrides)
- Radio alarms, scheduled recordings and recorded audio files (FOSS edition only)
- Shake gesture settings and general app preferences

You can optionally export or import backups (JSON/M3U) locally at your own discretion. Standard Android Auto Backup may back up app preferences and databases according to your device's Android system settings.

## 3. Network Requests & Third-Party Services

Because AMARadio streams live internet radio and synchronizes a public station directory, the app makes the following network connections. As with any internet request, the receiving server automatically sees your IP address and standard HTTP headers (such as the app `User-Agent`).

### 3.1 Station Directory & CDN Snapshots
- **Developer-Operated Static CDN / Mirrors**: To enable fast initial setup and catalog refreshes without overloading community servers, AMARadio downloads pre-built public [Radio-Browser](https://www.radio-browser.info/) station snapshots (`stations.db.gz`) from `https://radiobrowser-cdn.ounben.com` and `https://radiobrowser-fallback.ounben.com` (with fallback mirror `radiobrowser.ounben.com`). These endpoints serve static public directory files only; AMARadio does not send personal identifiers, and no user profiling or tracking is performed.
- **Official Radio-Browser API**: Incremental catalog updates, server status checks, and fallback API queries connect directly to official community-run Radio-Browser servers (`de1.api.radio-browser.info`, `de2.api.radio-browser.info`).

### 3.2 Radio-Browser Station Click Counting (Optional)
- When enabled (**Settings → Other → Radio station click counter**), starting playback of a Radio-Browser station sends a throttled, anonymous click event (`GET https://de1.api.radio-browser.info/json/url/<stationUuid>`) to Radio-Browser to support public station popularity rankings.
- **Default setting**: **Off** in the **FOSS** edition; **On** in the **Google Play** edition. You can toggle this setting at any time.

### 3.3 Online Album Cover Art Lookup APIs (Opt-In)
- Online album art lookup is **disabled by default (`Off`)**.
- Only when you explicitly enable it in **Settings** or the **Album Art** tab does AMARadio query the selected third-party metadata service using **only the currently playing track's public metadata** (artist, title, album):
  - **MusicBrainz & Cover Art Archive** (`https://musicbrainz.org`, `https://coverartarchive.org`)
  - **iTunes Search API (Apple)** (`https://itunes.apple.com`)
  - **Auto**: Queries MusicBrainz first and falls back to the iTunes Search API if no artwork is found.
- If a radio stream embeds a track artwork URL in its live stream metadata, AMARadio may fetch that image directly. No personal or device identifiers are attached to cover art lookups.

### 3.4 Radio Broadcasters & Station Favicons
- Streaming audio and loading station logos connect directly to the respective third-party radio broadcaster or hosting server. Those third parties operate independently under their own privacy policies.

### 3.5 Local Network Casting (FCast & Google Cast)
- Casting discovers receivers strictly on your local Wi-Fi network (mDNS / local network) and may run a temporary, local-LAN-only HTTP server on your device to deliver the current station or track artwork to your Cast/FCast receiver.
- The **FOSS** edition supports open-source **FCast** only. The **Google Play** edition additionally includes **Google Cast** via Google Play Services.

### 3.6 External Links & Track Search
- Opening a station's homepage or using optional track search/share shortcuts (e.g., DuckDuckGo, MusicBrainz, Discogs, YouTube, Bandcamp, SoundCloud, Spotify, Apple Music, etc.) happens solely upon your explicit tap and leaves AMARadio for your browser or the chosen external app.

## 4. Google Play Services (Google Play Edition Only)

The **FOSS** edition (F-Droid / GitHub) contains **no** proprietary Google Play libraries.

The **Google Play** edition includes the following official Google Play libraries, which are subject to the [Google Privacy Policy](https://policies.google.com/privacy):

- **Google Play In-App Review API** (`com.google.android.play:review`): Displays Google Play's native in-app rating prompt when requested from Settings or after local usage milestones (counted solely on your device in `SharedPreferences`).
- **Google Play Integrity API** (`com.google.android.play:integrity`): Included as a Play-edition dependency for app/device integrity verification via Google Play Services when invoked. AMARadio does not collect, store, or associate integrity tokens with user identities.
- **Google Cast** (`androidx.media3:media3-cast`): Enables casting radio streams to Chromecast-compatible devices on your local network.

## 5. Device Permissions & Sensors

AMARadio requests only permissions required for its audio and playback features:

- **Internet & Network State (`INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`)**: Required to stream radio and synchronize the station catalog.
- **Local Network & Nearby Wi-Fi Devices (`ACCESS_LOCAL_NETWORK`, `NEARBY_WIFI_DEVICES` with `neverForLocation`, `CHANGE_WIFI_MULTICAST_STATE`)**: Used solely to discover Cast/FCast speakers and TVs on your local Wi-Fi network without accessing your physical location.
- **Foreground Service, Wake Lock & Notifications (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_SPECIAL_USE` [FOSS], `WAKE_LOCK`, `POST_NOTIFICATIONS`)**: Keep radio playback, alarms, and scheduled recordings (FOSS) running reliably with media controls.
- **Alarms & Boot Completed (`SCHEDULE_EXACT_ALARM` [FOSS], `RECEIVE_BOOT_COMPLETED`)**: Restore and trigger user-configured radio alarms and scheduled recordings (FOSS) reliably.
- **Bluetooth & Vibration (`BLUETOOTH`, `VIBRATE`)**: Handle Bluetooth audio device events and optional haptic feedback for the Shake Gesture.
- **Accelerometer (Shake Gesture)**: When Shake Gesture is enabled by the user, accelerometer readings are processed strictly in memory on-device and are never stored or transmitted.
- **Android TV Channel Integration (`WRITE_EPG_DATA`)**: Publishes favorite stations to the Android TV home screen channel when used on Android TV.

## 6. Open Source Transparency

AMARadio's full source code is publicly available at [https://github.com/ounben/AMARadio](https://github.com/ounben/AMARadio), and project information is available at [https://amaradio.org/](https://amaradio.org/). Anyone can audit the codebase, network endpoints, and build configuration (including reproducible FOSS builds for F-Droid).

## 7. Changes to This Privacy Policy

We may update this Privacy Policy whenever AMARadio introduces new features or changes how external services are used. Updates will be posted on [https://ounben.com/amaradio/privacy-policy-for-amaradio/](https://ounben.com/amaradio/privacy-policy-for-amaradio/) and in this repository with a revised "Last updated" date.

## 8. Contact Us

If you have any questions about this Privacy Policy, please contact us at [ben@ounben.com](mailto:ben@ounben.com) or open an issue on [GitHub](https://github.com/OunBen/AMARadio/issues).
