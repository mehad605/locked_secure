<p align="center">
  <img src="logo.svg" width="128" height="128" alt="LockedSecure Shield & Padlock Icon" />
</p>

<h1 align="center">LockedSecure</h1>

<p align="center">
  <strong>Don't let a thief power off, disconnect, or silence your locked phone.</strong><br />
  An ultra-lightweight (~80 KiB), 100% offline anti-theft lock-screen shield for Android.
</p>

<p align="center">
  <a href="https://github.com/mehad605/locked_secure/releases/latest">
    <img src="https://img.shields.io/github/v/release/mehad605/locked_secure?style=flat-square&color=10B981&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/mehad605/locked_secure/actions/workflows/ci.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/mehad605/locked_secure/ci.yml?branch=main&style=flat-square&label=CI" alt="CI Status" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024%2B)-1F2937?style=flat-square" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/APK-~80%20KiB%20Universal-1F2937?style=flat-square" alt="APK Size" />
  <img src="https://img.shields.io/badge/Internet-Zero%20Permissions-10B981?style=flat-square" alt="Zero Internet Permissions" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-1F2937?style=flat-square" alt="MIT License" />
  </a>
</p>

<p align="center">
  <a href="https://github.com/mehad605/locked_secure/releases/latest"><strong>Download Latest APK</strong></a> ·
  <a href="#why-lockedsecure">Why It Exists</a> ·
  <a href="#key-features">Features</a> ·
  <a href="#2-minute-setup">Setup</a> ·
  <a href="#real-world-threat-model--hardening">Threat Model</a> ·
  <a href="#privacy--permissions">Privacy</a> ·
  <a href="docs/DEVELOPERS.md">For Developers</a>
</p>

---

## Why LockedSecure

If you drop your phone — or someone steals it — **their first three moves are predictable:**

1. **Hold the power button** to shut it down before you can call or locate it.
2. **Pull down Quick Settings** (full swipe or half-pulling a notification) to toggle Airplane Mode, Wi-Fi, Mobile Data, or Silent.
3. **Hold Volume Down** so you can't hear it ring when you call it from a few feet away.

**LockedSecure** closes all three software loopholes while your screen is locked — and gets completely out of your way the instant you unlock your phone.

---

## Interface

<p align="center">
  <img src="docs/assets/dashboard-showcase.png" width="100%" alt="LockedSecure Dashboard — Shield Offline vs Shield Active" />
</p>

One matte-dark dashboard. Clear protection status, optional lock-screen guard toggles, zero clutter, zero accounts, and zero ads.

---

## Key Features

<p align="center">
  <img src="docs/assets/how-it-works.png" width="100%" alt="How LockedSecure protects your locked Android device" />
</p>

| Protection Layer | Default | How It Works While Locked |
| --- | --- | --- |
| **Power Menu Blocker** | Always On *(when service enabled)* | Detects system power / shutdown dialogs across AOSP, Realme UI / ColorOS, MIUI / HyperOS, Infinix XOS, and Samsung One UI and dismisses them immediately while locked. |
| **Lock-Screen Tray Guard** | Optional (`Off` / `Shield Toggles` / `Block Tray`) | • **`Off`**: Power menu blocking only; notification tray is untouched.<br />• **`Shield Toggles`**: Arms the frosted toggle shield at **0 ms** *before* opening the tray on top-edge pulls (and guards notification-drag half-pulls) while keeping notifications readable.<br />• **`Block Tray`**: Blocks top status-bar pulls outright at 0 ms and immediately collapses notification-drag half-pulls. |
| **Lock-Screen Volume Floor** | Optional (`On` · `70%` default, configurable `10%–100%`) | Keeps Ring, Notification, and Media volume at or above your chosen floor percentage — or at your exact **pre-lock level** if it was already lower (e.g., 70% floor: 85% → min 70%, 65% → min 65%). Raising volume up to 100% is always allowed; active voice/VoIP calls and alarms are exempted. |
| **Start on Boot (Direct Boot)** | Optional (`On` by default) | When **On**, `android:directBootAware="true"` activates protection immediately on the encrypted lock screen after a forced reboot — *before* the first unlock. When **Off**, protection stays paused after a reboot until you open LockedSecure. |
| **Uninstall & Safe Mode Resistance** | Device Admin *(+ optional Device Owner)* | Device Administrator blocks casual uninstallation; optional Device Owner mode blocks `adb uninstall` and enforces `DISALLOW_SAFE_BOOT`. |

### Lightweight by Design
- **~80 KiB universal signed APK** — pure Kotlin + Android platform APIs, zero third-party runtime UI/analytics SDKs.
- **Zero idle background jobs or alarms** — all lock-screen guards detach completely on unlock and screen-off.
- **Zero interference with unlock & emergency UI** — PIN/pattern/password pads, biometric prompts, emergency dialers, and active phone calls automatically detach overlays.

---

## Adaptive Icon

Clean **Shield + Padlock** mark supporting light themes, dark themes, custom launcher masks, and **Android 13+ Material You themed icons**:

<p align="center">
  <img src="docs/assets/icon-adaptive.png" width="100%" alt="LockedSecure adaptive icon across Light, Dark, and Material You themes" />
</p>

---

## 2-Minute Setup

### 1. Download & Verify
Download `locked-secure-*-universal.apk` from the **[Latest GitHub Release](https://github.com/mehad605/locked_secure/releases/latest)** (supports **Android 7.0+ / API 24+** on all CPU architectures):

```bash
# Optional: verify SHA-256 integrity before installing
sha256sum -c SHA256SUMS.txt
```

Install directly on your phone (or via `adb install -r locked-secure-*-universal.apk`). Newer signed releases upgrade cleanly in place without resetting your permissions.

### 2. Enable Protection
1. Open **LockedSecure**.
2. Tap **Enable Power Blocker** and turn on **LockedSecure** in Android Accessibility settings.
3. Return to the app and tap **Enable Admin Protection** to activate Device Administrator.
4. *(Optional)* Customize **Lock-Screen Guards** (**Off** / **Shield Toggles** / **Block Tray** + your **Volume Floor %** slider) and **Startup** (**Start on Boot**).

When both status rows turn emerald green (**Shield Active**), you're protected.

> **Android 13+ sideload note:** If the Accessibility toggle is greyed out ("Restricted setting"), open **Settings → Apps → LockedSecure → ⋮ (top right) → Allow restricted settings**, then enable Power Blocker.

### 3. OEM Background Reliability (Realme UI, Xiaomi MIUI/HyperOS, Infinix XOS, Samsung)
Aggressive OEM battery managers can stop Accessibility Services after long idle periods. For maximum reliability:
- Set **Settings → Apps → LockedSecure → Battery** to **Unrestricted** / **Allow background activity**.
- Lock **LockedSecure** in your Recents switcher if your device supports app locking.

### Optional: Maximum Hardening (Device Owner via ADB)
To block `adb uninstall` and Android Safe Mode (`DISALLOW_SAFE_BOOT`) on a freshly provisioned device:

```bash
adb shell dpm set-device-owner com.example.lockedsecure/.AdminReceiver
```

---

## Real-World Threat Model & Hardening

No honest security tool claims to defeat physical hardware limits. Here is every real-world attack vector, what LockedSecure stops, and what requires OS or hardware measures:

| Attack Vector | Status | Details & Extra Hardening |
| --- | --- | --- |
| **Long-press Power → Shut Down / Restart** | **Blocked by LockedSecure** | Dismissed automatically whenever the keyguard is locked. |
| **Shut down right after force-reboot (before first unlock)** | **Blocked by LockedSecure** | Direct-Boot-aware service starts before first PIN entry. |
| **Full or half-pulled Quick Settings** (Wi-Fi, Mobile Data, Airplane Mode, Silent) | **Blocked by LockedSecure + OS Setting** | Enable **Shield Toggles** (keeps notifications readable) or **Block Tray**. For defense-in-depth, also turn off lock-screen Quick Settings in Android Settings where supported. |
| **Holding Volume Down or dragging volume slider to mute phone** | **Blocked by LockedSecure** | Enforces the 70% (or pre-lock) floor on Ring, Notification, and Media while locked, including while an incoming call is ringing. |
| **Uninstalling LockedSecure** | **Blocked by Device Admin** | Keep **Admin Protection** enabled (or Device Owner to block `adb uninstall`). |
| **Booting into Android Safe Mode** | **Blocked in Device Owner mode** | Enforces `DISALLOW_SAFE_BOOT` automatically when provisioned as Device Owner. |
| **OEM battery killer stopping the service** | **Configurable in OS Settings** | Set Battery to **Unrestricted** and lock in Recents. |
| **Hardware PMIC force-reboot** (holding Power 10–15s) | **Hardware limit** | Handled below Android in hardware; Direct Boot re-arms protection immediately upon reboot to the lock screen. |
| **SIM ejection, battery removal, or Faraday bag** | **Physical limit** | Use an **eSIM** and enable a **SIM PIN** where supported. |

---

## Privacy & Permissions

LockedSecure is **100% offline** and declares **zero network permissions** — verified automatically in CI (`ManifestContractTest`):

| Permission / Capability | Purpose | Scope |
| --- | --- | --- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | **Not requested** | App has zero network capability and zero telemetry. |
| `BIND_ACCESSIBILITY_SERVICE` (`canRetrieveWindowContent="true"`) | Detect lock-screen power dialogs and locate `com.android.systemui` Quick Settings bounds for the optional Shield/Block Tray modes. | Only inspects `com.android.systemui` strictly while locked; never inspects user apps, passwords, or messages. |
| `canRequestFilterKeyEvents="true"` | Intercept hardware `KEYCODE_VOLUME_DOWN` at 0 ms when the lock-screen volume floor is reached. | Strictly while locked and enabled; bypassed during active calls and when unlocked. |
| `BIND_DEVICE_ADMIN` | Prevent casual uninstallation of LockedSecure. | No remote wipe or invasive MDM policies are triggered. |
| `ACCESS_NOTIFICATION_POLICY` *(optional)* | Allows restoring `Normal` ringer mode if the device enters full DND `Silent` mode while locked (recovering from `Vibrate` requires no extra permission). | Optional; gracefully skipped if not granted. |

---

## Releases & Supply-Chain Security

Every release published on **[GitHub Releases](https://github.com/mehad605/locked_secure/releases)** is built reproducibly from an annotated SemVer tag (`vMAJOR.MINOR.PATCH`) via [`.github/workflows/release.yml`](.github/workflows/release.yml) and includes:

- Signed universal APK verified with `apksigner verify` and an automated `<= 150 KiB` size gate
- Structured release notes generated directly from [`CHANGELOG.md`](CHANGELOG.md)
- **CycloneDX SBOM** (`sbom.cdx.json`)
- **SHA-256 checksums** (`SHA256SUMS.txt`)
- **Sigstore / SLSA build provenance attestation**

---

## Documentation & Contributing

- **[Developer Guide](docs/DEVELOPERS.md)** — build setup, Clean Architecture overview, and verification commands
- **[Architecture](docs/ARCHITECTURE.md)** — module boundaries and design invariants
- **[Changelog](CHANGELOG.md)** — version history and release highlights
- **[Releasing Guide](docs/RELEASING.md)** — SemVer tagging, signing, dry-runs, and automated release notes
- **[Contributing](CONTRIBUTING.md)** — coding standards (`Spotless`, `Detekt`, `Lint`, unit tests)

---

## License

Distributed under the MIT License. See [LICENSE](LICENSE) for details.
