#!/usr/bin/env bash
# Generates structured GitHub Release notes from CHANGELOG.md, APK metadata, and SHA256SUMS.txt.
set -euo pipefail

RELEASE_TAG="${1:?Usage: generate_release_notes.sh <tag> <apk-path> <sha256sums-path> <output-md> [repo-slug]}"
APK_PATH="${2:?Missing APK path}"
SHA256SUMS_PATH="${3:?Missing SHA256SUMS.txt path}"
OUTPUT_PATH="${4:?Missing output markdown path}"
REPO_SLUG="${5:-${GITHUB_REPOSITORY:-mehad605/locked_secure}}"

VERSION="${RELEASE_TAG#v}"
APK_NAME="$(basename "$APK_PATH")"
APK_BYTES="$(wc -c < "$APK_PATH" | tr -d ' ')"
APK_KB="$(awk -v b="$APK_BYTES" 'BEGIN { printf "%.1f KiB", b / 1024 }')"

PREV_TAG="$(git tag --list 'v[0-9]*.[0-9]*.[0-9]*' --sort=-v:refname | awk -v cur="$RELEASE_TAG" 'found { print; exit } $0 == cur { found = 1 }')"
if [ -z "$PREV_TAG" ]; then
  PREV_TAG="$(git tag --list 'v[0-9]*.[0-9]*.[0-9]*' --sort=-v:refname | awk -v cur="$RELEASE_TAG" '$0 != cur { print; exit }')"
fi

CHANGELOG_BODY=""
if [ -f "CHANGELOG.md" ]; then
  CHANGELOG_BODY="$(
    awk -v ver="$VERSION" '
      $0 ~ "^## \\[" ver "\\]" { in_section = 1; next }
      in_section && /^## \[/ { exit }
      in_section { print }
    ' CHANGELOG.md | sed \
      -e 's/^### Added$/### ✨ New Features/' \
      -e 's/^### Fixed$/### 🐛 Bug Fixes/' \
      -e 's/^### Changed$/### 🔧 Improvements \& Changes/' \
      -e 's/^### Security$/### 🔒 Security \& Privacy/' \
      -e 's/^### Removed$/### 🧹 Removed/'
  )"
fi

if [ -z "$(printf '%s' "$CHANGELOG_BODY" | tr -d '[:space:]')" ]; then
  RANGE="${PREV_TAG:+${PREV_TAG}..}${RELEASE_TAG}"
  COMMITS="$(git log --no-merges --pretty=format:'- %s (%h)' "$RANGE" 2>/dev/null || true)"
  CHANGELOG_BODY="### 📋 Changes"$'\n\n'"${COMMITS:-- Release ${RELEASE_TAG}}"
fi

SHA_CONTENT="$(cat "$SHA256SUMS_PATH")"

{
  printf '## 🛡️ LockedSecure %s\n\n' "$RELEASE_TAG"
  printf 'Ultra-lightweight, 100%% offline anti-theft shield for Android (**%s** universal signed APK · Android 7.0+ / API 24+).\n\n' "$APK_KB"
  printf '%s\n\n' "$CHANGELOG_BODY"
  printf -- '---\n\n'
  printf '### 📦 Download & Verification\n\n'
  printf '| Artifact | Details |\n'
  printf '| --- | --- |\n'
  printf '| **`%s`** | Signed universal APK (`%s` / `%s` bytes) · Android 7.0+ (all ABIs) |\n' "$APK_NAME" "$APK_KB" "$APK_BYTES"
  printf '| **`sbom.cdx.json`** | CycloneDX Software Bill of Materials |\n'
  printf '| **`SHA256SUMS.txt`** | SHA-256 verification checksums |\n\n'
  printf '**Upgrading:** Installs directly over any previous signed LockedSecure release without losing your Accessibility or Device Admin settings.\n\n'
  printf '<details>\n<summary>SHA-256 Checksums & Verification Command</summary>\n\n'
  printf '```text\n%s\n```\n\n' "$SHA_CONTENT"
  printf 'Verify locally before installing:\n\n'
  printf '```bash\nsha256sum -c SHA256SUMS.txt\n```\n'
  printf '</details>\n'
  if [ -n "$PREV_TAG" ]; then
    printf '\n**Full Changelog:** https://github.com/%s/compare/%s...%s\n' "$REPO_SLUG" "$PREV_TAG" "$RELEASE_TAG"
  fi
} > "$OUTPUT_PATH"

echo "==> Generated release notes at $OUTPUT_PATH"
