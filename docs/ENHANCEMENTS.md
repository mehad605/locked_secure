# Approved Post-Parity Enhancements (`v2.1.0`)

All enhancements below were approved by the user after `v2.0.0` reached 100% parity and 10/10 across all scorecard sectors.

| # | Enhancement | Why | Cost to Size / RAM / CPU | Test That Proves It |
|---:|---|---|---|---|
| 1 | **Direct Boot (`android:directBootAware="true"`)** on `PowerMenuBlockerService` | Closes the post-force-reboot Before-First-Unlock (BFU) loophole so Android binds the blocker immediately on boot before PIN entry. | `0 B` DEX / `+0 KB` RAM / `0%` idle CPU | `ManifestContractTest.manifestComponentsAndPermissionsMatchContract` |
| 2 | **Device Owner Safe Mode block (`UserManager.DISALLOW_SAFE_BOOT`)** | Closes the Safe Mode reboot loophole (which disables third-party Accessibility Services) when provisioned as Device Owner. | `< 150 B` DEX / `0 KB` RAM / `0%` CPU | `AdminReceiverCharacterizationTest`, `UninstallProtectionUseCaseTest` |
| 3 | **Lock-screen Quick Settings / Control Center dismissal** (`QuickSettingsDetector` + `GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE` on API 31+ / `GLOBAL_ACTION_BACK` on API 24–30) | Closes the Airplane Mode / Wi-Fi / Mobile Data lock-screen toggle loophole while preserving `canRetrieveWindowContent="false"` and explicitly excluding Keyguard/Bouncer/Biometric/InCall windows. | `< 800 B` DEX / `0 KB` RAM / `0%` idle CPU (strictly event-driven, lazy `KeyguardManager` check) | `PowerMenuBlockerCharacterizationTest`, `PowerMenuActionPolicyTest` |
