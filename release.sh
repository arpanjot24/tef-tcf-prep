#!/usr/bin/env bash
# Publish a new version: ./release.sh 1.1 "What changed"
# Bumps the version, runs the tests, builds a signed APK, pushes to GitHub
# and creates a GitHub release. Installed apps show an update popup for it.
set -euo pipefail
cd "$(dirname "$0")"
VERSION="${1:?usage: ./release.sh <version, e.g. 1.1> \"release notes\"}"
NOTES="${2:-New version}"
export JAVA_HOME="${JAVA_HOME:-C:/Users/hp/android-build-tools/jdk/jdk-17.0.21+9}"

CODE=$(grep -oP 'versionCode = \K[0-9]+' app/build.gradle.kts)
CODE=$((CODE + 1))
sed -i -E "s/versionCode = [0-9]+/versionCode = $CODE/; s/versionName = \"[^\"]+\"/versionName = \"$VERSION\"/" app/build.gradle.kts

./gradlew testDebugUnitTest assembleRelease --console=plain -q
APK="tef-tcf-prep-v$VERSION.apk"
cp app/build/outputs/apk/release/app-release.apk "$APK"

git add -A
git commit -m "Release v$VERSION" -m "$NOTES"
git push
gh release create "v$VERSION" "$APK" --title "v$VERSION" --notes "$NOTES"
rm "$APK"
echo "Published v$VERSION (versionCode $CODE)"
