# LockedSecure — Developer & Technical Guide

This document is for contributors and engineers who want to understand how LockedSecure is built, build it from source, run the full verification suite, or extend the app. For end-user installation and security guidance, see [README.md](../README.md).

---

## 1. Engineering Philosophy & Footprint

LockedSecure is engineered to be virtually invisible on resource-constrained Android devices (originally benchmarked for 4 GB RAM / Helio G85 / Android 11 OEM hardware, supporting `minSdk = 24` through `targetSdk = 36`):

- **Zero third-party runtime dependencies:** Built purely on Android framework APIs (`android.app.Activity`, `AccessibilityService`, `DeviceAdminReceiver`, standard Views, `Canvas`/`Path`, `WindowInsets`, `GradientDrawable`/`RippleDrawable`). No Jetpack Compose, Material 3, AndroidX, or `androidx.startup` ContentProviders ship in the release APK.
- **~59 KB universal signed APK:** With zero native `.so` libraries, a single bytecode-only APK (`classes.dex` = `12.7 KB` compressed, `46` classes, `111` methods) runs identically on `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`.
- **Event-driven runtime:** Zero background services beyond the OS-bound `AccessibilityService`, zero scheduled jobs, zero alarms, zero wake locks, and zero release `Log.*` calls.

See [docs/RESULTS.md](RESULTS.md) for verified before/after size, RAM, CPU, and startup benchmarks, and [docs/DEPENDENCIES.md](DEPENDENCIES.md) for the complete byte-by-byte APK breakdown.

---

## 2. Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin (JVM 17 toolchain) |
| UI Toolkit | Pure Android Framework Views (`minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`) |
| Architecture | Package-by-feature Clean Architecture (`ui` → `domain` ← `data`) + manual lazy DI (`AppGraph`) |
| Build System | Gradle `9.9.2` (SHA-256 verified wrapper) + AGP `9.5.3` + R8 full mode |
| Formatting & Static Analysis | Spotless (`8.12.0` + `ktlint 1.5.0`), Detekt (`1.23.8`), Android Lint (`warningsAsErrors = true`) |
| Testing | JUnit 4, Robolectric `4.18.1`, `ArchitectureBoundaryTest`, R8 release smoke script |
| CI/CD | GitHub Actions with SHA-pinned actions, Gradle wrapper validation, CycloneDX SBOM, SLSA provenance, SHA-256 checksums |

---

## 3. Prerequisites

- **JDK 17** (Eclipse Temurin recommended; Gradle Foojay toolchain resolver is configured)
- **Android SDK** with `platforms;android-36` and `build-tools;36.0.0`
- **Gradle Wrapper** (`./gradlew`, included and verified)

---

## 4. Build, Format, Test & Verify

### Debug build
```bash
./gradlew assembleDebug
```

### Full verification suite (same checks enforced by CI)
```bash
./gradlew spotlessCheck detekt lint test assembleRelease
```

### Auto-format Kotlin & Gradle scripts
```bash
./gradlew spotlessApply
```

### Signed local release build
Create `app/keystore.properties` (git-ignored; see [.env.example](../.env.example) for the CI environment-variable alternative):

```properties
storeFile=../release-key.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

Then build and verify:

```bash
./gradlew assembleRelease
bash scripts/verify_release_apk.sh app/build/outputs/apk/release/app-release.apk 1.0.0 1 153600
```

### On-device / emulator R8 release smoke test
```bash
bash scripts/verify_release_smoke.sh app/build/outputs/apk/release/app-release.apk
```

---

## 5. Architecture & Deep-Dive Docs

| Document | What It Covers |
|---|---|
| [docs/ARCHITECTURE.md](ARCHITECTURE.md) | Package diagram, layer rules (`ui` → `domain` ← `data`), core data flows, automated boundary checks |
| [docs/HOW_TO.md](HOW_TO.md) | Tested step-by-step recipes: add a feature, add a screen, add a setting, swap a data layer, add a dependency |
| [docs/DEPENDENCIES.md](DEPENDENCIES.md) | Justification for every dependency and full per-component APK byte breakdown |
| [docs/adr/](adr/) | Architecture Decision Records (native Views vs. Compose, manual DI, deterministic release security) |
| [docs/RELEASING.md](RELEASING.md) | SemVer tag-derived versioning, CI dry runs, key rotation, and rollback procedures |
| [docs/REPO_SETTINGS.md](REPO_SETTINGS.md) | GitHub repository protection, environment, and supply-chain security checklist |
| [CONTRIBUTING.md](../CONTRIBUTING.md) | Branching, commit conventions, style guidelines, and PR checklist |
