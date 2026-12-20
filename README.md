# LoanGuard

An offline Android app that helps people deal with predatory loan apps: check a loan message before acting on it,
scan the phone for risky loan apps, and keep a record of threats from recovery agents.

Built by Team Yukthi for iQOO Builders Cup, Round 2.

The app has **no internet permission**. Messages, app lists and evidence are processed on the phone.

## What is built

### Link Guard
Paste a message, or share it to LoanGuard from another app. It is read as text. No link is opened.

- Shows one result first: **High risk**, **Be careful**, **No obvious warning signs** (which never means safe) or
  **Unable to assess** (picture text too unclear), each with a shape and a word, not colour alone. One sentence
  names the main reason. High risk and Be careful lead to **What to do now** and Protection Mode.
- **Why this result?** (closed at first) lists the reason behind every point and a technical score out of 100.
  The score is not a probability.
- Looks for signs such as advance fees, OTP, UPI PIN or CVV requests, requests to install a screen-sharing app,
  APK downloads, shortened or raw IP links, site names that mix a bank's name with words like "verify",
  "no documents" offers and pressure wording.
- Skips demand wording inside warnings such as "never share your OTP".
- Reports "RBI regulated" or "RBI registered" claims as information. Such a claim never lowers a score.
- Says when a well-known bank or NBFC is named, without vouching for who sent the message.
- On a High result, **Save as evidence** stores the message.
- Includes starter wording for English, Hindi, Telugu and romanised Hindi/Telugu.
- Checks app names against a bundled snapshot of RBI's public directory of digital lending apps.
- **Screenshots and photos:** reads English and Hindi text on the phone with ML Kit (the image is not kept), then
  shows the text to check and correct before analysis. Text that looks misread is marked "may be read wrong" or
  "cannot be read", and a calm result is never given for it. Telugu screenshots cannot be read yet: type or paste
  Telugu text instead.

### Device Scan
Looks at installed apps: where each came from and which permissions it has. It never reads app contents.

Each result shows three things separately:

- **What it can access:** contacts, SMS, call log, photos, drawing over other apps, installing apps and more. What is
  allowed now is shown apart from what was only asked for.
- **Warning signs:** a loan-type name, not in the directory snapshot, a directory name with a different package ID.
  Where the app came from is shown as information. On its own it adds no points.
- **RBI directory:** whether the package ID or the name matches an entry. A match says who the app claims to be. It
  says nothing about safety.

Access adds points only for a loan-type app whose identity signals do not line up. A loan-type app whose package ID
matches a directory entry and that was installed from a store the phone reports (Google Play, Samsung Galaxy Store or
Xiaomi GetApps, the stores LoanGuard recognises from documentation) shows **Review permissions** instead of a risk
level. These are identity signals, not proof of who made the app. There is no list of trusted brands.

An app whose name does not suggest lending gets no points for its access. If it can read contacts or SMS and can also
draw over other apps, use an accessibility service or install apps, it shows **Review permissions** with those
reasons, wherever it came from. It is never called a loan app or a scam for this.

The screen starts with how many apps need attention, High risk first. Each row shows the result word, one reason
and **Review app**. **Details** holds the package, where the app came from, the signs with their points, its access
and the directory result. "Review permissions" apps are grouped, and what the scan cannot tell you is under
"About this scan".

- **Review app** opens the phone's settings page for an app, where it can be uninstalled.

### Apps to watch
Nothing is watched until you choose. Under **Evidence > Apps to watch**, tick each app LoanGuard may read. It suggests
the default SMS app and WhatsApp, unticked. Notifications from other apps are dropped before their text is read.
If you already had notification access, nothing is captured until you pick apps.

### First-run guide and Threat Shield status
On a new install, three short steps: language, optional notification access ("Skip for now" is always there), and what
each tab does. Existing installs updated in place skip it. A line under the header always shows the Threat Shield
state (off, connecting, not connected, no apps chosen, on for chosen apps); tap it for one sentence and one action.
**Setup guide** in the language menu reopens the steps without changing any setting or data.

### What to do now
Short offline steps for someone who paid a fee, shared an OTP, installed an app, gave permissions or is getting
threats. Reachable from a High result and from Evidence. Nothing you tick is saved. Guidance, not legal advice.

### Evidence
- **Automatic capture:** with notification access on, threatening messages are saved, including single messages
  inside a chat notification. Everything else is dropped and never stored or logged. A threat quoted in a warning
  or a news item ("apps say they will...", with advice not to pay) is not treated as a threat.
- **Capture health:** shows whether capture is running, with a restart button and battery-setting help.
  Threats that arrive while saving is impossible are counted, without their content.
- **Unlock:** the tab opens with a fingerprint, face or screen lock. **The unlock gates the screen only. Stored data
  is encrypted with a Keystore key that is not bound to the unlock**, so capture can run in the background and code
  running as this app can decrypt without a prompt. Details: [docs/EVIDENCE_SECURITY.md](docs/EVIDENCE_SECURITY.md).
- **Manual add:** paste a message and save it.
- **Encrypted storage:** AES-256-GCM with a key held in Android Keystore.
- **Tamper-evident records:** each record is linked to the one before it by a hash, so later changes can be detected.
- **PDF report:** records with time, source and categories, plus helplines and next steps.
- **JSON copy for checking:** only after a tap and a warning that the file is sensitive and NOT encrypted. It holds
  each record's hashed fields, `prevHash`, `hash` and the head hash, which the Evidence tab also shows. Check it on a
  computer with `python3 tools/verify_evidence.py export.json --head <head hash you wrote down>` (Python standard
  library only, no network, never prints message text). Tamper-evident, not tamper-proof: someone who rewrites the
  whole file can recompute every hash, and removing the newest records is caught only with `--head`.
- After an export the screen shows what that export holds: time, record count and head hash, with **Copy this
  export's hash** and **Copy current vault hash**. Only the hash is copied.
- **Delete all**, with confirmation. It is refused while an export is running. It does not remove PDF or JSON files
  already saved to Downloads or shared.
- Screenshots of this screen are blocked (`Config.SECURE_SCREENS`).

## Using the results

These are rule-based signals, not a verdict.

- A clean result does not mean a message or app is safe.
- The directory is reported by lenders and is not validated by RBI. A missing name is a signal, not proof.
- RBI does not approve or certify loan apps.
- The evidence report is not legal advice.

## Evaluation

**Development set of 60 cases (used for tuning).** Mixed provenance: 28 synthetic, 14 public corpus rows, the rest
reconstructions of public reports. Not independent. Real-world accuracy is unknown.

| Module | Before the rule changes | After tuning on this set |
|---|---|---|
| Link Guard: scam signals flagged | 8 of 15 | 15 of 15 |
| Link Guard: false alarms | 1 of 24 | 0 of 24 |
| Threat Shield: harassment flagged | 5 of 15 | 15 of 15 |
| Threat Shield: false alarms | 1 of 45 | 0 of 45 |

**Day 7 set of 68 newly written messages** (18 scam, 18 threat, 32 harmless; en, hi, te and romanised): before the
Day 7 rule changes Link Guard flagged 14 of 18 scams and Threat Shield 14 of 18 threats, with 0 of 32 false alarms
each; after them 18 of 18 and 18 of 18, still 0 of 32. Newly written, then used for fixes; not independent accuracy.
Measured on a synthetic test set written by the team, not on real messages.

The "after" column only shows that the rules fit the data they were tuned on. An earlier holdout set, scored once
with the previous rules, gave much lower results for threats; see [NOTES.md](NOTES.md). The current rules have not
been scored on any unseen data.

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

Release build (provisional): `./gradlew clean :app:assembleRelease` gives
`app/build/outputs/apk/release/app-release.apk`, ARM only (arm64-v8a, armeabi-v7a), signed with the local Android
debug keystore, R8 off. Whether a debug-signed APK is accepted for submission is NOT CONFIRMED: check the Reskilll
portal instructions. Sizes and checksums: [MEASUREMENTS.md](MEASUREMENTS.md) and `builds/SHA256SUMS.txt`.

Run the unit tests:

```bash
./gradlew testDebugUnitTest
```

### Turn on automatic capture
1. Open the **Evidence** tab and tap **Open notification access settings**.
2. Turn on LoanGuard.
3. Under **Apps to watch**, tick the apps to read.
On Android 13 and newer, a sideloaded app first needs:
   Settings > Apps > LoanGuard > top-right menu > Allow restricted settings.

### Try it
```bash
adb shell 'cmd notification post -S bigtext -t "Recovery" t1 "Pay now or we will send your photos to all your contacts and file a police case"'
```
This notification comes from the Android shell: send it once, tick **Shell** in Apps to watch, then send it again.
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
  JsonExporter, core/EvidenceJson JSON copy for tools/verify_evidence.py
app/src/main/assets/rbi_dla.csv  Directory snapshot (1,285 apps)
demoloan/                        Demo fixture app, not part of LoanGuard
tools/                           Demo script and measurement script
```

## Status

Day 10 (stabilisation, branch `day10-stabilization`, provisional APK `builds/LoanGuard-day10-stabilize-release.apk`,
NOT installed on the vivo and NOT the submission candidate until the team lead approves; the Day 9 APK still is).
Six findings from testing on the vivo were fixed and checked with team-written cases and on the emulator only:

- A fee asked "before the amount is released", or with the payout "after you pay" (including "approved credit
  amount" wording), is now caught as a fee asked before the loan.
- A picture that loses the rupee sign ("Pay 800 before receiving the loan") is caught the same way as the typed text.
  A bare number counts only right after a pay word, never a date, time, percentage or number of days.
- "Personal loans available..." is treated as a loan message; its score does not change.
- A picture of a link alone can be analysed. If a link was read with a space in it ("https://bit. ly/demo123"), the
  app offers "Use this link"; it never changes the text by itself.
- A low score with a real warning sign (for example a shortened link) is headed "Some minor warning signs" instead of
  "No obvious warning signs". Scores are unchanged.

Detection is frozen again as `detection-frozen-v6`. Details, tests and limits are in NOTES.md (Day 10).

Day 8 (Pixel 8 emulator, API 37, the provisional release APK `builds/LoanGuard-day8-release.apk`, synthetic data):
the following worked:

- Link Guard High risk, No obvious warning signs and the "Why this result?" score line.
- An English screenshot, and the picture-text gate on an unreadable picture.
- A typed short link in the picture-text box.
- Device Scan with the demo app.
- Protection Mode and the language switch.
- Saving a record; PDF and JSON export (the JSON checked with `verify_evidence.py --head`).
- Copy hash, and Delete all after an export.

"Unable to assess" was checked by unit tests only.

The Day 8 release was installed on the vivo I2304 with `install -r` (data kept). Start-up was measured there (see
MEASUREMENTS.md). Checking it on the phone found two advance-fee misses: a "release charge before receiving the
funds" demand in English, and Hindi fee demands read from a picture.

They are fixed in `detection-frozen-v4`. The provisional APK is `builds/LoanGuard-day8-fee-release.apk`. It was
checked on the emulator with synthetic renders and is NOT yet installed on the vivo.

A WhatsApp test on the vivo also found a Telugu threat ("if you don't repay the debt today, we'll send your
personal photos to your relatives") that was not saved. The cause was a missing Telugu "if you don't repay"
condition. It is fixed in `detection-frozen-v5`, and the latest provisional APK is
`builds/LoanGuard-day8-te-release.apk`. On the emulator, with synthetic notifications, the Telugu threat is now
saved and harmless Telugu messages are not. It is NOT yet installed on the vivo.

Day 7 (Pixel 8 emulator, API 37, the provisional release APK): launch, Link Guard, an English screenshot, Device
Scan, Protection Mode, language switch, saving a typed threat and PDF export all worked. Not yet run on the vivo.

Earlier, on the vivo I2304 in airplane mode: Link Guard on the English and Telugu demo scams, and Device Scan finding the
demo app. On a Pixel 8 emulator (API 37), with the earlier build: capture, the simulator, PIN unlock and PDF export.

Not yet verified on the phone: Apps to watch, capture from the simulator, the Evidence screen, PDF export, unlock,
"What to do now", and whether battery management stops capture. Android 8 to 12 are untested.
The newest Device Scan screen was looked at on the emulator only, with the demo app. The full list of checks is in
[tools/DEVICE_CHECKLIST.md](tools/DEVICE_CHECKLIST.md).

## Roadmap (not built)

A fuller evidence schema, signed export, rollback checkpoints, Telugu text from screenshots and on-device machine
learning (not started; no model exists in the app).

## Known limits

- Detection is on-device, rule-based keyword and phrase analysis. It misses threats and can flag harmless messages.
  The Hindi and Telugu wording needs review by native speakers.
- Chat apps are read only through their notifications. Calls and older messages are not captured.
- The unlock is a screen lock for the tab, not encryption bound to you.
- A damaged evidence file is set aside and a new list starts. While the file is only temporarily unreadable,
  new threats are counted but not saved.
- Repeated identical lines in one inbox-style notification, or around a restart, can be saved once instead of twice.
- A directory match says nothing about safety, and the snapshot gets old.
- A real threat worded as a report of someone else's threat, together with safety advice, can be missed.
- The hash chain does not detect removal of the newest records, or a rebuilt chain, unless a head hash noted
  elsewhere earlier is compared (`verify_evidence.py --head`).
- Times come from the phone's clock.
- Hindi and Telugu text in the PDF looks right but cannot be reliably copied or searched. The PDF's headings and
  guidance are in English only.
- Evidence is tamper-evident, not tamper-proof: someone who rewrites the whole file can recompute every hash.
- The development numbers above are from sets the rules were tuned on. Hindi and Telugu app text is not
  native-reviewed (see [docs/TRANSLATION_REVIEW.md](docs/TRANSLATION_REVIEW.md)).
- Telugu screenshots cannot be read; an experiment with Tesseract did not meet the bar and is not in the app.
- Text read from a picture is analysed with line wraps joined and a rupee sign misread as "श" restored. The text
  you see is unchanged. Joining lines can merge two short chat bubbles, and an English rupee sign read as "7" is
  not repaired.
- "Listen" uses the phone's own text-to-speech voices; some phones have no Hindi or Telugu voice.
- Device Scan sees permissions and install source, not what an app does or its network traffic. Store names are
  recognised only for Google Play, Samsung Galaxy Store and Xiaomi GetApps.
- The Day 7 gap ("we will show your photos to ...") was addressed on Day 8. It was checked on new pairs the
  team wrote and used for the fix; this is not an independent result. Detection was frozen again afterwards
  (`detection-frozen-v3`).

- Day 10: the rupee sign is often dropped when a picture is read; only "pay/send/deposit/transfer/remit + number"
  is treated as an amount without it. A link read with a missing letter ("htps://") is not repaired; correct it by
  hand. The split-link offer covers only link endings LoanGuard already knows. A fee demand that says only "loans"
  (plural), never "loan", can still be missed.
- Day 11: exact amounts read from screenshots are an OCR limitation. ML Kit sometimes omits "₹" and on the vivo once
  read "₹800" as "7800". LoanGuard does not insert a ₹, change a digit or guess an amount. The preview says "Check the
  text. Fix any mistakes before you analyse it." and the text can be edited before analysis. Detection copes with a
  missing ₹ only in the tested lending-and-payment wording ("pay 800 before receiving the loan").
- At the largest font size some layouts are cramped: a button label can break inside a word, a scan reason can be
  cut short, and landscape leaves little room. Rotation closes Protection Mode and the picture preview.
- Known gap: a harmless Hindi sentence of the form "if there's no time today (नहीं ... तो), we'll send the
  wedding photos to relatives" is flagged as a threat; this older Hindi condition rule does not require a money word.

Some test cases come from a public MIT-licensed SMS collection and are used only as test data; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Design decisions are listed in [NOTES.md](NOTES.md).
