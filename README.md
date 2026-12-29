[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![Exodus Privacy](https://img.shields.io/badge/Exodus%20Privacy-0%20Tracker-brightgreen?logo=android)](https://reports.exodus-privacy.eu.org/de/reports/com.ounben.amaradio/latest/)
[![VirusTotal](https://img.shields.io/badge/VirusTotal-0%2F96%20Clean-brightgreen?logo=virustotal&logoColor=white)](https://www.virustotal.com/gui/url/c1e58ff9153b301fbd6a3f6e93cdca9f2e206010ebc7f83430322b652cecade7?nocache=1)
[![Google Play](https://img.shields.io/badge/Google_Play-AMARadio-410099?logo=googleplay&logoColor=white)](https://play.google.com/store/apps/details?id=com.ounben.amaradio)
[![F-Droid](https://img.shields.io/f-droid/v/com.ounben.amaradio?logo=f-droid&logoColor=white&color=blue)](https://f-droid.org/packages/com.ounben.amaradio/)
[![GitHub Release](https://img.shields.io/github/v/release/OunBen/AMARadio?logo=github&color=blue)](https://github.com/OunBen/AMARadio/releases/latest)
[![Radio-Browser](https://img.shields.io/badge/Data-Radio--Browser.info-1E88E5?logo=radio&logoColor=white)](https://www.radio-browser.info/)
[![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org/)

# AMARadio Open Source Radio
Ad-Free - No Paywall - Just Radio

<img width="2212" height="1080" alt="amaradio_wallpaper" src="screenshots/amaradio_wallpaper.jpg" />

**AMARadio** is an open-source Android application for worldwide internet radio streaming. Powered by the community-maintained [radio-browser.info](https://www.radio-browser.info/) catalog, AMARadio provides access to thousands of radio stations across phones, tablets, foldables, Android TV, and Android Auto.

Website: [amaradio.org](https://amaradio.org/) | Privacy Policy: [ounben.com/amaradio/privacy-policy-for-amaradio](https://ounben.com/amaradio/privacy-policy-for-amaradio/)

<div align="left">
  <a href="https://play.google.com/store/apps/details?id=com.ounben.amaradio"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80" /></a>
  <a href="https://f-droid.org/packages/com.ounben.amaradio">
    <img src="https://f-droid.org/badge/get-it-on.png"
    alt="Get it on F-Droid"
    height="80" /></a>
  <a href="obtainium://add/https://github.com/ounben/AMARadio"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="80" /></a>
  <br />
  <sub>(Obtainium installed? <a href="obtainium://add/https://github.com/ounben/AMARadio">Add directly</a> | No Obtainium? <a href="https://github.com/ImranR98/Obtainium">Download app</a>)</sub>
</div>

## Core Philosophy

AMARadio is built for a straightforward, distraction-free listening experience. The app is **ad-free and contains no trackers or analytics**. Started as a personal project for an open and simple global radio player, AMARadio focuses on stability, transparency, and practical usability.

## Acknowledgments

Special thanks to the [RadioDroid](https://github.com/Segler-Alex/RadioDroid) project for its inspiration and foundational work in open-source radio streaming.

## Key Features

- **Build Flavors (`foss` and `play`)**:
  - **`foss` (F-Droid / GitHub)**: Includes live stream recording, scheduled recordings, and FCast support, with no Google Play Services dependencies.
  - **`play` (Google Play)**: Includes Google Cast (Media3 Cast) and FCast support; recording features are disabled.
- **Live & Scheduled Recording (`foss` flavor)**: Record live radio streams directly on-device or schedule recurring, time-zone-aware recordings with an integrated playback view.
- **Casting Support (Google Cast & FCast)**: Stream audio to external receivers using open-source **FCast** in both flavors, plus **Google Cast (Chromecast)** via AndroidX Media3 Cast in the `play` flavor.
- **Android TV / Google TV Support**: Dedicated Leanback interface (`TvMainActivity`) with D-Pad navigation, overscan padding, and focus restoration.
- **Android Auto Integration**: Built on AndroidX Media3 `MediaLibraryService` with a driver-safe folder hierarchy, voice search, HLS/TS support, and session-anchor stability handling for Android 15+.
- **Home Screen Widgets**: Full and compact widgets built with **Jetpack Glance**, displaying live track metadata, anti-ghost background service controls, Mutex-sequenced state updates, and adaptive system picker previews.
- **Radio Alarms & Sleep Timer**: Schedule recurring radio alarms and configure a sleep timer directly from the top bar.
- **Custom Radio Stations & Playlists**: Add personal streams with local icon storage, catalog metadata matching, drag-and-drop reordering (with accessible button/action alternatives), favorite lists, and M3U playlist import/export.
- **Accessibility**: Built with TalkBack and Jieshuo screen-reader support, scroll-range accessibility events, polite live-region playback announcements, non-gesture reordering alternatives, and high-contrast Light/Dark base surfaces. Accessibility is an ongoing effort; see [ACCESSIBILITY.md](ACCESSIBILITY.md) for tested environments, current limitations, and contributor guidelines.
- **Search, Filtering & Failover**: Search and filter stations by name, country, language, and locally cached Radio-Browser tags, with automatic mirror server failover and optional click-count reporting to `radio-browser.info`.
- **Adaptive Layouts & UI Scaling**: In-app UI scaling (`80%` to `125%`) that preserves Android's system font scale, alongside adaptive layouts for tablets, foldables (including tabletop mode), and wide screens with a navigation rail and persistent side player panel.
- **Broad Language Support**: Available in **87 languages and regional variants** (90 locale resource directories including Android legacy code aliases), including African languages such as Afrikaans, Amharic, Hausa, Igbo, Swahili, Xhosa, Yoruba, and Zulu, with a built-in in-app language selector.
- **Streaming Engine & Metadata**: Powered by **AndroidX Media3 (ExoPlayer)** with OkHttp data sources, dynamic track metadata (including Ogg Vorbis and chained Opus streams), and Coil image loading.
- **Dual-Database Architecture**: Uses Room to separate the synced global Radio-Browser catalog (`radio_browser_database`) from personal user data (`user_data.db`: favorites, playlists, history, custom filters, alarms, and recording schedules), keeping personal data intact across catalog updates and Android Auto Backup.

## Youtube Video
<p align="left">
  <a href="https://www.youtube.com/watch?v=JTJLFj8M1XI">
    <img src="https://img.youtube.com/vi/JTJLFj8M1XI/maxresdefault.jpg" alt="AMARadio Video Demo" width="600" />
  </a>
  <br />
<sub>--> <a href="https://www.youtube.com/watch?v=JTJLFj8M1XI">Watch full video demo on YouTube</a></sub>
</p>


## Screenshots

<p align="left">
  <img src="screenshots/AMARadio_Playstore_Free_Worldwide_Radio.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Advanced_Filter_Option.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Android_Auto_Integration.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Widget_Support.webp" width="24%" />
</p>
<p align="left">
  <img src="screenshots/AMARadio_Playstore_Light_Mode_Dark_Mode.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Grid_View_List_View.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Track_History_Station_History.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_UI_Scaling.webp" width="24%" />
</p>
<p align="left">

  <img src="screenshots/AMARadio_Playstore_Languages.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Auto_Sync_Radio_Browser_Database.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Talkback.webp" width="24%" />
  <img src="screenshots/AMARadio_Playstore_Android_17_Updates.webp" width="24%" />
</p>

## Getting Started

### Installation
You can download AMARadio from [F-Droid](https://f-droid.org/packages/com.ounben.amaradio/), the [Google Play Store](https://play.google.com/store/apps/details?id=com.ounben.amaradio), [Obtainium](https://obtainium.imranr.dev/), or the [GitHub releases page](https://github.com/ounben/AMARadio/releases).

### Building from Source
To build the project locally, ensure you have a recent version of Android Studio installed.

1. Clone the repository:
   ```bash
   git clone https://github.com/ounben/AMARadio.git
   ```
2. Open the project in **Android Studio**.
3. Build using the Gradle wrapper (either both flavors or a specific flavor):
   ```bash
   ./gradlew assembleFossDebug
   ```
   or
   ```bash
   ./gradlew assemblePlayDebug
   ```

## Technical Specification

- **Language**: 100% Kotlin
- **UI Framework**: Jetpack Compose, Material 3 (Adaptive Layouts), and Jetpack Glance
- **Architecture**: MVVM with Activity-scoped ViewModels, Kotlin Coroutines, and Paging
- **Persistence**: Room with Dual-Database Architecture (`AMARadioDatabase` for the station catalog, `AMARadioUserDatabase` for user data) and DataStore
- **Networking & Images**: OkHttp, Kotlinx Serialization, and Coil
- **Media & Casting**: AndroidX Media3 (ExoPlayer, HLS, MediaSession, OkHttp DataSource, Cast in the `play` flavor) and FCast (`foss` and `play` flavors)
- **Background Tasks**: WorkManager
- **Build Flavors**: `foss` (recording & FCast, no Play Services) and `play` (Google Cast & FCast, Play Review/Integrity, recording disabled)
- **SDK Levels**: `minSdk 26` (Android 8.0), `targetSdk 37` / `compileSdk 37` (Android 17)

## UML

<p align="left">
  <img src="docs/UML/UML_AMARadio_Custom_Favorit.png" width="100%" />
</p>

## Accessibility

Accessibility priorities, tested environments, known limitations, contributor expectations, and bug-reporting instructions are documented in [ACCESSIBILITY.md](ACCESSIBILITY.md).

## Security

To report security vulnerabilities privately or review our security scope and supported versions, see [SECURITY.md](SECURITY.md).

## Contributing

Contributions are welcome. Before opening an issue or pull request, please review [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md):
- Report bugs, accessibility barriers, or feature requests via the [GitHub Issue Tracker](https://github.com/ounben/AMARadio/issues).
- Submit focused improvements via Pull Requests (provide new or modified UI strings in English only in `values/strings.xml`).
- Review accessibility requirements in [ACCESSIBILITY.md](ACCESSIBILITY.md) for any UI changes.

## Privacy & Third-Party Notices

- **Privacy Policy**: Available online at [ounben.com/amaradio/privacy-policy-for-amaradio](https://ounben.com/amaradio/privacy-policy-for-amaradio/) and in [PrivacyPolicy.md](PrivacyPolicy.md).
- **Third-Party Software**: AMARadio incorporates open-source components and libraries under various licenses (including Apache 2.0, MIT, and CC0). For the list of third-party dependencies, copyright notices, and license texts, see [NOTICES.md](NOTICES.md).
- **Website**: [amaradio.org](https://amaradio.org/)

## License

This project is licensed under the **GNU General Public License v3.0**. Detailed information can be found in the [LICENCE](LICENCE) file.

---
<p align="left">
  AMARadio - Ad-Free - No Paywall - Just Radio.
</p>
