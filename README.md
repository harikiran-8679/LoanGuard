# LoanGuard

An offline Android app that helps people deal with predatory loan apps: check a loan message before acting on it,
scan the phone for risky loan apps, and keep a record of threats from recovery agents.

Built by Team Yukthi for iQOO Builders Cup, Round 2.

The app has **no internet permission**. Messages, app lists and evidence are processed on the phone.

## What is built

### Link Guard
Paste a message, or share it to LoanGuard from another app. It is read as text. No link is opened.

- Gives a risk score out of 100 and the reason behind every point.
- Looks for signs such as advance fees, OTP requests, APK downloads, shortened or raw IP links,
  "no documents" offers and pressure wording.
- Skips demand wording inside warnings such as "never share your OTP".
- Says when a well-known bank or NBFC is named, without vouching for who sent the message.
- On a High result, **Save as evidence** stores the message.
- Includes starter wording for English, Hindi, Telugu and romanised Hindi/Telugu.
- Checks app names against a bundled snapshot of RBI's public directory of digital lending apps.

### Device Scan
Looks at installed apps: where each came from and which permissions it has. It never reads app contents.

- Flags loan-type apps installed outside a known app store.
- Flags access to contacts, SMS, call log, photos and more.
- Compares package IDs and names with the directory snapshot, including same-name copies.
- **Review app** opens the phone's settings page for a flagged app, where it can be uninstalled.

### Evidence
- **Automatic capture:** with notification access on, threatening messages are saved, including single messages
  inside a chat notification. Everything else is dropped and never stored or logged.
- **Capture health:** shows whether capture is running, with a restart button and battery-setting help.
  Threats that arrive while saving is impossible are counted, without their content.
- **Unlock:** the tab opens with a fingerprint, face or screen lock. **The unlock protects the screen. Stored data
  is protected by the Keystore key.** The key is not bound to the unlock, so capture can run in the background.
- **Manual add:** paste a message and save it.
- **Encrypted storage:** AES-256-GCM with a key held in Android Keystore.
- **Tamper-evident records:** each record is linked to the one before it by a hash, so later changes can be detected.
- **PDF report:** records with time, source and categories, plus helplines and next steps.
- **Delete all**, with confirmation.
- Screenshots of this screen are blocked (`Config.SECURE_SCREENS`).

## Using the results

These are rule-based signals, not a verdict.

- A clean result does not mean a message or app is safe.
- The directory is reported by lenders and is not validated by RBI. A missing name is a signal, not proof.
- RBI does not approve or certify loan apps.
- The evidence report is not legal advice.

## Evaluation

Rules were tuned on a development set and then scored once on a separate holdout set.
**Measured on a synthetic test set written by the team, not on real messages. Real-world accuracy is unknown.**
Both sets and the rules were written by the same author (an AI assistant), so the holdout is not an independent test.

| Holdout set | Scams or threats caught | False alarms |
|---|---|---|
| Link Guard (80 messages) | 34 of 40 (85%) | 0 of 40 |
| Threat classifier (40 messages) | 12 of 20 (60%) | 2 of 20 |

Per-language tables and every miss are in [NOTES.md](NOTES.md).

## If you need help now

- National Cyber Crime Helpline: **1930**, or [cybercrime.gov.in](https://cybercrime.gov.in)
- Tele-MANAS (free mental-health helpline, 24x7): **14416**

## Build and run

Needs a recent Android Studio with Android SDK 37. The app runs on Android 8.0 (API 26) and newer.

```bash
git clone https://github.com/harikiran-8679/LoanGuard.git
cd LoanGuard
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Demo fixture: a harmless fake loan app with a recovery-agent simulator, for trying Device Scan and capture.
See [tools/demo/DEMO_SCRIPT.md](tools/demo/DEMO_SCRIPT.md).

```bash
./gradlew :demoloan:assembleDebug
adb install -r demoloan/build/outputs/apk/debug/demoloan-debug.apk
```

Measurements on real phones: run `tools/measure.sh`, see [MEASUREMENTS.md](MEASUREMENTS.md).

Run the unit tests:

```bash
./gradlew testDebugUnitTest
```

### Turn on automatic capture
1. Open the **Evidence** tab and tap **Open notification access settings**.
2. Turn on LoanGuard.
3. On Android 13 and newer, a sideloaded app first needs:
   Settings > Apps > LoanGuard > top-right menu > Allow restricted settings.

### Try it
```bash
adb shell 'cmd notification post -S bigtext -t "Recovery" t1 "Pay now or we will send your photos to all your contacts and file a police case"'
```
A new record should appear in the Evidence tab.

## Permissions

| Permission | Why |
|---|---|
| `QUERY_ALL_PACKAGES` | Device Scan needs the list of installed apps. |
| Notification access (you turn it on) | Automatic capture of threatening messages. |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Unlocking the Evidence tab. Added by `androidx.biometric`. |

## Project layout

```
app/src/main/java/com/yukthi/loanguard/
  core/                          Plain Kotlin logic, no Android imports
    LinkAnalyzer, IndicSignals   Message checks
    AppRiskScorer                Installed app checks
    RbiDirectory                 Directory lookup
    ThreatClassifier             Threat detection
    ChatCapture                  Messages inside a notification
    Warnings, KnownLenders       Warning sentences, major lender names
    LockState                    Unlock rules
    EvidenceChain, EvidenceCodec Hash chain and file format
  MainActivity                   Tabs, Link Guard, Device Scan
  EvidenceScreen                 Evidence tab
  EvidenceRepository             Evidence state and saving
  SecureStorage                  Keystore encryption
  ThreatNotificationService      Notification capture
  PdfExporter                    PDF report
app/src/main/assets/rbi_dla.csv  Directory snapshot (1,285 apps)
demoloan/                        Demo fixture app, not part of LoanGuard
tools/                           Demo script and measurement script
```

## Status

Tested on a Pixel 8 emulator (API 37): chat and single-message capture, the demo simulator, unlock with a PIN,
re-locking, encrypted storage, PDF export with Telugu and Hindi text, Device Scan of the demo app, sharing,
long input, dark theme and large font.

Not yet verified:
- The app itself on a physical phone, including whether battery management stops capture.
- Unlock with a fingerprint or face, and the lockout message.
- The "access is on but capture is not running" state and its restart button.
- Android 8 to 12 (the unlock dialog and PDF sharing differ there).

## Known limits

- Detection is on-device, rule-based keyword and phrase analysis. It misses threats and can flag harmless messages.
  The Hindi and Telugu wording needs review by native speakers.
- Chat apps are read only through their notifications. Calls and older messages are not captured.
- The unlock is a screen lock for the tab, not encryption bound to you.
- While the evidence file is damaged or unreadable, new threats are not saved until you use Delete all.
- The hash chain does not detect removal of the newest records.
- Times come from the phone's clock.
- Hindi and Telugu text in the PDF looks right but cannot be reliably copied or searched.

Some test cases come from a public MIT-licensed SMS collection and are used only as test data; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Design decisions are listed in [NOTES.md](NOTES.md).
