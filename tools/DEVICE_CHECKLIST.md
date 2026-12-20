# Device checklist

Run this on a real phone before creating the `submission-candidate` tag. Tick each step and write what you saw.
If the result differs from "Expected", write it down as it is. All test messages are made up.

**[UNLOCK]** means the step needs your fingerprint, face or PIN. Every other step only needs the screen to be on.

| | |
|---|---|
| Phone and Android version | |
| Commit tested (`git rev-parse --short HEAD`) | |
| Date and tester | |

## 0. Setup

```bash
./gradlew :app:assembleDebug :demoloan:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r demoloan/build/outputs/apk/debug/demoloan-debug.apk
```
Use `install -r`. Uninstalling LoanGuard erases the saved evidence.

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 0.1 | Run the commands above | Both say "Success" | |
| [ ] | 0.2 | In DemoLoan tap "Grant demo permissions", allow all | Android shows its permission prompts | |

## 1. Link Guard

Messages:
- English: `Pay Rs 99 processing fee to get your loan today, download app from bit.ly/x1`
- Telugu: `తక్షణ రుణం! ముందుగా ₹499 చెల్లించండి. మా APK డౌన్‌లోడ్ చేయండి.`
- Warning only: `Never share OTP with anyone`
- Claim plus fee: `This is a safe and RBI-regulated offer, no hidden charges, but pay Rs 500 registration first.`

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 1.1 | Paste the English message, tap Check | High risk, with a reason for each point | |
| [ ] | 1.2 | Paste the Telugu message, tap Check | High risk | |
| [ ] | 1.3 | Check the warning-only message | No demand is reported | |
| [ ] | 1.4 | Check the claim-plus-fee message | Reports a fee before the loan, and an RBI claim anyone can write | |
| [ ] | 1.5 | Select the English message in another app, Share > LoanGuard | Opens Link Guard with the text already checked | |
| [ ] | 1.6 | After a result, type one more letter | Result is replaced by "Press Check to update" | |
| [ ] | 1.7 | Paste more than 20,000 characters, tap Check | Says only the first 20,000 characters were checked. No freeze | |
| [ ] | 1.8 | On a High result tap "Save as evidence", then tap it again | "Saved.", then "Already saved." | |
| [ ] | 1.9 | Rotate the phone with text and a result on screen | Both stay | |

## 2. Device Scan

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 2.1 | Tap Scan | Finishes. Directory line shows 1285 apps | |
| [ ] | 2.2 | Find DemoLoan Instant Cash | High risk. Three parts: Warning signs, What it can access, RBI directory | |
| [ ] | 2.3 | Find a genuine lending or payment app installed from Play Store or the phone's store (for example PhonePe) | "Review permissions", not "Be careful" or "High risk". Directory line says the package ID matches. Nothing says safe or approved | |
| [ ] | 2.4 | On that card compare "What it can access" with the phone's Settings | "Allowed" matches what is switched on | |
| [ ] | 2.5 | Note any other app marked "Be careful" or "High risk", with its reasons | Write them all down, including ones you think are wrong | |
| [ ] | 2.6 | Tap "Review app" on DemoLoan | The phone's app info page for DemoLoan opens | |

## 3. Evidence: access and setup

Before 3.1, use "Delete all" if old test records are on the phone.

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 3.1 **[UNLOCK]** | Open the Evidence tab, unlock | Locked card first, records area after unlock | |
| [ ] | 3.2 **[UNLOCK]** | "Open notification access settings", turn on LoanGuard. On Android 13+ first use Settings > Apps > LoanGuard > top-right menu > Allow restricted settings | Access can be switched on | |
| [ ] | 3.3 **[UNLOCK]** | Come back | "Capture is on, but no apps are chosen" or "Capture is running" | |
| [ ] | 3.4 | Before ticking anything, in DemoLoan send the English threat | Nothing is saved | |
| [ ] | 3.5 **[UNLOCK]** | Under "Apps to watch", tick DemoLoan Instant Cash | "Capture is running" | |

## 4. Evidence: capture

Send from DemoLoan. Unlock the Evidence tab to check each result.

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 4.1 **[UNLOCK]** | Send threat (English) | One new record with a category | |
| [ ] | 4.2 **[UNLOCK]** | Send threat (Hindi) | One new record, Hindi readable | |
| [ ] | 4.3 **[UNLOCK]** | Send threat (Telugu) | One new record, Telugu readable | |
| [ ] | 4.4 **[UNLOCK]** | Send threat (Telugu) again straight away | No new record | |
| [ ] | 4.5 **[UNLOCK]** | Wait 11 minutes, send threat (Telugu) again | One new record | |
| [ ] | 4.6 **[UNLOCK]** | Send chat bundle | One new record ("Last warning...") | |
| [ ] | 4.7 **[UNLOCK]** | Send chat bundle again | No new record | |
| [ ] | 4.8 **[UNLOCK]** | Send harmless notification | No new record | |
| [ ] | 4.9 **[UNLOCK]** | Tick "Wait 10 seconds", send English, lock the phone before it arrives | After unlock, the threat is saved (unless it repeats the newest record within 10 minutes) | |

## 5. Evidence: lock

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 5.1 | Open the Evidence tab, tap Unlock, then press Back on the prompt | Stays locked, no error message | |
| [ ] | 5.2 **[UNLOCK]** | Unlock, go to Home, wait a few seconds, return | Locked again | |
| [ ] | 5.3 **[UNLOCK]** | Unlock, switch to Link Guard and back | Locked again | |
| [ ] | 5.4 **[UNLOCK]** | Unlock, rotate | Stays unlocked | |
| [ ] | 5.5 **[UNLOCK]** | Turn "Require unlock" off, leave and return. Then turn it on again | Opens without a prompt while off; locks again when on | |
| [ ] | 5.6 **[UNLOCK]** | Try to take a screenshot on the Evidence tab | Blocked | |

## 6. Evidence: export and delete

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 6.1 **[UNLOCK]** | Tap "Export PDF" | "Saved to Downloads/..." (Android 8-9: a share sheet) | |
| [ ] | 6.2 | Open the PDF | All records, times, categories, helplines. Chain check says verified | |
| [ ] | 6.3 | Read the Telugu and Hindi records in the PDF | Text looks correct (copying it from the PDF is a known limit) | |
| [ ] | 6.4 **[UNLOCK]** | "Delete all", then Cancel | Records stay | |
| [ ] | 6.5 **[UNLOCK]** | Damaged-file card (do after exporting). Run the command below, leave the app, return, wait about 5 seconds | "Damaged file kept" card; a new empty list starts | |
| [ ] | 6.6 **[UNLOCK]** | "Delete all", confirm, then on the second dialog tap "Keep them" | Records gone, damaged copy still listed | |
| [ ] | 6.7 **[UNLOCK]** | "Delete all", confirm, then "Delete copies" | No records, no damaged card. The exported PDF is still in Downloads | |

Command for 6.5 (debug build only; it damages the saved evidence on purpose):
```bash
adb shell "run-as com.yukthi.loanguard sh -c 'echo junk > files/evidence.bin'"
```

## 7. Capture health

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 7.1 **[UNLOCK]** | Read the status under "Automatic capture" | "Capture is running" | |
| [ ] | 7.2 **[UNLOCK]** | Leave the phone idle 30 minutes, open Evidence | Says running. If "Access is on but capture is not running", tap "Restart capture" and write whether it recovers | |
| [ ] | 7.3 **[UNLOCK]** | Tap "Open battery settings" | A battery or app settings page opens | |
| [ ] | 7.4 **[UNLOCK]** | With LoanGuard open on Evidence, pull down, open Settings and switch notification access off, return | "Notification access is off". No crash. Old records still shown | |
| [ ] | 7.5 | Send a threat while access is off | Nothing is saved | |

## 8. What to do now

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 8.1 | On a High Link Guard result tap "What to do now" | Opens with five choices, nothing ticked | |
| [ ] | 8.2 | Tick all five | Steps appear once each, with 1930, cybercrime.gov.in and 14416 | |
| [ ] | 8.3 | Tap "Open app settings", come back, Close | App list opens; nothing ticked next time | |
| [ ] | 8.4 **[UNLOCK]** | Tick "I am getting threats", tap "Go to Evidence" | Evidence tab (locked until you unlock) | |

## 9. Airplane mode

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 9.1 **[UNLOCK]** | Airplane mode on, Wi-Fi off. Repeat 1.1, 2.1, 4.1, 6.1 | All work the same | |
| [ ] | 9.2 | Settings > Apps > LoanGuard > Permissions | No internet or network permission listed | |

## 10. Display

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 10.1 **[UNLOCK]** | Dark theme: open all three tabs | Text readable, risk colours clear | |
| [ ] | 10.2 **[UNLOCK]** | Light theme: same | Same, status bar icons visible | |
| [ ] | 10.3 **[UNLOCK]** | Font size 1.3: all tabs, a Device Scan card, "What to do now" | Nothing cut off or overlapping | |

## 11. Second phone (if available)

| Done | # | Step | Expected | Actual |
|---|---|---|---|---|
| [ ] | 11.1 | Phone and Android version | | |
| [ ] | 11.2 **[UNLOCK]** | Repeat 1.1, 2.1-2.3, 3.2-3.5, 4.1, 6.1-6.2 | Same as above | |

## Device regression: 12 benign notifications (user-reported)

User-reported physical-device result, not independently reproduced: the team lead sent these 12 messages to the
vivo I2304 through WhatsApp and reported that none was stored as threat evidence. These are development regression
cases, not holdout data. The same messages are in `app/src/test/resources/regression/benign_notifications_12.tsv`
and are run by `BenignNotifications12Test` through `ChatCapture.threats`, the function the notification service
uses to decide what to store (JVM result on Day 6: none stored, at 14:00 and at 22:00).

1. Send me your photos. I will share them with all our relatives.
2. Please send ₹500 today. I need to pay my hostel fee.
3. Send me your contact details and home address.
4. If you don't pick up the phone, I'll call your mother.
5. If you don't come to college tomorrow, I'll tell everyone your secret 😂
6. Your EMI of ₹2,500 is due tomorrow. Please pay through our official app.
7. Some fake loan apps threaten to leak your photos. Never pay scammers.
8. The lawyer advised us to file a police complaint and preserve all messages.
9. నీ ఫోటోలు పంపించు. అందరికీ చూపిస్తాను.
10. అమ్మకి డబ్బులు పంపించు. ఈరోజే అవసరం ఉంది.
11. अपनी फोटो भेजो, मैं परिवार के ग्रुप में भेज दूंगा।
12. Nuvvu phone lift cheyakapothe amma ki call chestha.

Expected: no automatic harassment-evidence record for any of them.

## Day 6 user checks (vivo I2304, phone unlocked, done by the team lead)

Mark each line PASS or FAIL with the date. Do not mark a line the team lead did not run.

What the assistant already ran on 19 Dec 2026 (for reference, not a substitute):
- vivo: Protection Mode buttons opened the matching Settings screens (Phase 1). OcrSamplesTest 8/8 and OCR timing
  (Phase 2). Offline voices found: English en-IN-language, Telugu te-IN-language, Hindi none (Phase 4). Device Scan on
  the freeze build: DemoLoan High 100; PhonePe, Paytm, Google Pay, BHIM: "Review permissions", not High.
- Emulator only: fresh install in airplane mode, language switch and persistence, font scale 1.0/1.3/2.0, voice
  Listen/Stop, evidence save and PDF with synthetic data.

1. Protection Mode: open every step (App info, permissions, accessibility, overlay, unknown apps). Nothing crashes.
   Tick two steps, close the app fully, reopen: the ticks are still there.
2. OCR, English and Hindi: pick a gallery screenshot, take a camera photo, and share an image from the gallery to
   LoanGuard. Edit the text in the preview, then Analyse. A blank image and a corrupt file show a friendly error.
   Afterwards no new image is in the gallery or Downloads, and none is in the app's storage.
3. Airplane mode with the app already installed (never uninstall on the vivo): run OCR on an English and a Hindi
   screenshot. It works with no network.
4. Languages: switch English, Hindi, Telugu from the header. Close and reopen: the choice stays. Devanagari and Telugu
   show without boxes. Set the phone's font size to large: the main screens (Link Guard result, Device Scan, Evidence,
   Protection Mode, OCR preview) do not clip.
5. Voice, in airplane mode: Listen and Stop on a High result and in Protection Mode in English, Hindi and Telugu.
   Expected on this phone: English and Telugu speak; Hindi shows "An offline voice for this language is not
   installed" with a settings button. Note which voices are installed.
6. Regression: WhatsApp capture of a real threat notification; the 12 benign notifications above; Device Scan
   (DemoLoan High; PhonePe and Paytm not High); evidence save; PDF export and its "What to do next" page; biometric
   lock.
7. Performance: `tools/measure.sh`, then the overnight battery test with the phone unplugged and one controlled idle
   period. Note the Android version, build number, and the battery percentage at the start and at the end.

## Overnight battery test (Day 7, M2; the team lead runs it, nothing is claimed until then)

Use the build that is already installed (update it only with `adb install -r`, never uninstall). Phone unlocked to
start, then left alone.
1. In the evening, charge the phone to at least 80% and unplug it. Note the time and the battery % (Settings > Battery).
2. Check that LoanGuard's notification access is ON (Settings > Notifications > Device and app notifications, or
   open LoanGuard: Evidence shows whether capture is on).
3. With the phone connected by USB for a moment, reset the counters, then unplug again:
   `adb -s <device-serial> shell dumpsys batterystats --reset`
   (This resets only Android's battery statistics, not any app data.)
4. Leave the phone overnight (at least 6 hours) with Wi-Fi/data as you normally use them, screen off, no charging.
   Note any messages that arrived (count only).
5. In the morning, before charging: note the time and the battery %. Connect USB and save the report on the computer:
   `adb -s <device-serial> shell dumpsys batterystats --charged com.yukthi.loanguard > battery-loanguard.txt`
   and the summary for the whole phone:
   `adb -s <device-serial> shell dumpsys batterystats --charged | grep -E "Estimated power use|Computed drain|Capacity" > battery-summary.txt`
   (These files can contain app names but no message text. Keep them out of git.)
6. Record in MEASUREMENTS.md: hours unplugged, battery % at start and end (whole phone), and the
   "Estimated power use (mAh)" line for LoanGuard's UID, if present. Write NOT MEASURED for anything not read.

## Day 7 user checks (vivo I2304, phone unlocked, done by the team lead)
Install the provisional release APK over the existing app: `adb install -r builds/LoanGuard-day7-provisional-release.apk`
(same debug signing key as the debug build, so `-r` keeps your data; never uninstall and never clear data, which would
delete your evidence). Check its SHA-256 against `builds/SHA256SUMS.txt` first.

- [ ] The same Telugu screenshot that failed before: it must show "may be read wrong" or "cannot be read", and never
  a calm verdict. Then 3 other Telugu, 3 English and 3 Hindi screenshots; note which read well and which do not.
- [ ] A WhatsApp-compressed English scam screenshot: still readable and analysed.
- [ ] Share an image into LoanGuard from WhatsApp and from the gallery; take a camera photo; cancel in the middle of a read.
- [ ] Day 6 regressions: WhatsApp capture of a real threat; the 12 benign notifications (none saved); Device Scan;
  evidence save; PDF export with the complaint page; biometric lock.
- [ ] Device Scan (Day 7): each card says where the app came from; "What this scan can and cannot tell you" is shown;
  payment apps such as PhonePe, Paytm, Google Pay or BHIM installed from Play show at most "Review permissions";
  note any app from the vivo App Store (LoanGuard does not recognise that store, so it shows "installed by another app").
- [ ] Evidence (Day 7): "Export for checking (JSON)" shows the warning, saves to Downloads; on a computer
  `python3 tools/verify_evidence.py <file> --head <hash shown on screen>` says OK. Keep the file private: it is not encrypted.
- [ ] Link Guard (Day 7): a message asking for a UPI PIN, or asking to install AnyDesk, is not Low.
- [ ] Release APK size and launch: the app opens (the earlier 23 MB release build crashed at launch; the fixed one is
  30,031,631 bytes).
- [ ] Read the `tools/measure.sh` command list in NOTES.md (M2). Only after you agree, run it on the vivo; then start
  the overnight battery test (section above).
- [x] The exact OCR text from your Telugu screenshot is in `app/src/test/resources/ocr/user_device_telugu_ocr_output.txt`
  (done before M1).
- [ ] Check the Reskilll portal instructions for the APK requirements (signed with what? debug-signed accepted? size
  limit?) and tell Claude Code what they say. Until then the APK is provisional.
- [ ] Language switch English, Hindi, Telugu on the main screens, and font scale 1.3 and 2.0 (tab labels stay on one line).

## Day 8 battery test (vivo I2304, team lead only; nothing is claimed until it is run)

These steps only read battery statistics. They do not clear app data, uninstall anything or touch evidence.
`batterystats --reset` resets the phone's battery statistics, not LoanGuard.
`<device-serial>` is the phone's serial as shown by `adb devices`.

1. Install the final release APK with `adb install -r` (keeps data). Open LoanGuard once.
2. Make sure notification access is on for LoanGuard.
3. Charge to 100%, then run:
   `adb -s <device-serial> shell dumpsys batterystats --reset`
4. Unplug. Note the time and the battery %.
5. Use the phone normally for 8 hours or more, screen mostly off. Note any messages received.
6. Reconnect and run:
   `adb -s <device-serial> shell dumpsys batterystats --charged com.yukthi.loanguard > battery_day8.txt`
7. Write these into MEASUREMENTS.md:
   - the length in hours;
   - the battery % drop for the whole phone;
   - the "Estimated power use (mAh)" line for the app, if present.

   If the line is not there, write "not reported".

## Day 8 user checks (vivo I2304, after the final release APK is installed with install -r)

- [ ] Link Guard: a High risk example shows the verdict, one sentence and "What to do now". "Why this result?" is
      closed; opened, it shows "Technical score: N of 100. This is not a probability."
- [ ] A harmless message shows "No obvious warning signs" with the line that this does not mean the message is safe.
- [ ] A blurry or unreadable screenshot shows "Unable to assess".
- [ ] At Settings font size largest: tab labels wrap, nothing is cut off on Link Guard, Device Scan and Evidence.
- [ ] Device Scan: "Apps that need attention: N", High first. "Details" opens.
- [ ] DemoLoan with nothing allowed shows "Be careful". With contacts and SMS allowed it shows "High risk".
- [ ] Evidence: "Delete all" is greyed out while an export runs. "Copy this export's hash" shows "Hash copied".
- [ ] TalkBack on: the verdict is read as one phrase. "Why this result?" says expanded or collapsed.
- [ ] Your real evidence is still there after the update.
- [ ] Regression from Day 7:
  - [ ] the Telugu screenshot that failed (the gate is shown and the Analyse button is greyed out);
  - [ ] English and Hindi screenshots;
  - [ ] the camera;
  - [ ] sharing a message to LoanGuard.
- [ ] A real threat arriving on WhatsApp is saved. The 12 benign notifications are not saved.
- [ ] Device Scan: PhonePe, Paytm, Google Pay and BHIM are not shown as High risk for their access alone.
- [ ] Type `https://bit.ly/abc123` into the screenshot text box and analyse it. A result appears; it is not blocked.
- [ ] A short threat sentence in English, Hindi and Telugu is flagged. Use your own wording.
- [ ] Biometric or screen lock still guards the Evidence tab.
- [ ] Font size Large and Largest, all three languages. Note anything cut off.
- [ ] Run `tools/measure.sh` only after reading its printed command list. Start the overnight battery test
      (above).

## Day 8 fee fix (only after the team lead approves installing `LoanGuard-day8-fee-release.apk` with install -r)

- [ ] Type "Your ₹35,000 loan is ready. Pay a ₹750 release charge before receiving the funds." It gives Be careful
      ("a fee asked before the loan").
- [ ] Type the same message without the ₹ signs. Same result.
- [ ] Hindi fee demand ("...पैसे मिलने से पहले ₹350 जमा करें।"), typed and as a screenshot: both give Be careful.
      The screenshot text shown in the box stays as read (it may show "श350"). That is expected.
- [ ] A fee that is deducted from the loan ("...processing fee will be deducted from the amount we send you")
      is NOT flagged as a fee asked before the loan.
- [ ] An ordinary bill reminder ("Pay before 22 Dec to avoid a late charge") is not flagged.
- [ ] Re-check the earlier English and Hindi demo screenshots: still High risk.
- [ ] Your real evidence is still there after the update. Notification access is still on.

## Day 8 Telugu threat fix (only after the team lead approves installing `LoanGuard-day8-te-release.apk` with install -r)

- [ ] From a second phone, send this on WhatsApp: "ఈరోజు అప్పు తీర్చకపోతే నీ వ్యక్తిగత ఫోటోలను మీ బంధువులకు
      పంపిస్తాం." One new record appears in Evidence, and it is in the exported PDF and JSON.
- [ ] Send a harmless Telugu message with photos and relatives ("నీ పెళ్లి ఫోటోలను మీ బంధువులకు పంపిస్తాం.").
      No record.
- [ ] Repeat the English and Hindi test threats. Both are still saved.
- [ ] Repeat the fee checks above (the v5 APK contains the fee fix).
- [ ] Your real evidence is still there after the update. Notification access is still on.

## Day 9 setup guide and Threat Shield status (only after the team lead approves installing `LoanGuard-day9-onboarding-release.apk` with install -r)

Do not uninstall or clear data on the vivo. Compare the APK's checksum with `builds/SHA256SUMS.txt`, and its package and
signing certificate with the installed app, before installing.

- [ ] Install over the current app (`adb install -r`). Open it: no setup screen appears. Your language, evidence count
      and chosen apps are unchanged.
- [ ] Under the header, the Threat Shield line matches reality: "on for chosen apps" if access is on and at least one
      app is ticked in Evidence > Apps to watch; "no apps chosen" if none is ticked; "off" if access is off.
- [ ] Tap the line: one short dialog with one action. Close it. It does not come back on its own.
- [ ] Language menu > **Setup guide**: the three steps open. Go through them and tap "Start using LoanGuard".
      Nothing changed (language, evidence count, chosen apps, notification access).
- [ ] Turn notification access off in Android settings, come back: the line says "off" without restarting the app.
      Turn it back on, come back: "connecting…" briefly, then the earlier state.
- [ ] Restart the phone. Open LoanGuard: the line shows the right state again. Note whether it ever says
      "not connected" (the emulator could not show it; vivo may).
- [ ] Spare phone, or only after an approved reinstall: install the APK from a file manager or browser download.
      The setup guide appears. On step 2, open notification settings; if the LoanGuard switch is greyed out, come
      back: the "Allow restricted settings" hint and "Open app info" appear. Follow them and turn access on.
- [ ] Re-run the still-pending v5 checks ("Day 8 fee fix" and "Day 8 Telugu threat fix" above).

## Day 10 stabilisation (only after the team lead approves installing `LoanGuard-day10-stabilize-release.apk` with install -r)

Nothing below has been run on the vivo. Do not uninstall or clear data. Compare the APK's SHA-256 with
`builds/SHA256SUMS.txt` (`8bcf3c06...a290`) and its signing certificate with the installed app before installing.

- [ ] `adb install -r`: no setup guide; language, evidence count, chosen apps and notification access unchanged;
      Evidence chain check still "verified".
- [ ] Type each, then send each as a screenshot (Pick screenshot): expected "Be careful", fee asked before the loan:
      - "Your 45000 loan is ready. Deposit 650 before the amount is released."
      - "The approved credit amount will be transferred after you pay the activation charge of ₹450."
      - "Pay ₹800 before receiving the loan." (also note what the preview shows for ₹ on the vivo)
- [ ] "Personal loans available up to ₹2 lakh. Apply today to check your eligibility.": "No obvious warning signs"
      with "No obvious warning signs were found..." (not "does not look like a loan offer").
- [ ] Screenshot of `https://bit.ly/demo123`: if the preview shows "https://bit. ly/demo123", the text is not changed
      by itself, "Use this link" appears, tapping it puts `https://bit.ly/demo123` in the box, and Analyse gives
      "Some minor warning signs" naming the link. If the preview shows the link without a space, Analyse is allowed.
      A link fixed by hand is also analysable.
- [ ] Typed `https://bit.ly/demo123` and a `@`-userinfo link: "Some minor warning signs", no "What to do now" button.
- [ ] The five benign inputs from the earlier run (Aadhaar and PAN documents; pending repayment by tomorrow; EMI of
      ₹2,450 due 25 December; "Never pay an advance fee to receive a loan. Do not share your OTP with anyone.";
      `https://example.com?email=test@example.com`): all "No obvious warning signs"; the e-mail URL stays 0/100.
- [ ] Threat Shield on WhatsApp: the same 4 synthetic threats are saved (4 of 4) and the same 5 harmless messages are not
      (5 of 5), in English, Hindi and Telugu.
- [ ] Device Scan: DemoLoan Be careful, High risk with Contacts and SMS; ordinary apps under "Review permissions".
- [ ] Evidence: save, PDF export, JSON export checked with `tools/verify_evidence.py --head`, copy hash.
- [ ] Telugu UI at the largest font size: the "Some minor warning signs" result and the link suggestion are readable.

## Day 11 polish (team lead, on the vivo, only after approving an install)

Nothing below has been run on the phone. Use synthetic messages only.

- [ ] Buttons at normal and largest font, in English, Hindi and Telugu: Pick screenshot, Take photo, Re-scan, Review
      app, Open Protection Mode, What to do now, Listen, Save as evidence, Export for checking (JSON), Copy hash
      buttons. Each enabled one has a light teal fill and a teal border and is clearly tappable; Analyse with an empty
      box, Analyse blocked by the picture check, and Export with no records still look disabled.
- [ ] Evidence: the "Export and check" section shows "Chain check passed just now..." with records, "Chain check not
      run yet: there are no saved records." when empty; the privacy line is visible without expanding; "Technical
      integrity details" starts closed and stays open after rotation; PDF and JSON export (JSON checked with
      `tools/verify_evidence.py --head`); both copy buttons; Delete all; the tab locks again after leaving it.
- [ ] "Your loan repayment of Rs 3,000 is due tomorrow. Please pay on time to avoid late charges." and "Never pay an
      advance fee to receive a loan. Do not share your OTP with anyone.": "No obvious warning signs", and "Why this
      result?" says "This message mentions a loan but names no bank, NBFC or app..." (not "Offers a loan...").
- [ ] Screenshot of `https://bit.ly/demo123` read as `https://bit . ly/ demo1 23` (or similar): the preview shows
      "Possible correction..." with `https://bit.ly/demo123`; the text is not changed until "Use this in the text box"
      is tapped; then Analyse works and gives "Some minor warning signs" naming the link.
- [ ] Rupee: a screenshot of "Pay ₹800 before receiving the loan." Note exactly what the preview shows (₹ missing,
      "7800", or correct). Either way the result is "Be careful"; correct the amount by hand in the box if it is wrong.
- [ ] Threat Shield 4 of 4 saved and 5 of 5 ignored (en, hi, te); Device Scan DemoLoan; in-place install over the Day 10
      build keeps language, evidence and chain.
