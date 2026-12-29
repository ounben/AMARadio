# Security Policy

## Supported Versions

Security updates are provided only for the **latest published release** of AMARadio (`com.ounben.amaradio`) distributed through official channels (Google Play, F-Droid, and GitHub Releases). Older releases do not receive backported security fixes.

| Version | Supported | Distribution Channels |
| :--- | :--- | :--- |
| Latest release | Yes | Google Play (`play`), F-Droid (`foss`), GitHub Releases (`foss` / `play`) |
| Older releases | No | Please update to the latest release |

Supported Android platform range: `minSdk 26` (Android 8.0) through `targetSdk 37` (Android 17).

## Reporting a Vulnerability

**Please do not report security vulnerabilities in public GitHub issues, discussions, or pull requests.** Public reports can expose users before a fix is available.

Instead, please report potential vulnerabilities privately using one of the following channels:

1. **Preferred: GitHub Private Vulnerability Reporting**
   Submit a private report through the repository's **Security** tab -> **Report a vulnerability**:
   [https://github.com/ounben/AMARadio/security/advisories/new](https://github.com/ounben/AMARadio/security/advisories/new)
2. **Alternative: Direct Email**
   Send an email to [ben@ounben.com](mailto:ben@ounben.com) with the subject line `[AMARadio Security]`.

### What to Include

To help reproduce and assess the issue quickly, please include as much of the following as possible:

- A clear description of the vulnerability and the affected component or screen.
- Potential impact and realistic attack scenario.
- Step-by-step instructions to reproduce the issue (or a minimal Proof of Concept / sample file).
- AMARadio app version and build flavor (`FOSS` or `Play`).
- Android version and device type (phone, tablet, foldable, Android TV, or Android Auto).

## Scope and Security Context

### Design Principles That Reduce Attack Surface

AMARadio is intentionally designed as a local-first client with a minimal data footprint:

- **No accounts or backend login:** The app has no user accounts, cloud authentication, or proprietary backend servers.
- **No ads, analytics, or trackers:** No third-party ad networks or telemetry SDKs are included (see the [Privacy Policy](https://ounben.com/amaradio/privacy-policy-for-amaradio/) and [PrivacyPolicy.md](PrivacyPolicy.md) for full network request details).
- **Minimal permissions:** Location permissions (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) and `READ_EPG_DATA` are explicitly stripped via `AndroidManifest.xml`, and `NEARBY_WIFI_DEVICES` is marked `neverForLocation`.
- **Flavor isolation:** The `foss` flavor contains no Google Play Services dependencies. The `play` flavor removes recording services, recording schedule receivers, `FOREGROUND_SERVICE_SPECIAL_USE`, and `SCHEDULE_EXACT_ALARM`.
- **Scoped file sharing:** `FileProvider` is restricted to `cache/shared_exports/`, and user recordings/exports rely on Android's Storage Access Framework (SAF).

### In Scope

Reports involving real, exploitable security issues in AMARadio's codebase or configuration are in scope, including:

- **Untrusted input parsing:** Handling of external stream URLs, `.m3u` / `.m3u8` / `.pls` playlist files, and backup `.zip` imports (such as path traversal / Zip Slip, malformed archive handling, or resource exhaustion).
- **Android IPC and exported components:** Input validation and access control across exported components (`ActivityMain` handling `ACTION_VIEW`, `ACTION_SEND`, and `MEDIA_PLAY_FROM_SEARCH`; `PlayerService` handling Media3/MediaBrowser and service intents; `StationIconProvider`; and broadcast receivers).
- **Local storage and backups:** Protection of user databases (`AMARadioUserDatabase`), `SharedPreferences`, Android Auto Backup / manual backup files, and SAF file handling.
- **Local network casting components:** FCast (`foss` and `play`), Google Cast integration (`play`), and the temporary local HTTP artwork server (`CastArtworkServer`) active during casting.
- **Third-party dependencies:** Known vulnerabilities in bundled libraries that are actually reachable and exploitable in AMARadio.

### Out of Scope

The following items are generally out of scope unless combined with an exploitable vulnerability in AMARadio itself:

- **Unencrypted HTTP (cleartext) radio streams:** `android:usesCleartextTraffic="true"` and `network_security_config.xml` (`cleartextTrafficPermitted="true"`, trusting system CAs only) are enabled intentionally because many public radio broadcasters still serve audio streams exclusively over plain HTTP.
- **Third-party radio servers and catalog mirrors:** Availability, content, logging, or server-side TLS configurations of third-party radio stations or community-operated `radio-browser.info` servers.
- **LAN casting transport limitations:** Cleartext local-network communication inherent to casting protocols (such as FCast LAN control or local artwork serving to a Cast receiver on the same network).
- **Rooted, unlocked, or ADB-compromised devices:** Attacks requiring physical access to an unlocked device, root privileges, or debugging access.
- **Unverified scanner output:** Automated static-analysis findings or dependency alerts without a demonstrated security impact on AMARadio.

## Response Process

AMARadio is maintained as an independent solo open-source project (`ounben`), so timelines are handled realistically and transparently:

1. **Acknowledgement:** Reports are typically acknowledged within a few days (generally within 7 days, depending on availability).
2. **Assessment and Prioritization:** Confirmed issues are triaged and scheduled for remediation based on practical severity and user impact.
3. **Updates:** Progress and technical questions are shared privately in the GitHub Security Advisory or email thread.
4. **Fix and Coordinated Disclosure:** Once a fix is prepared, tested, and published to official release channels (GitHub Releases, Google Play, and F-Droid), details may be disclosed publicly in a coordinated manner so users have time to update. Reporters can be credited in the advisory or changelog if they wish.

---

Last updated: December 29, 2026
