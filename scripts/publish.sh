#!/usr/bin/env bash
# Publishes a release: pushes full-editor, fast-forwards master (which serves the
# web page), tags the version in app/build.gradle so GitHub builds the signed APK,
# and writes the F-Droid recipe. Safe to run again if it stops partway.
#
# The first run creates the release key at $IMGEDT_KEY. Keep a copy of that file
# and its password somewhere safe: without them no update can ever be installed
# over an earlier release.
set -euo pipefail

cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
REPO=k1monfared/imgedt
KEY="${IMGEDT_KEY:-$HOME/.config/imgedt/release.jks}"
ALIAS=imgedt
VERSION=$(sed -n 's/.*versionName "\(.*\)"/\1/p' app/build.gradle)
CODE=$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' app/build.gradle)
TAG="v$VERSION"

[ "$(git branch --show-current)" = full-editor ] || { echo "Switch to full-editor first."; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit or set aside your changes first."; exit 1; }
git fetch origin
git merge-base --is-ancestor origin/master HEAD || { echo "master has commits that full-editor lacks. Merge them first."; exit 1; }

if [ -f "$KEY" ]; then
    read -rsp "Password of $KEY: " PASSWORD; echo
    PASSWORD="$PASSWORD" keytool -list -keystore "$KEY" -storepass:env PASSWORD >/dev/null
else
    echo "Creating the release key at $KEY"
    read -rsp "Choose a password (at least 6 characters): " PASSWORD; echo
    read -rsp "Type it again: " AGAIN; echo
    [ "$PASSWORD" = "$AGAIN" ] && [ ${#PASSWORD} -ge 6 ] || { echo "Passwords differ or are too short."; exit 1; }
    mkdir -p "$(dirname "$KEY")"
    chmod 700 "$(dirname "$KEY")"
    PASSWORD="$PASSWORD" keytool -genkeypair -storetype PKCS12 -keystore "$KEY" -alias "$ALIAS" \
        -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=ImgEdt" \
        -storepass:env PASSWORD -keypass:env PASSWORD
    chmod 600 "$KEY"
fi

base64 -w0 "$KEY" | gh secret set KEYSTORE_BASE64 -R "$REPO"
printf %s "$PASSWORD" | gh secret set KEYSTORE_PASSWORD -R "$REPO"
printf %s "$PASSWORD" | gh secret set KEY_PASSWORD -R "$REPO"
printf %s "$ALIAS" | gh secret set KEY_ALIAS -R "$REPO"

git push origin full-editor
git push origin full-editor:master

git rev-parse -q --verify "refs/tags/$TAG" >/dev/null || git tag -a "$TAG" -m "ImgEdt $VERSION"
git push origin "$TAG"

FINGERPRINT=$(PASSWORD="$PASSWORD" keytool -exportcert -keystore "$KEY" -alias "$ALIAS" \
    -storepass:env PASSWORD | sha256sum | cut -d' ' -f1)
COMMIT=$(git rev-parse "$TAG^{commit}")
mkdir -p fdroid
cat > fdroid/com.imgedt.app.yml <<EOF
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
    gradle:
      - yes

AllowedAPKSigningKeys: $FINGERPRINT

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9.]+\$
CurrentVersion: $VERSION
CurrentVersionCode: $CODE
EOF
git add fdroid/com.imgedt.app.yml
git diff --cached --quiet || git commit -m "F-Droid recipe for $VERSION"
git push origin full-editor
git push origin full-editor:master

gh repo edit "$REPO" --description "Photo editor and gallery for Android with full undo history. No ads, no tracking."

echo
echo "Done. GitHub is now building $TAG: https://github.com/$REPO/actions"
echo "When it finishes, the APK is at https://github.com/$REPO/releases/latest"
echo "Back up $KEY and its password now."
