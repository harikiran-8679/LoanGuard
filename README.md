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
- Includes starter wording for English, Hindi, Telugu and romanised Hindi/Telugu.
- Checks app names against a bundled snapshot of RBI's public directory of digital lending apps.

### Device Scan
Looks at installed apps: where each came from and which permissions it has. It never reads app contents.

- Flags loan-type apps installed outside a known app store.
- Flags access to contacts, SMS, call log, photos and more.
- Compares package IDs and names with the directory snapshot, including same-name copies.

### Evidence
- **Automatic capture:** with notification access on, threatening notifications are saved. Other notifications
  are dropped and never stored or logged.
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

## Project layout

```
app/src/main/java/com/yukthi/loanguard/
  core/                          Plain Kotlin logic, no Android imports
    LinkAnalyzer, IndicSignals   Message checks
    AppRiskScorer                Installed app checks
    RbiDirectory                 Directory lookup
    ThreatClassifier             Threat detection
    EvidenceChain, EvidenceCodec Hash chain and file format
  MainActivity                   Tabs, Link Guard, Device Scan
  EvidenceScreen                 Evidence tab
  EvidenceRepository             Evidence state and saving
  SecureStorage                  Keystore encryption
  ThreatNotificationService      Notification capture
  PdfExporter                    PDF report
app/src/main/assets/rbi_dla.csv  Directory snapshot (1,285 apps)
```

## Status

Tested on a Pixel 8 emulator (API 37): threat capture, duplicate handling, encrypted storage, delete,
PDF export with Telugu and Hindi text, and screenshot blocking.

Not yet verified:
- The Evidence features on a physical phone, including whether the phone's battery management stops capture.
- PDF sharing on Android 8 and 9.

## Known limits

- Detection uses word and phrase rules, so it can miss threats and can flag harmless messages.
  The Hindi and Telugu wording needs review by native speakers.
- Only notifications are captured. Calls and older messages are not.
- While the evidence file is damaged or unreadable, new threats are not saved until you use Delete all.
- Removal of the newest records is not detected by the hash chain alone.
- There is no app lock yet.

Design decisions are listed in [NOTES.md](NOTES.md).
