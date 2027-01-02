#!/usr/bin/env bash
# Publishes a release: tests, builds and signs on this computer with the k1pp kit's
# release.sh, pushes full-editor, fast-forwards master (which serves the web page),
# tags the version in app/build.gradle, uploads the APK to a GitHub release and
# writes the F-Droid recipe. The signing key and its password never leave this computer.
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
REPO=k1monfared/imgedt
RELEASE="${K1PP:-$HOME/public/k1pp}/scripts/release.sh"
VERSION=$(sed -n 's/.*versionName "\(.*\)"/\1/p' app/build.gradle)
CODE=$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' app/build.gradle)
FINGERPRINT=$(sed -n 's/^EXPECTED_SHA256=//p' k1pp.app.env)
TAG="v$VERSION"

[ -f "$RELEASE" ] || { echo "No release.sh at $RELEASE. Set K1PP to the kit's folder."; exit 1; }
[ "$(git branch --show-current)" = full-editor ] || { echo "Switch to full-editor first."; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit or set aside your changes first."; exit 1; }
git fetch origin
# The text reader is built from the source in this submodule, as F-Droid builds it.
git submodule update --init --recursive
git merge-base --is-ancestor origin/master HEAD || { echo "master has commits that full-editor lacks. Merge them first."; exit 1; }

if gh release view "$TAG" -R "$REPO" >/dev/null 2>&1; then
    echo "$TAG is already released, only finishing the F-Droid recipe."
else
    if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
        echo "Tag $TAG exists without a release. Remove it (git tag -d $TAG, and on GitHub) and run again."
        exit 1
    fi
    ./gradlew -q testDebugUnitTest
    bash "$RELEASE" --dry-run   # key check, build and signature check before anything is pushed
    git push origin full-editor
    git push origin full-editor:master
    bash "$RELEASE" --publish
fi

COMMIT=$(git rev-parse "$TAG^{commit}")
mkdir -p fdroid
cat > fdroid/com.imgedt.app.yml <<YML
Categories:
  - Gallery
  - Graphics
License: GPL-3.0-only
AuthorName: k1monfared
WebSite: https://k1monfared.com/imgedt/
SourceCode: https://github.com/$REPO
IssueTracker: https://github.com/$REPO/issues
Changelog: https://github.com/$REPO/blob/HEAD/CHANGELOG.md
Donate: https://k1monfared.com/sponsor.html

AutoName: ImgEdt

RepoType: git
Repo: https://github.com/$REPO.git
Binaries: https://github.com/$REPO/releases/download/v%v/ImgEdt-v%v.apk

Builds:
  - versionName: $VERSION
    versionCode: $CODE
    commit: $COMMIT
    subdir: app
    submodules: true
    gradle:
      - yes
    ndk: r27c
    scandelete:
      - third_party/tesseract4android/gradle/wrapper/gradle-wrapper.jar
      - third_party/tesseract4android/tesseract4android/src/main/cpp/leptonica/src/prog/fuzzing

AllowedAPKSigningKeys: $FINGERPRINT

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+\$
CurrentVersion: $VERSION
CurrentVersionCode: $CODE
YML
git add fdroid/com.imgedt.app.yml
git diff --cached --quiet || git commit -m "F-Droid recipe for $VERSION"
git push origin full-editor
git push origin full-editor:master

gh repo edit "$REPO" --description "Photo editor and gallery for Android with full undo history. No ads, no tracking."

echo
echo "Done: https://github.com/$REPO/releases/latest"
