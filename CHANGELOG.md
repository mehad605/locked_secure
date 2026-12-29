# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.5.5] - 2026-12-30

### Performance
- **Dynamic accessibility event subscription (eliminates unlocked `system_server` UI stalls):**
  - While the device is **unlocked**, `PowerMenuBlockerService` now narrows `serviceInfo.eventTypes` to `TYPE_WINDOW_STATE_CHANGED` (`150 ms` timeout) instead of receiving global `TYPE_VIEW_SCROLLED`, `TYPE_WINDOW_CONTENT_CHANGED`, and `TYPE_WINDOWS_CHANGED` events across all apps at `40 ms`.
  - On `ACTION_SCREEN_OFF` and whenever locked, full lock-screen event monitoring (`40 ms` timeout) is immediately restored so power menu, Quick Settings, and volume-floor protection remain 100% unchanged.

## [2.5.3] - 2026-12-13

### Fixed
- **Universal 0 ms response across ALL pull zones (top edge, upper lock screen, AND notification-drag half-pulls):**
  - Restored `QuickSettingsShieldOverlay`'s invisible `ARMED` (`alpha = 0f`) 0 ms barrier strictly over the non-interactive clock / top Quick Settings row (`statusBarHeight .. 24%`, below `StatusBarGuardOverlay` with zero overlap).
  - Downward swipes anywhere in the top 24% (status bar OR slightly-below-status-bar thumb pulls) now fire 0 ms pre-arm protection consistently instead of slipping past the narrow status bar into the slow reactive path.
  - Notification-drag half-pulls (`> 24%`) slide their top Quick Settings row directly behind the already-attached 0 ms `ARMED` barrier — making Silent / Wi-Fi / Mobile Data untouchable from millisecond 0 without ever flashing a badge on bare-lock-screen taps, while lock-screen notifications below (`> 24%`), fingerprint, PIN, and emergency call stay untouched.

## [2.5.2] - 2026-12-13

### Fixed
- **Restored true 0 ms instant Quick-Toggle Shield (`StatusBarGuardOverlay` pre-arm):** Re-attached `StatusBarGuardOverlay` in `Shield Toggles` mode so top-edge status-bar pulls immediately display the frosted shield *before* SystemUI opens the tray (matching `v2.3.1`'s 0 ms zero-gap speed with automatic Realme/ColorOS `GLOBAL_ACTION_QUICK_SETTINGS` fallback), protected by a pull-settle grace window and 2-frame hide hysteresis so it never flickers or spasms.
- **Zero overlap with notification-drag half-pull guard:** Moved `TouchWakeOverlay`'s `1x1` outside-touch sensor to the bottom-right corner (`Gravity.BOTTOM | Gravity.END`) so top-edge pulls hit `StatusBarGuardOverlay` at 0 ms while notification drags below the status bar still wake the 75 ms active half-pull probe.

## [2.5.1] - 2026-12-12

### Fixed
- **Fixed lock-screen shade shield failing to appear / ~1 s delay (Council-audited root causes):**
  - Fixed `TouchWakeOverlay` WindowManager flags (`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_WATCH_OUTSIDE_TOUCH`, removing contradictory `FLAG_NOT_TOUCHABLE`) so Android's `InputDispatcher` reliably wakes the 75 ms active gesture probe at 0 ms on every lock-screen touch without intercepting pull-downs.
  - Removed the `skipGenericFastQsIds` poison latch and `72 dp` root filter in `AccessibilityShadeInspector`, separated unlock-safety queries from Quick Settings queries so collapsed/unrelated hits never suppress bounded BFS (360-node per-root budget), and propagated parent clickability to OEM tile-label child views.
  - Removed `emergency_call_button` from `UNLOCK_OR_CALL` `ForceDetach` (which prematurely detached overlays on Realme UI lock screens where the Emergency button stays in the accessibility tree during shade pulls), kept `TouchWakeOverlay` alive across transient non-SystemUI lock events, stopped the probe loop as soon as the shield lands, and cached display metrics and boot-startup state in memory to avoid main-thread IPC saturation.

### Added
- **User-configurable Volume Floor percentage (`10%` – `100%`):** Replaced the fixed 70% threshold with a customizable floor slider (`5%` steps, default `70%`) that keeps your pre-lock baseline rule (`min(preLockLevel, chosenFloor%)`) while allowing raises up to `100%`.
- **Optional `Start on Boot` toggle:** Lets users choose whether LockedSecure activates immediately after a reboot (Direct Boot, on by default) or stays paused after a reboot until LockedSecure is explicitly opened — without revoking Accessibility permissions.

### Changed
- **HCI-grounded 3-card dashboard redesign:** Reorganized the dashboard into three clear visual sections (**Core Protection** with co-located status & setup actions, **Lock-Screen Guards** with progressive-disclosure volume slider & live descriptions, and **Startup**), improving scannability, touch targets, and immediate feedback while staying under ~85 KiB.

## [2.5.0] - 2026-12-12

### Fixed
- **Eliminated lock-screen shade shield flicker / spasm and glitchy pull-downs:** Removed the permanent invisible peek-band overlay on the bare lock screen and stopped `StatusBarGuardOverlay` from intercepting native drag-downs in `Shield Toggles` mode, so both full status-bar pulls and notification-drag half-pulls glide smoothly. Added 2-frame hide hysteresis (180 ms confirmation), 16 px reposition deadzone, and self-induced `TYPE_WINDOWS_CHANGED` echo suppression so the frosted Quick-Toggle Shield stays rock-steady with zero flashing.
- **Fixed half-pulled and OEM Quick Settings detection (Realme UI, MIUI, Infinix XOS):** Sorted SystemUI inspection windows tallest-first (`NotificationShade` before `StatusBar`), walked all SystemUI roots during bounded BFS fallback while pruning notification-row subtrees so lock-screen messages never starve tile detection, cached learned OEM view IDs, resolved accurate `status_bar_height` across API 24–36 notch displays, and prevented lock-screen notification text mentioning words like "Wi-Fi" or "Ring" from falsely triggering the shield.
- **Fixed lock-screen 70% / pre-lock Volume Floor enforcement:** Switched dynamic receiver registration to `RECEIVER_EXPORTED` on Android 13+ so `VOLUME_CHANGED_ACTION` is reliably delivered, programmatically re-asserted `FLAG_REQUEST_FILTER_KEY_EVENTS` on in-place APK upgrades, replaced the overly strict `ringAtFloor && musicAtFloor` key gate with per-stream tracking plus post-key verification, fixed `Settings.System` `ContentObserver` URI matching and removed the 150 ms enforcement cooldown that skipped rapid volume drops, and ensured incoming call ringtones (`MODE_RINGTONE`) keep the volume floor active while active voice/VoIP calls (`MODE_IN_CALL` / `MODE_IN_COMMUNICATION`) remain bypassed.

### Added
- **Automated structured GitHub Release Notes (`scripts/generate_release_notes.sh` & `.github/release.yml`):** Publishes curated `New Features`, `Bug Fixes`, `Improvements`, artifact size tables, SHA-256 verification blocks, and compare links automatically on every tagged release.
- **Behavioral volume-floor and notification false-positive test suites:** Added Robolectric end-to-end tests in `AndroidVolumeFloorGuardTest` and notification/status-bar exclusion regression tests in `QuickSettingsShieldCalculatorTest`.

### Changed
- **Upgraded project README & release documentation:** Rewrote `README.md` with status badges, an accurate feature & threat-model matrix, transparent privacy & permissions disclosure, and updated `docs/RELEASING.md` to document automated release-note generation.

## [2.4.0] - 2026-12-08

### Added
- **0 ms Half-Pulled Shade Protection (closes notification-drag bypass):** Upgraded `QuickSettingsShieldOverlay` to a 3-state `DETACHED / ARMED / SHOWN` model coordinated by `LockScreenShadeGuard`. While locked with tray guard enabled, an invisible touch-blocking `ARMED` barrier sits strictly over the top Quick Settings peek band (`statusBarHeight .. statusBarHeight + 128dp`), so dragging down on a lock-screen notification to half-open the shade can never expose tappable Wi-Fi/Data/Silent toggles for even 1 ms — while notifications below stay touchable and PIN/pattern/biometric/emergency/in-call UI immediately triggers `ForceDetach`. Also re-enabled strictly locked-only, 140 ms debounced `typeWindowContentChanged` (`notificationTimeout="80"`) to auto-fit expanded shades and collapse half-pulled shades in `Block Tray` mode.
- **Lock-Screen 70% / Pre-Lock Volume Floor (`feature/volumefloor`):** Prevents lowering Ring, Notification, and Media volume below `min(preLockVolume, ceil(max * 0.70))` while locked (e.g., 85% or 70% pre-lock → floor 70%; 65% → floor 65%; 30% → floor 30%; increasing up to 100% is always allowed) and restores `Normal` ringer mode if muted/vibrated while locked. Enforced across hardware Volume Down (`canRequestFilterKeyEvents` + `onKeyEvent`), volume/ringer broadcasts, and `Settings.System` `ContentObserver` (Android 14 fallback), with active-call (`MODE_IN_CALL`) and alarm exemptions, Direct-Boot session persistence with `BOOT_COUNT` invalidation, and a compact optional toggle in the dashboard **LOCK-SCREEN GUARDS (OPTIONAL)** card.

## [2.3.1] - 2026-12-05

### Fixed
- **Realme UI / ColorOS `Shield Toggles` tray opening:** Automatically falls back from `GLOBAL_ACTION_NOTIFICATIONS` to `GLOBAL_ACTION_QUICK_SETTINGS` when an OEM ignores `GLOBAL_ACTION_NOTIFICATIONS` on the lock screen (while keeping the 0 ms toggle shield armed across the transition and remembering the device's preferred action for instant subsequent pulls).

## [2.3.0] - 2026-12-05

### Added
- **0 ms Status-Bar Pull Proxy (`StatusBarGuardOverlay`):** When lock-screen tray protection is enabled, attaches a tiny invisible `TYPE_ACCESSIBILITY_OVERLAY` strip strictly over the top status bar while awake and locked — intercepting top-edge pull-downs at 0 ms inside Android's InputDispatcher (even if an OEM battery manager freezes the app). In `Shield Toggles` mode, it arms the frosted toggle shield *before* opening notifications via `GLOBAL_ACTION_NOTIFICATIONS` (zero tap-race window); in `Block Tray` mode, it blocks pulls outright with zero flash.
- **Cached per-display Quick Settings bounds:** Persists calibrated Quick Settings bounds per display size in Direct-Boot-safe storage for immediate 0 ms first-frame accuracy.

### Changed
- **Lock-screen tray protection is now optional (`Off` by default):** Users can opt in from the dashboard (**Off** | **Shield Toggles** | **Block Tray**); when **Off**, zero overlay windows are attached and only power-menu blocking runs.
- **0% idle CPU & battery optimization:** Removed `typeWindowContentChanged` from `accessibility_service_config.xml` (eliminating continuous UI content-change wakeups), fixed `TYPE_WINDOWS_CHANGED` null-package handling, merged all non-overlay SystemUI windows in `AccessibilityShadeInspector`, committed overlay state only on successful `WindowManager` updates, and removed the early-height fail-open gate.

## [2.2.2] - 2026-12-05

### Changed
- **Instant (< 1 frame) Quick-Toggle Shield activation:** Pre-warms a hidden `0×0` non-touchable `TYPE_ACCESSIBILITY_OVERLAY` surface on `ACTION_SCREEN_ON` while locked (detaching completely on unlock/screen-off) so revealing the shield requires zero view inflation or SurfaceFlinger allocation delay.
- **~40× faster SystemUI bounds detection:** Replaced full 600-node cross-process BFS traversal on every frame with targeted in-process `findAccessibilityNodeInfosByViewId` queries for unlock bouncers and cross-OEM Quick Settings containers, eliminated cooldown while the shield is not yet visible, and excluded status-bar signal icons (`wifi_combo`, `mobile_combo`, `qs_signal_cluster`) from skewing shield bounds.

## [2.2.1] - 2026-12-05

### Fixed
- **Keep notification tray open in `Shield Toggles` mode:** Removed automatic shade-collapse fallback from `Shield Toggles` mode so pulling down the lock-screen notification tray or expanded Quick Settings drawer always stays open while hugging only the interactive toggle/brightness region with a translucent frosted shield (leaving the top clock and notifications visible and scrollable).
- **Trailing-edge animation sync & larger SystemUI node cap:** Added trailing-edge debounce in `PowerMenuBlockerService` so smooth swipe-up close animations never leave a stale shield, and increased `AccessibilityShadeInspector` node budget from `250` to `600`.

## [2.2.0] - 2026-12-05

### Added
- **Auto-Fit Quick-Toggle Shield (`TYPE_ACCESSIBILITY_OVERLAY`):** Lets users pull down and read notifications freely on the lock screen while automatically fitting a frosted touch-blocking shield over Quick Settings toggles (Wi-Fi, Mobile Data, Ring/Vibrate/Silent, Airplane Mode, Location, Hotspot, Brightness) across Realme UI, MIUI, Infinix XOS, Samsung One UI, and AOSP — with swipe-up-to-close, instant hide on unlock/screen-off/PIN bouncer, and automatic collapse for full-screen Control Center panels.
- **3-Mode Lock-Screen Notification Tray Selector:** Added a matte-dark dashboard selector (**Shield Toggles** default, **Block Tray**, **Allow**) backed by Direct-Boot-safe device-protected storage (`createDeviceProtectedStorageContext()`).
- **Backup & Data Extraction Hardening:** Disabled Android cloud backups and device-to-device transfers (`allowBackup="false"`, `fullBackupContent="false"`, `data_extraction_rules.xml`) and isolated `debug` builds from the release signing config.

## [2.1.0] - 2026-11-28

### Added
- **Direct Boot protection (`android:directBootAware="true"`):** `PowerMenuBlockerService` now starts immediately after a hardware force-reboot even before the first PIN unlock (BFU).
- **Lock-screen Quick Settings / Control Center dismissal:** Automatically collapses expanded Quick Settings and Control Center panels (`QuickSettings`, `QSPanel`, `QSDetail`, `ControlCenter`, or SystemUI Quick Settings announcements) while the device is locked (using `GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE` on API 31+ with `GLOBAL_ACTION_BACK` fallback on API 24–30), while explicitly excluding Keyguard/Bouncer/Biometric/InCall windows and keeping `canRetrieveWindowContent="false"`.
- **Safe Mode bypass protection in Device Owner mode:** `AdminReceiver` now enforces `UserManager.DISALLOW_SAFE_BOOT` alongside `setUninstallBlocked(true)` when provisioned as Device Owner.
- **Redesigned adaptive Shield + Padlock icon:** High-craft adaptive vector icon with a dedicated Android 13+ Material You monochrome layer (`ic_launcher_monochrome.xml`) and updated legacy WebP mipmaps.
- **Visual README showcase & dedicated Developer Guide (`docs/DEVELOPERS.md`):** End-user-focused README with dashboard & flow visuals, inspiration story, and loophole-hardening guide.

## [2.0.0] - 2026-11-27

### Changed
- Replaced Jetpack Compose, Material 3, Navigation 3, and AndroidX runtime dependencies with pure Android framework Views (`DashboardViewFactory`, `DashboardComponents`, `ShieldView`), shrinking the universal release APK from `4.15 MB` to `~59 KB` (`-98.6%`), DEX method references from `67,865` to `279` (`-99.6%`), and idle RAM from `32.8 MB` to `20.5 MB` (`-37.5%`).
- Refactored into a clean package-by-feature architecture (`feature/powerblocker`, `feature/deviceadmin`, `feature/dashboard`) with `domain` / `data` / `ui` boundaries and lazy manual dependency injection (`AppGraph`).
- Switched release packaging from four ABI-split APKs to a single universal APK after eliminating `libandroidx.graphics.path.so`.
- Fixed Accessibility Service status detection to parse colon-separated `ComponentName` entries (handling both full and OEM short component names without substring false positives).
- Removed release `Log.d`/`Log.i` logging from `PowerMenuBlockerService` and eliminated the white startup flash via a dark matte window theme.

### Added
- Automated characterization, unit, Robolectric, and `ArchitectureBoundaryTest` test suite plus R8 release smoke test script (`scripts/verify_release_smoke.sh`).
- Spotless (`ktlint`), Detekt, and zero-warning Android Lint (`warningsAsErrors = true`) gates.
- Debug-only `StrictMode` thread and VM verification in `LockedSecureApp`.
- Hardened CI (`.github/workflows/ci.yml`) and release pipeline (`.github/workflows/release.yml`) with SHA-pinned actions, Gradle wrapper validation, deterministic SemVer `versionCode`, `apksigner`/size/version verification, CycloneDX SBOM, SLSA build provenance attestation, `SHA256SUMS.txt`, idempotent draft-then-publish releases, dry-run support, Dependabot, and `CODEOWNERS`.
- Complete engineering documentation (`docs/ARCHITECTURE.md`, `docs/DEPENDENCIES.md`, `docs/HOW_TO.md`, `docs/RELEASING.md`, `docs/REPO_SETTINGS.md`, `docs/adr/`, and package-level READMEs).

## [1.0.0] - 2026-06-20

### Added
- Initial project setup with Kotlin + Jetpack Compose
- Power menu blocking via Accessibility Service
- Device Admin receiver for uninstall protection
- Single-screen dashboard with protection status
- Split APK build configuration (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`)
- GitHub Actions CI/CD pipeline for automated release builds
- Dark theme with matte finish palette
