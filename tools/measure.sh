#!/usr/bin/env bash
# Measures LoanGuard on one connected phone. Run from the project root:  tools/measure.sh [serial]
# It prints values; paste them into MEASUREMENTS.md yourself.
# Safety (reviewed Day 7): it never runs pm clear, never uninstalls LoanGuard, never deletes app data and never opens
# the evidence store. It updates LoanGuard with "install -r" (data kept), installs and afterwards removes only the
# test package com.yukthi.loanguard.test, and does not clear the phone's log buffer. TimingTest uses made-up records
# in memory and a temporary PDF in the app's cache that it deletes.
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
# Read only the log lines written after this point (the phone's log buffer is not cleared).
SINCE=$(adb_ shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')
adb_ shell am instrument -w -e class "$PKG.TimingTest" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tail -5
adb_ logcat -d -T "$SINCE" -s LG_TIMING:I | tr -d '\r' | sed -n 's/.*: LG_TIMING /  /p'
# Removes the test package only (not LoanGuard, not its data).
adb_ uninstall "$PKG.test" >/dev/null

# The notification listener after the force-stops above: prints only the component name lines.
adb_ shell am start -n "$PKG/.MainActivity" >/dev/null
sleep 3
echo "Notification listener lines for LoanGuard (should list ThreatNotificationService):"
adb_ shell dumpsys notification | tr -d '\r' | grep -o "com.yukthi.loanguard/[A-Za-z.]*ThreatNotificationService" | sort | uniq -c || echo "  not found: open LoanGuard and check notification access"

cat <<EOT

Battery test (run by hand):
  1. Turn notification access ON for LoanGuard.
  2. $ADB -s $SERIAL shell dumpsys batterystats --reset
  3. Note the battery %, unplug the phone, use it normally for N hours with the screen mostly off.
  4. Reconnect and run:
     $ADB -s $SERIAL shell dumpsys batterystats --charged $PKG
     Read "Estimated power use (mAh)" for the app, and note the battery % drop.
EOT
