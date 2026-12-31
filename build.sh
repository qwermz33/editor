#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${EDITOR_STORE:?Set EDITOR_STORE to the private PKCS12 path}"
: "${EDITOR_PASSWORD:?Set EDITOR_PASSWORD}"
sdk="$ANDROID_HOME/build-tools/35.0.0"
platform="$ANDROID_HOME/platforms/android-35/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir "$work/classes" "$work/dex"
"$sdk/aapt2" compile --dir res -o "$work/res.zip"
sed "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"${VERSION_CODE:-2}\"/" AndroidManifest.xml > "$work/AndroidManifest.xml"
"$sdk/aapt2" link -I "$platform" --manifest "$work/AndroidManifest.xml" -A assets -o "$work/base.apk" "$work/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$platform" -d "$work/classes" MainActivity.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$sdk/d8" --min-api 26 --lib "$platform" --output "$work/dex" "$work/classes.jar"
zip -qj "$work/base.apk" "$work/dex/classes.dex"
"$sdk/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
"$sdk/apksigner" sign --ks "$EDITOR_STORE" --ks-key-alias editor --ks-pass env:EDITOR_PASSWORD --out DrumEdit.apk "$work/aligned.apk"
"$sdk/apksigner" verify --verbose DrumEdit.apk
