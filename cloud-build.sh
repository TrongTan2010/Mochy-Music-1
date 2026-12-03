#!/bin/bash
# Build the debug APK on GitHub Actions (for devices without a local JDK / Android SDK, e.g. Termux).
# Usage: ./cloud-build.sh [commit message]
set -e
cd "$(dirname "$0")"

REMOTE="myfork"
REPO="TrongTan2010/Mochy-Music-1"
BRANCH="main"
OUT_APK="$PWD/Mochy-AppleMusic-Dock-debug.apk"
MSG="${1:-Apple Music redesign: lyrics + options sheet}"

if ! git diff --quiet || ! git diff --cached --quiet; then
    git add -A app/src
    git commit -q -m "$MSG"
fi
git push -q "$REMOTE" "$BRANCH"
SHA=$(git rev-parse HEAD)
# forks don't run workflows on push, so start it by hand
gh workflow run build.yml -R "$REPO" --ref "$BRANCH"
echo "Pushed $SHA, waiting for the CI run..."

RUN_ID=""
for _ in $(seq 1 30); do
    RUN_ID=$(gh run list -R "$REPO" --workflow build.yml --json databaseId,headSha -q ".[] | select(.headSha==\"$SHA\") | .databaseId" 2>/dev/null | head -1 || true)
    [ -n "$RUN_ID" ] && break
    sleep 5
done
[ -z "$RUN_ID" ] && { echo "No CI run found for $SHA"; exit 1; }
echo "Run: https://github.com/$REPO/actions/runs/$RUN_ID"

if ! gh run watch "$RUN_ID" -R "$REPO" --exit-status --interval 30 >/dev/null; then
    echo "===== BUILD FAILED ====="
    gh run view "$RUN_ID" -R "$REPO" --log-failed | grep -E "^.*(e: |error:|FAILURE|What went wrong)" -A3 | head -120
    exit 1
fi

TMP="${TMPDIR:-/data/user/0/ai.antigem/files/usr/tmp}/mochy-apk-$RUN_ID"
rm -rf "$TMP" && mkdir -p "$TMP"
gh run download "$RUN_ID" -R "$REPO" -D "$TMP"
APK=$(find "$TMP" -name "*.apk" | head -1)
cp "$APK" "$OUT_APK"
cp "$APK" /sdcard/Download/Mochy-AppleMusic-Dock-debug.apk 2>/dev/null || true
echo "APK: $OUT_APK"
