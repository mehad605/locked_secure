<p align="center">
  <img src="logo.svg" width="132" height="132" alt="LockedSecure Shield & Padlock Icon" />
</p>

<h1 align="center">LockedSecure</h1>

<p align="center">
  <strong>Don't let a thief power off your locked phone.</strong><br />
  An ultra-lightweight (~59 KB), 100% offline anti-theft shield for Android.
</p>

<p align="center">
  <a href="https://github.com/mehad605/locked_secure/releases/latest"><strong>Download Latest APK</strong></a> •
  <a href="#why-i-built-this">Why It Exists</a> •
  <a href="#how-it-works">How It Works</a> •
  <a href="#2-minute-setup">Setup</a> •
  <a href="#real-world-loopholes--how-to-close-them">Loopholes &amp; Hardening</a> •
  <a href="docs/DEVELOPERS.md">For Developers</a>
</p>

---

## Why I Built This

If you drop your phone — or someone steals it — **the very first thing a thief does is try to shut it down.**

Once the phone is off, you can't call it to hear it ring even if they're standing a few feet away, and you can't locate it with Find My Device. You lose the most critical minutes for getting it back.

**LockedSecure** was created around one simple idea: **block that first move.** When your screen is locked, holding the power button should not give anyone an easy way to power off your device. You stay reachable, your phone stays online, and anyone holding it has to work much harder than tapping *Shut down*.

---

## See It in Action

<p align="center">
  <img src="docs/assets/dashboard-showcase.png" width="100%" alt="LockedSecure Dashboard — Shield Offline vs Shield Active" />
</p>

One clean matte-dark screen. Two clear status indicators. No menus, no clutter, no accounts, and no ads.

---

## How It Works

<p align="center">
  <img src="docs/assets/how-it-works.png" width="100%" alt="How LockedSecure intercepts the power menu while your screen is locked" />
</p>

- **Blocks the power menu & optional 0 ms Lock-Screen Tray Guard** — As soon as the system power dialog opens while your lock screen is active, LockedSecure dismisses it automatically. Optionally, enable the **Lock-Screen Guards** on the dashboard: **Off** *(default — power menu only)*, **Shield Toggles** *(0 ms protection for both full status-bar pulls and notification-drag half-pulls while keeping notifications readable)*, or **Block Tray** *(blocks both full and half-pulled trays while locked)*.
- **Lock-Screen 70% / Pre-Lock Volume Floor** — Prevents anyone from silencing your locked phone: volume cannot drop below **70%** (or below whatever pre-lock level you set if already under 70%, e.g., 65% → min 65%, 30% → min 30%) while locked, while still allowing volume increases up to 100% and exempting active calls and alarms. When your phone is **unlocked**, everything works completely normally.
- **Protects immediately after a reboot (Direct Boot)** — Marked `directBootAware="true"`, so even if a thief forces a hardware reboot, LockedSecure starts automatically on the encrypted lock screen *before* your PIN is entered once.
- **Resists uninstallation & Safe Mode bypass** — Activating Device Administrator blocks casual uninstallation, and optional Device Owner mode blocks both `adb uninstall` and Safe Mode reboot (`DISALLOW_SAFE_BOOT`).
- **Practically invisible on your phone** — Built without heavy UI frameworks or background polling. The entire signed universal APK is **~70 KB**, uses **0% idle CPU**, schedules **zero background jobs or alarms**, and runs strictly on system window events.
- **100% Offline & Private** — Requests **zero internet permissions**, inspects `com.android.systemui` layout bounds strictly while locked to auto-fit the Quick-Toggle Shield (never inspecting user apps), and collects zero analytics or personal data.

---

## Adaptive Icon for Any Theme

Designed around a clean **Shield + Padlock** mark that adapts cleanly to light themes, dark themes, custom launcher shapes, and **Android 13+ Material You themed icons**:

<p align="center">
  <img src="docs/assets/icon-adaptive.png" width="100%" alt="LockedSecure adaptive icon across Light, Dark, and Material You themes" />
</p>

---

## 2-Minute Setup

### 1. Download & Install
Grab the latest universal APK from the **[Releases page](https://github.com/mehad605/locked_secure/releases/latest)** (works on **Android 7.0+ / API 24+** across all CPU architectures — no need to guess arm64 vs. armv7):

```bash
# Optional: verify checksum before installing
sha256sum -c SHA256SUMS.txt
```

Tap the downloaded `locked-secure-*-universal.apk` on your phone (or install via `adb install`).

### 2. Activate Both Shields
1. Open **LockedSecure**.
2. Tap **Enable Power Blocker** and turn on **LockedSecure** under Android Accessibility settings.
3. Return to the app and tap **Enable Admin Protection** to activate Device Administrator.

When both rows turn emerald green and read **Shield Active**, you're protected.

> **Android 13+ sideload tip:** If the Accessibility toggle appears greyed out ("Restricted setting"), go to **Settings → Apps → LockedSecure → ⋮ (top-right menu) → Allow restricted settings**, then return and enable Power Blocker.

### 3. Keep It Alive on Aggressive OEM Phones (Realme UI, Xiaomi, Samsung, Oppo)
Some Android skins aggressively kill background Accessibility Services to save battery. For maximum reliability:
- Open **Settings → Apps → LockedSecure → Battery** and choose **Unrestricted** (or **Allow background activity**).
- Lock **LockedSecure** in your Recents screen if your ROM supports app locking.

### Optional: Maximum Uninstall Protection (Device Owner via ADB)
For power users who want to block even `adb uninstall` (requires a freshly provisioned device or no accounts temporarily):

```bash
adb shell dpm set-device-owner com.example.lockedsecure/.AdminReceiver
```

---

## Real-World Loopholes & How to Close Them

No honest security tool claims to be unbreakable. A determined thief has a few other tricks beyond tapping *Power off* — here is every real-world loophole, which ones **you can close right now**, and where physical hardware limits begin:

| Loophole a Thief Might Try | Status | How to Close or Mitigate It |
|---|---|---|
| **Holding Power & tapping Shut Down / Restart** | **Blocked by LockedSecure** | Automatic whenever your screen is locked. |
| **Powering off right after a force-reboot (before first unlock)** | **Blocked by LockedSecure (`v2.1+`)** | `PowerMenuBlockerService` is Direct-Boot aware (`android:directBootAware="true"`), so it starts automatically even before your PIN is entered after a reboot. |
| **Swiping down Quick Settings on the lock screen** (Airplane Mode, Wi-Fi, Mobile Data, Quick Settings power tile) | **Blocked by LockedSecure (`v2.1+`) + OS Setting** | LockedSecure automatically collapses expanded Quick Settings / Control Center panels while locked. For belt-and-suspenders protection, also disable lock-screen Quick Settings in Android Settings (**Settings → Notification & status bar → Lock screen → turn OFF "Swipe down on lock screen"**). |
| **Uninstalling LockedSecure** | **Blocked by Device Admin** | Keep **Admin Protection** enabled (and optionally provision Device Owner mode to block `adb uninstall`). |
| **Booting into Android Safe Mode** (holding Volume Down during reboot disables third-party Accessibility Services) | **Blocked in Device Owner mode (`v2.1+`)** | Provisioning LockedSecure as Device Owner automatically enforces `DISALLOW_SAFE_BOOT`. Without Device Owner, standard Android apps cannot block Safe Mode. |
| **OEM battery saver killing the blocker** | **Closeable in Android Settings** | Set LockedSecure's battery usage to **Unrestricted / Don't optimize** and lock it in Recents. |
| **Long-press hardware force reboot** (holding Power 10–15s or Power + Volume Down) | **Hardware limit** | Handled below Android in the power-management chip (PMIC) — **no Android app can intercept it**. On most modern phones this triggers a **reboot** rather than permanent power-off, and with Direct Boot enabled LockedSecure resumes protection as soon as the phone boots back to the lock screen. |
| **Ejecting the physical SIM card** | **Physical limit** | Use an **eSIM** where supported and enable a **SIM PIN** so the SIM can't be abused or swapped freely. |
| **Removing the battery, draining it, or using a Faraday bag** | **Physical limit** | Impossible for any software to prevent — if someone removes the battery or blocks all radio signals, no app can stop that. LockedSecure eliminates every software-preventable shutdown so you keep those crucial first minutes to call and locate your device. |

---

## Privacy Guarantee

- **Zero internet permission** (`INTERNET`, `ACCESS_NETWORK_STATE`, and `ACCESS_WIFI_STATE` are not declared — enforced automatically in tests).
- **Zero window content access** (`canRetrieveWindowContent="false"` — LockedSecure never reads passwords, messages, or screen text; it only sees the window class name when a system dialog opens).
- **Zero trackers, telemetry, or third-party SDKs.**

---

## For Developers

Want to build from source, inspect the zero-dependency Clean Architecture, run the automated test/lint/Detekt/Spotless suite, or contribute?

See the dedicated **[Developer & Technical Guide (`docs/DEVELOPERS.md`)](docs/DEVELOPERS.md)** — along with [Architecture](docs/ARCHITECTURE.md), [How-To Recipes](docs/HOW_TO.md), [Dependencies & Size Breakdown](docs/DEPENDENCIES.md), [Releasing](docs/RELEASING.md), and [Contributing](CONTRIBUTING.md).

---

## License

Distributed under the MIT License. See [LICENSE](LICENSE) for details.
