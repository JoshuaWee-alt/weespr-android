#!/bin/bash
# Install Weespr on the connected phone (or emulator) and copy the speech models over.
# Models are read from models/ in this folder (see README.md); override with BIG= and SMALL=.
set -euo pipefail
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
APK=app/build/outputs/apk/debug/app-debug.apk
BIG="${BIG:-models/parakeet-unified-en-0.6b}"
SMALL="${SMALL:-models/parakeet-tdt-110m-en}"
PKG=com.joshua.weespr
DEST=/sdcard/Android/data/$PKG/files/models

[ -f "$APK" ] || { echo "Build first: ./gradlew :app:assembleDebug"; exit 1; }
"$ADB" get-state >/dev/null || { echo "No phone found. Check the cable and USB debugging."; exit 1; }
"$ADB" install -r "$APK"
# Opening the app once makes Android create its files folder.
"$ADB" shell am start -W -n $PKG/.ui.SettingsActivity >/dev/null

copy() { # folder, id
    [ -f "$1/tokens.txt" ] || { echo "Skipping $2: not found at $1"; return; }
    "$ADB" shell mkdir -p "$DEST/$2"
    for f in "$1"/encoder*.onnx "$1"/decoder*.onnx "$1"/joiner*.onnx "$1/tokens.txt"; do
        name=$(basename "$f")
        have=$("$ADB" shell "stat -c %s '$DEST/$2/$name' 2>/dev/null" </dev/null | tr -d '\r' || true)
        [ "$have" = "$(stat -f %z "$f")" ] && continue
        "$ADB" push "$f" "$DEST/$2/$name"
    done
    echo "Model ready: $2"
}
copy "$SMALL" parakeet-tdt-110m-en
copy "$BIG" parakeet-unified-en-0.6b
echo "Done. Open Weespr on the phone and finish the setup card."
