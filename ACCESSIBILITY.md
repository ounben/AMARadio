# Accessibility Statement for AMARadio

## Commitment

AMARadio (`com.ounben.amaradio`) is committed to making worldwide internet radio accessible to everyone, including blind and low-vision listeners, older adults, keyboard and D-Pad users, and anyone relying on assistive technologies. Accessibility is an ongoing engineering priority across core tasks such as browsing and searching stations, controlling playback, managing favorites, setting alarms or sleep timers, and recording streams.

## Goals and Conformance

AMARadio is developed with **Android Accessibility Best Practices** and **WCAG 2.1 Level AA** as guiding targets where applicable to native Android mobile, TV, automotive, and widget interfaces.

Rather than claiming formal third-party conformance certification, we treat accessibility as continuous work: we document what is implemented today, track real barriers openly under [Known Limitations](#known-limitations), and address regressions as part of regular maintenance.

## Supported Environments

Based on the current Gradle and `AndroidManifest.xml` configuration:

- **Android Versions:** `minSdk 26` (Android 8.0) through `targetSdk 37` / `compileSdk 37` (Android 17). Regularly tested on Android 12, 13, 15, and 17; other Android versions or heavily customized manufacturer skins may behave differently.
- **UI & Media Stack:** Jetpack Compose, Material 3 (including Adaptive Layouts), Jetpack Glance, and AndroidX Media3.
- **Build Flavors:**
  - `foss` (GitHub / F-Droid): includes live stream recording, scheduled recordings, and FCast support; no Google Play Services.
  - `play` (Google Play): includes Google Cast (Media3 Cast) and FCast support; recording controls are disabled.
- **Form Factors & Platforms:**
  - **Phones, Tablets, and Foldables:** Adaptive layouts with navigation rail, side player panel on wide screens, and tabletop player mode (`TabletopPlayerScreen.kt`).
  - **Android TV / Google TV:** Dedicated Leanback launcher activity (`TvMainActivity`) with D-Pad navigation, overscan padding, and focus restoration.
  - **Android Auto:** Media3 `MediaLibraryService` integration (`AMARadioBrowser.kt`) with driver-safe browse hierarchy and voice search.
  - **External Casting:** Google Cast (`play` flavor) and FCast (`foss` and `play` flavors).
  - **Home Screen Widgets:** Full and compact Jetpack Glance widgets (`AMARadioFullWidget`, `AMARadioSmallWidget`).
- **Assistive Technologies & Input Methods:**
  - **Tested on key flows:** Touch input, Android **TalkBack**, and **Jieshuo** screen readers; D-Pad remote navigation on Android TV.
  - **Partial / community-verified:** External keyboards, Switch Access, and other screen readers (desktop/tablet keyboard shortcuts and focus/hover indicators exist on several controls, though full end-to-end coverage is still evolving).
- **Localization:** English base strings (`values/strings.xml`) plus 89 localized `values-*/strings.xml` resource directories (90 locale directories in total), with an in-app language selector.

## Current Accessibility Highlights

The following capabilities are implemented in the codebase today:

- **Screen Reader List & Status Semantics:** `ListAccessibility.kt` (`BindListScrollRangeAccessibility`, `listItemCollectionInfo`, `gridItemCollectionInfo`) emits scroll-range events for TalkBack and Jieshuo; polite live regions (`LiveRegionMode.Polite`) announce playback status, errors, toasts, and validation feedback (`PlayerScreens.kt`, `MainScreen.kt`, `RecordingScheduleUi.kt`, `RadioAlarmUi.kt`).
- **Non-Gesture Reordering:** Drag-and-drop station and playlist reordering (`StationComposables.kt`, `FavoriteListDialogs.kt`) exposes `CustomAccessibilityAction` entries (move to top, up, down) and a clickable `48.dp` handle button (`Role.Button`) that opens a move-position dialog. `RecordingPlayer.kt` also provides `customActions` for seeking and playback control.
- **Optional Motion Gestures:** Shake-to-switch (`ShakeSettingsDialog.kt`) is optional and user-configurable.
- **Typography & Scaling:** `Theme.kt` (`AMARadioTheme`) and `UiScaler.kt` apply the in-app UI scale (`80%` to `125%`) to `Density.density` while preserving Android's system `fontScale` to avoid compounded text scaling. `AmaradioTypography` enables `Hyphens.Auto` and `LineBreak.Heading` on headlines and titles.
- **High-Contrast Base Surfaces:** Primary text uses `#000000` on `#FFFFFF` (21:1) in Light Mode and `#FFFFFF` on `#000000` / `#121212` in Dark Mode, with secondary text (`#444444` on `#FFFFFF`, `#BBBBBB` on `#121212`) at ~9.7:1.

## Known Limitations

An honest audit of the current codebase identifies the following open accessibility gaps:

1. **Accent and Status Color Contrast in Light Mode (`ui/Theme.kt`, `ui/PlayerScreens.kt`, and multiple screens):**
   - The brand accent `AmaradioAmber` (`#FF8F00`) has ~2.29:1 contrast against `LightBackground` (`#FFFFFF`) and ~1.91:1 against `LightSurfaceVariant` (`#EBEBEB`), which is below WCAG 2.1 AA thresholds (4.5:1 for normal text, 3.0:1 for large text and UI components). It is currently used directly for foreground text, icons, and active station highlights on Light Mode surfaces across `PlayerScreens.kt`, `StationComposables.kt`, `SettingsScreen.kt`, `AboutScreen.kt`, `Dialogs.kt`, `AudioDialogs.kt`, `RecordingsTab.kt`, `RecordingScheduleUi.kt`, `RadioAlarmUi.kt`, and `FavoriteListDialogs.kt`.
   - In `PlayerScreens.kt` (`PlayerStatusRow`), hardcoded status colors `playingColor = Color(0xFF4CAF50)` (~2.53:1 on white) and `errorColor = Color(0xFFF44336)` (~3.86:1 on white) do not meet WCAG AA 4.5:1 for small status text in Light Mode.
2. **Touch Targets Below `48.dp`:**
   - **Home Screen Widgets:** Clickable controls in `widget/AMARadioFullWidget.kt` (playback icons at `32.dp`/`36.dp`, app icon at `40.dp`, tab bar at `38.dp`, filter/pagination buttons at `30.dp`, station rows at `40.dp`) and `widget/AMARadioSmallWidget.kt` (previous/play-pause/next controls at `36.dp`/`40.dp`, app icon at `44.dp`) fall below Android's `48.dp` minimum touch target guideline.
   - **Filter Screen (`ui/FilterScreen.kt`):** Tag operator buttons (`AND`/`OR`/`NOT`) use `36.dp` height and do not expose `Role.RadioButton` or `selected` semantics; several clickable filter/sort selector fields use `44.dp` height.
   - **In-App UI Scaling Below 100% (`utils/UiScaler.kt`):** Reducing UI scale down to the `80%` minimum shrinks visual touch targets proportionally below `48.dp`.
3. **Hardcoded English Strings and Non-Dynamic Widget Labels:**
   - `widget/AMARadioSmallWidget.kt` uses hardcoded English `contentDescription` values (`"Previous"`, `"Play/Pause"`, `"Next"`), and `widget/AMARadioFullWidget.kt` uses hardcoded `"Play/Pause"` and `"Playing"`. The static `"Play/Pause"` label does not reflect whether playback will start or pause.
   - A few mobile UI strings remain hardcoded in English instead of `strings.xml`: `"Global API"`, `"Refresh API Stats"`, `"Recent Updates (Local)"`, `"No recent changes recorded."` (`ui/ServerInfoScreen.kt`); `"None"` fallback in a `contentDescription` and `"AND"`/`"OR"`/`"NOT"` (`ui/FilterScreen.kt`); `"Retry"` (`ui/CategoriesScreen.kt`, `ui/StationComposables.kt`).
4. **Incomplete Heading Semantics (`heading()`) Across Screens:**
   - `semantics { heading() }` is present in `RadioAlarmUi.kt`, `RecordingScheduleUi.kt`, `RecordingStatusBar.kt`, and `ShakeSettingsDialog.kt`, but missing on section headers in `SettingsScreen.kt` (`SettingsCategory`), `ServerInfoScreen.kt`, `AboutScreen.kt`, `FilterScreen.kt`, `MainScreen.kt` / `StarredScreen.kt`, and all Android TV screens (`tv/`). This limits heading-by-heading navigation in TalkBack and Jieshuo.
5. **Android TV Screen Reader Semantics (`tv/`):**
   - Android TV screens (`TvAppShell.kt`, `TvTheme.kt`, `TvDiscoverScreen.kt`, `TvDialogs.kt`, `TvSettingsScreen.kt`, `TvAudioAndDeviceDialogs.kt`, `TvRecordingsAndTimersScreen.kt`) support D-Pad focus navigation, focus rings, and icon `contentDescription` labels, but largely lack explicit Compose semantics (`heading()`, `LiveRegionMode`, `stateDescription`, `Role.Switch`/`Role.Checkbox`/`Role.RadioButton` on custom rows, and `BindListScrollRangeAccessibility`).
   - In `tv/TvDialogs.kt`, the Play/Pause button's `contentDescription` checks `PlayState.Playing` only and omits `PlayState.PrePlaying` (unlike `TvAppShell.kt`).
6. **Long-Press Discoverability and Missing Semantic Roles:**
   - `StationListItem` and `StationGridItem` (`ui/StationComposables.kt`) attach station options to `onLongClick` via `combinedClickable` without an explicit `onLongClickLabel` or `CustomAccessibilityAction` on the item node. In addition, tapping the star button on an already-favorited station is a no-op (users must long-press to manage/remove it).
   - `SettingsClickable` (`ui/SettingsScreen.kt`) uses `.clickable` without `role = Role.Button`.
7. **Text Truncation at High System Font Scales:**
   - Several compact rows, tabs, widgets, and player metadata slots (`StationComposables.kt`, `PlayerScreens.kt`, `ServerInfoScreen.kt`, Glance widgets) constrain text to `maxLines = 1` or `maxLines = 2` with `TextOverflow.Ellipsis`, which can truncate long station titles or metadata when large Android font scaling (`fontScale` > 1.3x) is combined with larger `UiScaler` settings.
8. **No Automated Accessibility Test Suite Yet:**
   - Current automated tests cover JVM unit logic only. Automated Compose UI / Accessibility Test Framework (ATF) checks are not yet wired into CI; verification currently relies on manual testing.

## Contributor Requirements

All pull requests that add or modify Jetpack Compose, Material 3, Android TV, or Glance widget UI must follow these rules:

1. **Meaningful Labels (`contentDescription`):**
   - Provide clear, localized `contentDescription` values from `values/strings.xml` for every interactive icon, image button, or meaningful visual indicator.
   - Set `contentDescription = null` on purely decorative icons, or hide redundant child nodes with `clearAndSetSemantics {}` when a parent container provides a combined accessible label.
   - Dynamic controls (such as Play/Pause, Mute/Unmute, Favorite/Unfavorite) must announce their current action or state accurately (including buffering/connecting states where relevant).
2. **Semantics, Roles, and Headings:**
   - Mark section titles with `Modifier.semantics { heading() }` so screen reader users can jump by headings.
   - Declare explicit roles (`Role.Button`, `Role.Switch`, `Role.Checkbox`, `Role.RadioButton`, `Role.Tab`) on custom clickable/toggleable containers, and use `stateDescription` for sliders, timers, and multi-state controls.
   - Use `LiveRegionMode.Polite` for non-focus-stealing status updates, playback errors, and validation messages.
   - Keep focus traversal order predictable (`isTraversalGroup`, `traversalIndex` where needed, and `focusRestorer` on Android TV).
3. **Minimum Touch Targets (`48.dp`):**
   - Ensure all clickable/tappable controls provide at least a `48.dp x 48.dp` interactive touch target (using `minimumInteractiveComponentSize()` or explicit `48.dp` sizing/padding), including in Glance widgets and filter toolbars.
4. **Color Contrast (Light and Dark Modes):**
   - Verify text and interactive iconography against both `AmaradioLightColorScheme` and `AmaradioDarkColorScheme` (target at least 4.5:1 for normal text and 3.0:1 for large text and UI components). Avoid placing `AmaradioAmber` (`#FF8F00`) or bright status colors directly on white/light gray surfaces for small text.
5. **Non-Gesture Alternatives:**
   - Never rely exclusively on drag-and-drop, swipe, shake, or undocumented long-press gestures. Provide visible buttons, `CustomAccessibilityAction` entries, and `onClickLabel` / `onLongClickLabel` descriptions.
6. **Localization and Dynamic Text:**
   - Place all user-visible text and accessibility labels in `app/src/main/res/values/strings.xml` (English only in PRs, per [CONTRIBUTING.md](CONTRIBUTING.md)). Never hardcode English strings in Composables or Glance widgets.
   - Use `sp` for text sizes, allow text to wrap cleanly where possible, and test layouts at large system font sizes (`fontScale >= 1.5x`).
7. **Document Verification in Pull Requests:**
   - Test user-facing changes with TalkBack (or Jieshuo) and state in the PR description what you tested (screen reader, font scale, Light/Dark mode, form factor). If you could not run a screen-reader check, state that explicitly.

## Reporting Accessibility Bugs

If you encounter a barrier while using AMARadio, please report it so we can track and fix it. You never need to share personal medical or disability information.

- **GitHub Issues (preferred):** Open an issue at [github.com/ounben/AMARadio/issues](https://github.com/ounben/AMARadio/issues) and apply (or mention) the `accessibility` or `a11y` label.
- **Direct Email:** Contact the maintainer directly at [ben@ounben.com](mailto:ben@ounben.com) if GitHub is inaccessible or you prefer private reporting.

Helpful details to include (as much as is convenient):
- **What you were trying to do** (e.g., searching stations, setting an alarm, starting a recording, using a widget or Android TV).
- **What happened vs. what you expected** (e.g., unlabeled button, focus jump, unreadable contrast, clipped text).
- **Your environment:** Device model, Android version, AMARadio version and flavor (`FOSS` or `Play`), and assistive technology (e.g., TalkBack, Jieshuo, external keyboard, D-Pad).
- **Optional attachments:** Screenshots or screen recordings are welcome when helpful, never required.

### Triage and Maintenance

Accessibility issues are maintained by the project maintainer (`ounben`) alongside community testers and contributors:

- **High severity:** Blocks a core task (playing a station, navigating primary screens, controlling playback) with no practical workaround. Prioritized ahead of routine polish.
- **Medium severity:** Makes a task slow, confusing, or awkward (unclear labels, missing headings, low contrast, rough focus order), though a workaround exists.
- **Low severity:** Minor polish issues that do not prevent completing a task.

We aim to acknowledge reports during regular triage, share workarounds when available, post progress in the issue thread, and invite reporters to verify fixes once released. If repository ownership changes in the future, ongoing accessibility tracking and testing practices transfer with the project.

---

Last updated: December 29, 2026
