#!/usr/bin/env bash
# Feature screenshots of the Android app (FICTIONAL demo data, "today" = Monday 25.11.2030 10:00), German or English.
#
#   tools/screenshots/android_feature_screenshots.sh [output folder]
#
# Needs a running emulator with root (e.g. a "Google APIs" image) as the only adb device. Default output folder:
# $HOME/Pictures/Screenshots/RemoteWork-Features/android/raw (German) or .../android/raw-en (English). Environment:
#   SHOT_LANG=en      English app language and English file names (default: de)
#   REPORTLAB_PYTHON  python with reportlab for the statement PDF (default: python3)
#   SKIP_BUILD=1      use the APKs that are already built
#
# The script sets the emulator clock to the demo day, turns on the status bar demo mode, switches the soft keyboard
# and the animations off, pushes the fictional statement PDF to Downloads, runs FeatureScreenshotsTest and pulls the
# PNGs. Everything it changed on the emulator is restored at the end (also on failure).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SHOT_LANG="${SHOT_LANG:-de}"
case "$SHOT_LANG" in de) SUFFIX="" ;; en) SUFFIX="-en" ;; *) echo "SHOT_LANG must be de or en" >&2; exit 2 ;; esac
OUT="${1:-$HOME/Pictures/Screenshots/RemoteWork-Features/android/raw$SUFFIX}"
PY="${REPORTLAB_PYTHON:-python3}"
ADB="${ADB:-adb}"
APP_ID=com.remotework.tracker.android
PDF_NAME=Zeitnachweis_20301101_20301130.pdf
DEVICE_SHOTS=/data/local/tmp/rw-feature-shots
APK_DIR="$ROOT/androidApp/build/outputs/apk"

cd "$ROOT"
if [ "${SKIP_BUILD:-0}" != 1 ]; then
    ./gradlew --offline :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
    ./gradlew --stop >/dev/null              # free the memory for the emulator
fi

dsh() { "$ADB" shell "$@"; }
"$ADB" wait-for-device
until [ "$(dsh getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done
"$ADB" root >/dev/null
sleep 2
"$ADB" wait-for-device

IME="$(dsh settings get secure default_input_method | tr -d '\r')"
IMES="$(dsh ime list -s | tr -d '\r')"                      # all enabled input methods (keyboard, voice input, ...)
restore() {
    set +e
    dsh am broadcast -a com.android.systemui.demo -e command exit >/dev/null
    dsh settings put global sysui_demo_allowed 0
    for m in $IMES; do dsh ime enable "$m" >/dev/null; done
    if [ -n "$IME" ] && [ "$IME" != null ]; then dsh ime enable "$IME" >/dev/null; dsh ime set "$IME" >/dev/null; fi
    for s in window_animation_scale transition_animation_scale animator_duration_scale; do dsh settings put global "$s" 1; done
    dsh rm -f "/sdcard/Download/$PDF_NAME"
    dsh date "$(date +%m%d%H%M%Y.%S)" >/dev/null
    dsh settings put global auto_time 1
}
trap restore EXIT

# the demo day
dsh settings put global auto_time 0
dsh date 112510002030.00 >/dev/null
# no animations, no soft keyboard and no voice input (it would take the keyboard's place)
for s in window_animation_scale transition_animation_scale animator_duration_scale; do dsh settings put global "$s" 0; done
for m in $IMES; do dsh ime disable "$m" >/dev/null; done
# clean status bar: 10:00, full battery, Wi-Fi only, no notifications
dsh settings put global sysui_demo_allowed 1
demo() { dsh am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 1000
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e fully true
demo network -e mobile hide
demo notifications -e visible false

# the fictional statement PDF
TMP="$(mktemp -d)"
"$PY" "$ROOT/tools/screenshots/make_demo_statement.py" "$TMP/$PDF_NAME"
"$ADB" push "$TMP/$PDF_NAME" /sdcard/Download/ >/dev/null
dsh am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Download/$PDF_NAME" >/dev/null || true
rm -rf "$TMP"

"$ADB" install -r -t "$APK_DIR/debug/androidApp-debug.apk" >/dev/null
"$ADB" install -r -t "$APK_DIR/androidTest/debug/androidApp-debug-androidTest.apk" >/dev/null
RESULT="$(dsh am instrument -w -e featureScreenshots true -e featureScreenshotsLang "$SHOT_LANG" \
    -e class com.remotework.tracker.android.screenshots.FeatureScreenshotsTest \
    "$APP_ID.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')"
echo "$RESULT"
case "$RESULT" in *"OK (1 test)"*) ;; *) echo "screenshot test failed" >&2; exit 1 ;; esac

mkdir -p "$OUT"
"$ADB" pull "$DEVICE_SHOTS/." "$OUT" >/dev/null
dsh rm -rf "$DEVICE_SHOTS"
ls -1 "$OUT"
