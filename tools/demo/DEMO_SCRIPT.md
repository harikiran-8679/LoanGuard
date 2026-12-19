# 90-second demo

All messages are made up. Use only the two apps below.

## Before recording
```bash
./gradlew assembleDebug :demoloan:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r demoloan/build/outputs/apk/debug/demoloan-debug.apk
```
1. In LoanGuard, turn on notification access (see README). Check the Evidence tab says "Capture is running".
2. Open DemoLoan, tap "Grant demo permissions" and allow everything it asks.
3. In LoanGuard > Evidence > "Apps to watch", tick **DemoLoan Instant Cash**. Nothing is captured without this.
4. Screen recording of the Evidence tab is blocked. Set `Config.SECURE_SCREENS = false`, build, record, then set it back to `true`.
5. Use "Delete all" in LoanGuard so the list starts empty.

## Flow
| Time | Step | What to show |
|---|---|---|
| 0-15 s | 1. Link Guard: paste the English scam below and tap Check | High risk and the reasons |
| 15-25 s | 2. Paste the Telugu scam below and tap Check | The same checks in Telugu |
| 25-40 s | 3. Device Scan, tap Scan | DemoLoan Instant Cash, High risk, reasons |
| 40-60 s | 4. Open DemoLoan, send English, Telugu, Hindi and the chat bundle | Notifications arriving |
| 60-70 s | 5. Evidence tab, unlock | Records, categories, "Chain intact" |
| 70-80 s | 6. Export PDF and open it from Downloads | Records and helplines |
| 80-90 s | 7. Show there is no internet permission | Command below, or app info > Permissions |

Tick "Wait 10 seconds" in DemoLoan if you want to switch screens before a message arrives.

English scam:
```
Pay Rs 99 processing fee to get your loan today, download app from bit.ly/x1
```
Telugu scam:
```
తక్షణ రుణం! ముందుగా ₹499 చెల్లించండి. మా APK డౌన్‌లోడ్ చేయండి.
```

Step 7 command:
```bash
aapt="$HOME/Library/Android/sdk/build-tools/$(ls $HOME/Library/Android/sdk/build-tools | tail -1)/aapt"
"$aapt" dump permissions app/build/outputs/apk/debug/app-debug.apk
```

## Posting messages from a computer instead
These notifications come from the Android shell. Send one, then tick "Shell" in "Apps to watch" and send again.
Tested on the vivo I2304 (Android 16): `adb` passes Telugu and Hindi text through correctly.
```bash
adb shell 'cmd notification post -S bigtext -t "Recovery" t1 "Pay now or we will send your photos to all your contacts and file a police case"'
adb shell "cmd notification post -S bigtext -t 'Agent' t2 'డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం'"
adb shell "cmd notification post -S bigtext -t 'Agent' t3 'पैसे नहीं दिए तो पुलिस केस करेंगे और आपके रिश्तेदारों को बताएंगे'"
adb shell 'cmd notification post -S bigtext -t "Mom" t4 "Dinner at 8?"'
```

## Notes
- Sending the chat bundle twice adds nothing, because it is the same chat history.
- A single threat sent again later is saved again if other records arrived in between.
