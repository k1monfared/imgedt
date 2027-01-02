#!/usr/bin/env bash
# Prints the SHA-256 of each native library in an APK, one per line, sorted by path.
# Two builds whose lists are the same have the same native code.
set -euo pipefail
apk="$1"
dir=$(mktemp -d)
unzip -q -o "$apk" 'lib/*' -d "$dir"
(cd "$dir" && find lib -type f | LC_ALL=C sort | xargs sha256sum)
rm -r "$dir"
