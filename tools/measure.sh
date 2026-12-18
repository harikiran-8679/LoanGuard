#!/usr/bin/env bash
# Measures LoanGuard on one connected phone. Run from the project root:  tools/measure.sh [serial]
# It prints values; paste them into MEASUREMENTS.md yourself.
set -euo pipefail

ADB="${ADB:-$(command -v adb || echo "$HOME/Library/Android/sdk/platform-tools/adb")}"
PKG=com.yukthi.loanguard
SERIAL="${1:-${ANDROID_SERIAL:-}}"

if [ -z "$SERIAL" ]; then
  count=$("$ADB" devices | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')
  if [ "$count" != "1" ]; then
    echo "Connect exactly one device, or pass its serial: tools/measure.sh <serial>" >&2
    "$ADB" devices >&2
    exit 1
  fi
  SERIAL=$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}')
fi
adb_() { "$ADB" -s "$SERIAL" "$@"; }

echo "Model:   $(adb_ shell getprop ro.product.model | tr -d '\r')"
echo "Android: $(adb_ shell getprop ro.build.version.release | tr -d '\r') (API $(adb_ shell getprop ro.build.version.sdk | tr -d '\r'))"

./gradlew -q assembleDebug assembleDebugAndroidTest
APK=app/build/outputs/apk/debug/app-debug.apk
echo "Debug APK size: $(wc -c < "$APK" | tr -d ' ') bytes"

# -r keeps the app's data. Do not use "gradlew connectedAndroidTest": it uninstalls the app and its evidence.
adb_ install -r "$APK" >/dev/null
adb_ install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null

echo "Cold start (am start -W, TotalTime in ms), 5 runs:"
for _ in 1 2 3 4 5; do
  adb_ shell am force-stop "$PKG"
  sleep 2
  adb_ shell am start -W -n "$PKG/.MainActivity" | tr -d '\r' | awk -F': ' '/TotalTime/ {print "  " $2}'
done

echo "Timings:"
adb_ logcat -c
adb_ shell am instrument -w -e class "$PKG.TimingTest" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tail -5
adb_ logcat -d -s LG_TIMING:I | tr -d '\r' | sed -n 's/.*: LG_TIMING /  /p'
adb_ uninstall "$PKG.test" >/dev/null

cat <<EOT

Battery test (run by hand):
  1. Turn notification access ON for LoanGuard.
  2. $ADB -s $SERIAL shell dumpsys batterystats --reset
  3. Note the battery %, unplug the phone, use it normally for N hours with the screen mostly off.
  4. Reconnect and run:
     $ADB -s $SERIAL shell dumpsys batterystats --charged $PKG
     Read "Estimated power use (mAh)" for the app, and note the battery % drop.
EOT
