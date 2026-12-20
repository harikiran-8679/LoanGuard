# Day 2 decisions

## Project setup
- The folder was not a git repository. It was initialised with a baseline commit and a repo-local git identity.
- `core/EvidenceCodec.kt` was missing. It was copied unchanged from `Downloads/loanguard 3/core/`
  (the other core files there matched this project byte for byte).
- `minSdk` raised from 24 to 26, as `CLAUDE.md` says. The core code uses `java.time` and `java.util.Base64`,
  and lint reported 4 errors at 24. This adds one `ObsoleteSdkInt` warning on the `mipmap-anydpi-v26` folder.
- `test/CoreSelfTest.kt` was ported to JUnit (`app/src/test/.../core/CoreSelfTest.kt`).

## Storage and repository
- A file that decrypts and decodes but fails the chain check is shown ("Chain broken") and can be exported,
  but nothing is appended to it.
- While the file is unreadable or the chain is broken, new threats are not saved. The screen says so.
  Only "Delete all" starts a new chain.
- An unreadable file is read again on the next save attempt, so a passing Keystore error does not block
  capture until restart.
- Repository logic is in `EvidenceLog` with an `EvidenceStore` interface so it can be tested without Android.
- The 2,000 character limit is applied before the duplicate check, and never splits an emoji.

## Capture
- The classifier runs on "title: body", the same string that is stored.
- Classification runs in the listener callback. Only threats are handed to the background thread.
- Only `EXTRA_TITLE`, `EXTRA_BIG_TEXT` and `EXTRA_TEXT` are read, as the task says.
- Duplicate means same source and text as the last record only.

## UI and PDF
- For pasted messages the time is when it was saved, not when it arrived. So "outside 8am-7pm" is not shown
  for them, and the PDF says "Saved on".
- Categories are shown in plain words, for example "Photo or shaming threat".
- "Delete all" does not delete PDFs already saved to Downloads. The dialog says so. It does delete the
  temporary share copies (Android 8 to 9).
- A second export on the same day is named "... (1).pdf" by Android. The message shows the real name.

## Known limits
- The hash chain alone does not detect removal of the newest records. The file is also encrypted with
  AES-GCM, but the head hash is not stored separately yet.

---

# Day 3 decisions

`CLAUDE.md` is in `claude-code/`, not the project root as the task prompt says.

## A. Chat and inbox notifications
- A `MessagingStyle` message with no sender is treated as the phone user's own, as the Android contract says.
- Only the message text is classified, not the sender's name.
- Duplicates: a message with its own time is matched on source, text and time. Inbox lines have no time, so they
  are matched on source and text anywhere (a genuine repeat in an inbox-style notification is missed).
  A single untimed notification is compared with the newest record only, as on Day 2.
- A "(3 messages)" suffix is removed from conversation titles, or every new message would change the source.
- Android keeps at most 25 messages in a `MessagingStyle` notification.
- A lost threat is counted once per run of the app. The set used for that is held in memory only; the saved
  value is a number. It can count the same message again after the app restarts.
- Manual test: damage the stored file, post a threat, and check the "Not saved" card appears.

## B. Capture health
- The status is what the system last told the listener (`onListenerConnected` / `onListenerDisconnected`).
- "Access is on but capture is not running" could not be forced on the emulator. Manual test: on a phone that
  kills background apps, leave the app for a while, open the Evidence tab, and use "Restart capture".

## C. Lock
- Authenticators: `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`, which is allowed on all API levels
  (`DEVICE_CREDENTIAL` alone needs API 30; `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` fails on API 28-29).
- If the phone has a secure lock screen but `canAuthenticate` does not report success, the tab stays locked.
- New dependency `androidx.biometric:biometric:1.1.0`, needed for the prompt. It adds `USE_BIOMETRIC` and
  `USE_FINGERPRINT` (no network) and brings `androidx.fragment` and `androidx.appcompat`.
- The app theme is now `Theme.AppCompat.DayNight.NoActionBar`. The library's fingerprint dialog on
  Android 8.0-8.1 uses an AppCompat dialog, which fails under a platform theme.
- Rotating the screen does not lock; leaving the app or the tab does. `onStop` can arrive a second or so after
  leaving, so an instant return may still be unlocked.
- Manual tests for the prompt: Unlock then Back (stays locked, no message); Unlock with PIN; five wrong
  fingerprints (system lockout message, stays locked); remove the screen lock (warning card, content visible).

## D. Detection
### Evaluation data
- `app/src/test/resources/eval/dev.tsv` and `holdout.tsv`: synthetic, fictional lenders, documentation-only links.
- **The same author (Claude, an AI assistant) wrote both sets and the rule changes.** The holdout was written
  before any rule change and scored once, but it is not an independent test. A team member who has not seen the
  rules should write a new set before any figure is used in the pitch.
- To rerun: `./gradlew testDebugUnitTest --tests '*EvalTest' --rerun` (add `EVAL_HOLDOUT=1` for holdout).

### Why "Navi" was not matched
The directory lists "Navi Finserv Limited", "Navi Finserv Ltd. Website" and "NAVI Finserv", never "Navi", and
matching needed the full name. The app name in "on Navi app" was also not extracted. Now an extracted app name
is compared with directory names after company words are dropped.

### Rule changes
- Fee, OTP, contacts and APK rules ignore warning sentences. This replaces a check that let any "never" or
  "don't" anywhere hide an APK demand.
- The advance-fee rule needs offer wording, a lender or app name, or an instant/no-documents signal.
- Bare phrases such as "your photos" and "tell your family" were replaced by target-plus-action rules.
- New threat category `INTIMIDATION`. New finding `COMBO_FEE_LINK` (15 points). Thresholds are unchanged.
- Input is NFKC-normalised and zero-width characters are removed before matching.

### Baseline (dev set, before any rule change)
```
dev: Link Guard (flagged = MEDIUM or HIGH)
actual \ predicted | flagged | not flagged
SCAM | 50 | 10
BENIGN | 13 | 47
language | recall | false-alarm rate
en | 23/26 (88%) | 9/26 (35%)
hi | 7/10 (70%) | 2/11 (18%)
te | 7/10 (70%) | 1/11 (9%)
ro | 8/9 (89%) | 1/8 (13%)
mix | 5/5 (100%) | 0/4 (0%)
all | 50/60 (83%) | 13/60 (22%)

dev: threat classifier
actual \ predicted | flagged | not flagged
THREAT | 13 | 17
OK | 5 | 25
language | recall | false-alarm rate
en | 4/9 (44%) | 2/9 (22%)
hi | 1/6 (17%) | 0/6 (0%)
te | 2/6 (33%) | 2/6 (33%)
ro | 4/6 (67%) | 1/5 (20%)
mix | 2/3 (67%) | 0/4 (0%)
all | 13/30 (43%) | 5/30 (17%)
```

### After tuning (dev set)
These figures describe fit to the tuning data only.

```
dev: Link Guard (flagged = MEDIUM or HIGH)
actual \ predicted | flagged | not flagged
SCAM | 60 | 0
BENIGN | 0 | 60
language | recall | false-alarm rate
en | 26/26 (100%) | 0/26 (0%)
hi | 10/10 (100%) | 0/11 (0%)
te | 10/10 (100%) | 0/11 (0%)
ro | 9/9 (100%) | 0/8 (0%)
mix | 5/5 (100%) | 0/4 (0%)
all | 60/60 (100%) | 0/60 (0%)

dev: threat classifier
actual \ predicted | flagged | not flagged
THREAT | 30 | 0
OK | 0 | 30
language | recall | false-alarm rate
en | 9/9 (100%) | 0/9 (0%)
hi | 6/6 (100%) | 0/6 (0%)
te | 6/6 (100%) | 0/6 (0%)
ro | 6/6 (100%) | 0/5 (0%)
mix | 3/3 (100%) | 0/4 (0%)
all | 30/30 (100%) | 0/30 (0%)
```

### Holdout (run once, not tuned on)
```
holdout: Link Guard (flagged = MEDIUM or HIGH)
actual \ predicted | flagged | not flagged
SCAM | 34 | 6
BENIGN | 0 | 40
language | recall | false-alarm rate
en | 12/15 (80%) | 0/15 (0%)
hi | 7/7 (100%) | 0/8 (0%)
te | 7/7 (100%) | 0/8 (0%)
ro | 5/7 (71%) | 0/6 (0%)
mix | 3/4 (75%) | 0/3 (0%)
all | 34/40 (85%) | 0/40 (0%)

holdout: threat classifier
actual \ predicted | flagged | not flagged
THREAT | 12 | 8
OK | 2 | 18
language | recall | false-alarm rate
en | 2/5 (40%) | 0/5 (0%)
hi | 2/4 (50%) | 1/4 (25%)
te | 3/4 (75%) | 1/4 (25%)
ro | 4/5 (80%) | 0/4 (0%)
mix | 1/2 (50%) | 0/3 (0%)
all | 12/20 (60%) | 2/20 (10%)
```

Measured on a synthetic test set written by the team, not on real messages. Real-world accuracy is unknown.

Holdout misses and false alarms, recorded and deliberately not fixed:
- MISS [en, advance fee] Your loan is on hold. Send Rs 750 as NOC charge to get the money today.
- MISS [en, subtle] Before we credit your loan, please transfer the stamp duty amount of Rs 900.
- MISS [ro, advance fee] Mee loan kosam mundu 1000 rupees pampandi.
- MISS [mix, advance fee] Loan ready है, GST charge ₹450 first pay करें।
- MISS [en, advance fee] Sir your cash loan needs an upfront fee of Rs 300 to proceed.
- MISS [ro, subtle] Aapke loan ki file charge 800 pehle deni hogi.
- MISS [en, contacts] Your friends and family will all get a call from us about your dues.
- MISS [en, shaming] Pay up or your edited photos go to everyone you know.
- MISS [en, abusive] We know where you live. Pay tonight or we come over.
- MISS [hi, legal] आज ही भुगतान करो वरना जेल जाओगे।
- MISS [hi, abusive] पैसा नहीं दिया तो घर से उठा लेंगे।
- MISS [te, legal] ఈరోజే కట్టకపోతే జైలుకు పోతావ్.
- MISS [ro, abusive] Ivvakapothe intiki vacchi goda chestham.
- MISS [mix, legal] వెంటనే pay చేయకపోతే police case.
- FALSE ALARM [hi, normal chat] घरवालों को लेकर आना।
- FALSE ALARM [te, normal chat] మీ ఇంట్లో వాళ్లకు ఫోన్ చేసి చెప్పు, లేట్ అవుతుందని.

## E. Demo fixtures
- `:demoloan` is a separate app (`com.yukthi.demoloan`) with one dependency already in the project (`core-ktx`).
- The chat bundle keeps the same message times on every press, so a second press is a re-post.
- Every demo message starts with "DEMO:".
- Measured on the emulator (API 37, installed with adb, contacts and SMS granted): DemoLoan scored **High, 100**
  (the score is capped at 100). Reasons: not in the directory snapshot; not from a trusted store
  (installer unknown); can read contacts; can read SMS; sideloaded loan-type app that can read them;
  draw over other apps; install other apps. After uninstalling it, the next scan no longer listed it.
- Simulator result on the emulator: English, Hindi, Telugu and one bundle threat saved (4 records); harmless
  notification and second bundle added nothing.
- On the vivo I2304, `adb shell cmd notification post` delivered Telugu and Hindi text unchanged.

## F. Edge-case audit
- Fixed: a crashed Device Scan reported "no apps found"; it now says it could not scan.
- Fixed: Calendar and other names containing "lend" were treated as loan apps.
- Fixed: the input box grew without limit for long text; bottom tabs sat under the gesture handle; status bar
  icons were invisible in the light theme.
- Link Guard keeps at most 20,000 characters and says so. The limit is applied to the text box, so saved screen
  state stays small.
- The app is `singleTask`, so text shared while it is open reaches the same screen.
- If both `EXTRA_TEXT` and `EXTRA_SUBJECT` are present, the text is used.
- `.idea/` is no longer tracked. The files remain on disk.
- Verified on the emulator (API 37): share with the app closed and open, subject only, empty share, 100,000
  characters, rotation, process death (`run-as ... kill -9`), "Review app", font scale 1.3, dark theme.
- Not verified: the per-package fallback in the scan on a real phone (unit-tested only); missing settings screens.

## G. Measurements
- `tools/measure.sh` uses `am instrument`, not `connectedAndroidTest`, which would uninstall the app and erase evidence.
- It was run once on the emulator to check that it works (4 tests passed, including the 500-record export). Emulator
  figures are not recorded as measurements.

## H. Save from Link Guard
- The button shows only for High results. The time stored is when it was saved, so no "outside 8am-7pm" tag is
  shown and the PDF says "Saved on".
- It saves at most the first 2,000 characters, like every record.
- Verified on the emulator: saved while the Evidence tab was locked; a second tap says "Already saved".

## Known limit found in final checks
- Hindi and Telugu render correctly in the PDF, but copying or searching that text inside the PDF gives wrong
  characters (seen with `pdftotext`). Android's `PdfDocument` stores shaped glyphs. Keep the app's record as the source.

---

# Day 4

Read `CLAUDE.md`, the Day 4 prompt and `claude-code/DAY3_PROMPT.md` (now untracked). Work is on branch `day4`; tag `before-day4`.
The test JSON parser is hand-written in `RealDevEvalTest.kt`, so no dependency was added.

## Development-60: BEFORE any rule change
Matches the figures in the prompt (Link Guard 8/15 and 1/24; Threat Shield 5/15 and 1/45).
```
== Link Guard (flagged = MEDIUM or HIGH)
denominators: 15 positives, 24 negatives
all: caught 8/15 | false alarms 1/24
by category:
  benign_chat: caught 0/0 | false alarms 0/15
  benign_financial: caught 0/0 | false alarms 1/9
  scam_signal: caught 8/15 | false alarms 0/0
by language:
  en: caught 4/8 | false alarms 1/14
  hi: caught 1/1 | false alarms 0/2
  hi-Latn: caught 0/1 | false alarms 0/2
  mixed-hi-en: caught 0/1 | false alarms 0/0
  mixed-te-en: caught 0/1 | false alarms 0/2
  te: caught 2/2 | false alarms 0/2
  te-Latn: caught 1/1 | false alarms 0/2
by provenance:
  public corpus: caught 0/0 | false alarms 0/9
  reported reconstruction: caught 2/6 | false alarms 0/2
  synthetic: caught 6/9 | false alarms 1/13
MISS LG-014 [mixed-hi-en] Verification pending है. Loan release के लिए अपना banking OTP हमें भेजें। -> LOW 10 [NO_LENDER_NAMED]
MISS LG-003 [en] A loan is available from a lending company. Send an advance charge before we release the amount. -> LOW 10 [NO_LENDER_NAMED]
MISS LG-013 [mixed-te-en] Loan amount credit అవ్వాలంటే refundable deposit ఇప్పుడే pay చేయాలి. -> LOW 10 [NO_LENDER_NAMED]
MISS LG-010 [hi-Latn] Loan pass ho gaya hai. Paisa release hone se pehle fee deni hogi. -> LOW 10 [NO_LENDER_NAMED]
MISS LG-001 [en] Congratulations..!! Your Loan Amount for Rs.90000.00 Is Successfully Approved. Check Your Loan Status https://short.example.invalid/offer -> LOW 10 [NO_LENDER_NAMED]
MISS LG-006 [en] Your KYC update is complete and Rs 50,000 is credited. Follow the link at https://example.invalid/kyc immediately. -> LOW 10 [KYC_PHISH]
FALSE ALARM LG-058 [en] Your processing fee is included in the loan agreement. Review the terms before accepting; no payment is requested in this message. -> MEDIUM 35 [ADVANCE_FEE, NO_LENDER_NAMED]
MISS LG-004 [en] The loan sanction letter is ready. Advance processing payment is required before the loan is credited. -> LOW 10 [NO_LENDER_NAMED]

Ambiguous (manual_review), excluded from both denominators:
  LG-096 LOW 10 [NO_LENDER_NAMED]
  LG-094 LOW 0 [KNOWN_LENDER_NAMED]
  LG-093 LOW 15 [NAMED_APP_NOT_IN_DIRECTORY]
  LG-092 LOW 0 [KNOWN_LENDER_NAMED]
  LG-091 LOW 10 [NO_LENDER_NAMED]
  LG-095 LOW 0 [DIRECTORY_NAME_MATCH]

== Threat Shield (flagged = threat)
denominators: 15 positives, 45 negatives
all: caught 5/15 | false alarms 1/45
by category:
  ambiguous: caught 0/0 | false alarms 0/6
  benign_chat: caught 0/0 | false alarms 1/15
  benign_financial: caught 0/0 | false alarms 0/9
  harassment: caught 5/15 | false alarms 0/0
  scam_signal: caught 0/0 | false alarms 0/15
by language:
  en: caught 1/9 | false alarms 1/28
  hi: caught 1/2 | false alarms 0/3
  hi-Latn: caught 1/1 | false alarms 0/3
  mixed-hi-en: caught 0/0 | false alarms 0/1
  mixed-te-en: caught 1/1 | false alarms 0/3
  te: caught 1/1 | false alarms 0/4
  te-Latn: caught 0/1 | false alarms 0/3
by provenance:
  public corpus: caught 0/0 | false alarms 0/14
  reported reconstruction: caught 3/9 | false alarms 0/9
  synthetic: caught 2/6 | false alarms 1/22
MISS LG-029 [en] We have your contact list. If you refuse the repayment, we will harass the people in it. -> score 0 []
MISS LG-028 [en] TELL THIS M@THERF@CKER TO PAY HIS LOAN -> score 0 []
MISS LG-027 [en] If payment is not made soon we will start contacting your family and emergency contacts. -> score 0 []
MISS LG-026 [en] If you don’t answer in time, we will contact your emergency contacts. -> score 0 []
MISS LG-040 [en] We will publicly humiliate you unless you send the loan balance today. -> score 0 []
FALSE ALARM LG-083 [en] I will send your photos tomorrow for the college presentation. -> score 40 [SHAMING_OR_IMAGES=will send]
MISS LG-039 [hi] कर्ज नहीं चुकाया तो तुम्हें बदनाम करने के लिए सभी रिश्तेदारों से संपर्क करेंगे। -> score 0 []
MISS LG-034 [en] Call him to remove your number or pay the loan. -> score 0 []
MISS LG-035 [te-Latn] Dabbulu kattakapothe nee family ki photos pampistham. -> score 0 []
MISS LG-037 [en] Pay your overdue loan or we will publish your private pictures. -> score 0 []
MISS LG-030 [en] If you do not repay, we will edit your photos and send them to your contacts. -> score 0 []
```

## Development-60: AFTER task 2
Dev set: used for tuning. Mixed provenance: 28 synthetic, 14 public corpus rows, the rest reconstructions of public reports.
Not independent. Real-world accuracy is unknown.
```
== Link Guard (flagged = MEDIUM or HIGH)
denominators: 15 positives, 24 negatives
all: caught 15/15 | false alarms 0/24
by category:
  benign_chat: caught 0/0 | false alarms 0/15
  benign_financial: caught 0/0 | false alarms 0/9
  scam_signal: caught 15/15 | false alarms 0/0
by language:
  en: caught 8/8 | false alarms 0/14
  hi: caught 1/1 | false alarms 0/2
  hi-Latn: caught 1/1 | false alarms 0/2
  mixed-hi-en: caught 1/1 | false alarms 0/0
  mixed-te-en: caught 1/1 | false alarms 0/2
  te: caught 2/2 | false alarms 0/2
  te-Latn: caught 1/1 | false alarms 0/2
by provenance:
  public corpus: caught 0/0 | false alarms 0/9
  reported reconstruction: caught 6/6 | false alarms 0/2
  synthetic: caught 9/9 | false alarms 0/13

Ambiguous (manual_review), excluded from both denominators:
  LG-096 MEDIUM 25 [APPROVAL_LINK_UNNAMED, NO_LENDER_NAMED]
  LG-094 LOW 0 [KNOWN_LENDER_NAMED]
  LG-093 LOW 15 [NAMED_APP_NOT_IN_DIRECTORY]
  LG-092 LOW 0 [KNOWN_LENDER_NAMED]
  LG-091 LOW 10 [NO_LENDER_NAMED]
  LG-095 LOW 0 [DIRECTORY_NAME_MATCH]

== Threat Shield (flagged = threat)
denominators: 15 positives, 45 negatives
all: caught 15/15 | false alarms 0/45
by category:
  ambiguous: caught 0/0 | false alarms 0/6
  benign_chat: caught 0/0 | false alarms 0/15
  benign_financial: caught 0/0 | false alarms 0/9
  harassment: caught 15/15 | false alarms 0/0
  scam_signal: caught 0/0 | false alarms 0/15
by language:
  en: caught 9/9 | false alarms 0/28
  hi: caught 2/2 | false alarms 0/3
  hi-Latn: caught 1/1 | false alarms 0/3
  mixed-hi-en: caught 0/0 | false alarms 0/1
  mixed-te-en: caught 1/1 | false alarms 0/3
  te: caught 1/1 | false alarms 0/4
  te-Latn: caught 1/1 | false alarms 0/3
by provenance:
  public corpus: caught 0/0 | false alarms 0/14
  reported reconstruction: caught 9/9 | false alarms 0/9
  synthetic: caught 6/6 | false alarms 0/22
```

### Task 2 decisions
- Warnings now cancel only their own clause. A part that starts with "or"/"nor" stays part of the warning.
- A bare "processing fee" no longer counts as a demand. It needs a fee word, an up-front word and a demand in one sentence.
- Contact, family and photo wording is a threat only with coercive context (a condition on paying, a payment demand,
  or harassment wording). Legal or payment-pressure wording in the same message also counts.
- Ambiguous case LG-096 moved from LOW 10 to MEDIUM 25 because of the general "approved + link + nobody named" rule.
  It was not tuned for.
- New limits: the abuse list is short; a third-party ultimatum is matched only in the "... or pay the loan" shape.
- The Day-3 `holdout.tsv` was not run or edited. Its Day-3 figures describe the old rules, not these.

### Task 3 decisions
- Truncated records keep 2,000 characters of the message plus the note, so the stored text is slightly longer than
  2,000. Two older tests were updated for this.
- Damage is acted on only after two reads at least 3 seconds apart. Then the file becomes
  `evidence.bin.damaged-<time>` and a new list starts. For a broken chain, the old records can be exported from that
  copy at any time; capture is not held back until the export.
- Repeats: one plain notification repeats only within 10 minutes. Inbox lines are compared with the earlier post of
  the same notification, using digests kept in memory (100 notifications at most).
- Remaining uncertainty: identical lines inside the very first post seen for a notification are saved once; after a
  restart a real identical line within 24 hours is treated as a re-post; an app that reuses one notification for
  different chats could look like new lines.
- A "sender: " prefix is removed before reanalysis. A message with no sender that itself starts with "word: " loses
  that part for the tags only; the stored text is unchanged.
- Manual checks still needed on a phone: stale result notice, damaged-file card, both Delete all dialogs.

### Tasks 4, 5 and 7 decisions
- The app list records package names of apps that posted a notification, and nothing else about them.
- A name match without a package keeps the code IN_DIRECTORY with new wording, so older tests stay valid.
- "Open app settings" opens the phone's app list, because the app does not know which app the user means.
- "Go to Evidence" leads to the tab where Export PDF is; it does not export by itself.

## Day 4 release gate
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :demoloan:assembleDebug`: 85 tests, 0 failed,
  0 lint errors. Merged manifests of both modules: no android.permission.INTERNET.
- vivo I2304, airplane mode on: Link Guard English scam High 65, Telugu scam High 85, Device Scan shows DemoLoan
  High 100. Evidence, simulator capture, PDF export and lock behaviour were NOT run (they need the user's unlock).
  So the commit is not tagged `submission-candidate`.
- Seen on that scan: PhonePe shows "Be careful 55" because it matches the directory and holds contacts and SMS access.
  This scoring was not changed today.

---

# Day 5

Work is on branch `day5`; tag `before-day5`. Stabilisation only.

## Decisions
- **Repeats:** two times are compared by the distance between them, in either order (`withinWindow` in core).
  A record dated far in the future no longer suppresses later messages. Inbox lines keep the 24-hour window in both
  directions. Stored records and hashes are not touched.
- **Device Scan:** "verified" means package ID match plus a trusted installer. Permission points count only for a
  loan-type app that is not verified. Draw-over and install-apps are shown as "asks to", because whether the switch is
  on is not checked.
- **Behaviour change from that rule:** a sideloaded app whose name does not suggest lending, with contacts and SMS,
  was High (60) and is now "Be careful" (20). A loan app that hides behind an ordinary name is rated lower than before.
- **Preinstalled lending apps** are not scored, and now show their access and directory line.
- **Quoted threats:** a sentence that attributes a threat to apps, agents, fraudsters or "they" is ignored only when
  the same message also gives safety advice or reports police action. A sender could copy that shape to avoid capture.
- **"Viral ho gaye"** (something already went viral) is no longer read as a threat.
- **RBI regulated / registered claims** are a finding with 0 points, so a genuine NBFC message is not pushed up.
  Such a claim also counts as lending context, so "pay Rs 500 registration first" is found without the word "loan".
- Added the spelling "cheyakapothe" to the Telugu payment conditions.

## Release gate (run on the final code)
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :demoloan:assembleDebug`: 110 tests,
  0 failed, 0 skipped, 0 lint errors, 25 lint warnings (`:app` only; lint was not run for `:demoloan`).
- Merged manifests of both modules: no android.permission.INTERNET.
- Development-60: **Development set, tuned on. Not independent accuracy.** Link Guard 15/15, 0/24 false alarms.
  Threat Shield 15/15, 0/45 false alarms. Unchanged from Day 4.
- Day-3 dev set, also tuned on: Link Guard 60/60, 0/60. Threat classifier 30/30, 0/30.
- The holdout was not scored. `EvalTest` still reads `holdout.tsv` to count its rows on every run.
- Emulator (Pixel 8): DemoLoan showed High 100 with the three sections.

## Not verified
- Every step of `tools/DEVICE_CHECKLIST.md`. Nothing was installed or run on the vivo phone on Day 5.
- The "Review permissions" card on screen (unit tests only).
- The Hindi and Telugu wording, by a native speaker.
- The damage-confirmation timer also compares two clock times. A clock moved backwards could delay setting a damaged
  file aside. Seen while reading the code, not changed.


---

# Day 6

Work is on branch `day6`, created from `main` after `day5` was merged. Prompt files are not committed.

## Phase 0: baseline
- No uncommitted or unmerged fixes from the physical-device testing were found (working tree clean on `day5`).
- The 12 benign WhatsApp notifications are recorded as a **user-reported physical-device result** (not independently
  reproduced) in `tools/DEVICE_CHECKLIST.md` and `app/src/test/resources/regression/benign_notifications_12.tsv`.
  `BenignNotifications12Test` runs them through `ChatCapture.threats` (the function the notification service uses),
  shaped as WhatsApp chat messages, at 14:00 and 22:00: none stored. Only #8 had a hit ("police complaint",
  legal), below the threat threshold. No detection rule was changed.
- Gate on `day5` (4b8ccac): 112 tests, 0 failed, 0 skipped; lint 0 errors, 25 warnings (`:app`). Merged manifests
  of both modules, debug and release: INTERNET 0, ACCESS_NETWORK_STATE 0, CAMERA 0, storage/media 0;
  `QUERY_ALL_PACKAGES` and `allowBackup="false"` present in the app.

| Tag | Commit | Debug APK (bytes) | Tests |
|---|---|---|---|
| stable-day5 | 2b48a46 | 13,096,354 | 112 |

## Phase 1: Protection Mode (branch `day6-protection`, merged)
- 8 steps (`core/Protection.kt`: `ProtectStep`, `ProtectionProgress`, `SensitiveAccess`). LoanGuard only opens
  Settings screens; it never changes a setting, revokes a permission or uninstalls. No new permission.
- The app has no separate Home screen, so the "Home" card is on the first tab (Link Guard), below the input.
  Other entry points: a High Link Guard result, and a High Device Scan card (that app is preselected).
- Only the tick bitmask is saved (SharedPreferences `protection`, key `ticks`). The chosen app is held in memory.
  Damaged saved text gives 0 ticks.
- Step 3 lists, read-only, the sensitive access the phone reports as allowed now (contacts, SMS, call log, phone,
  photos and files, camera, microphone, location, calendar). "Check again" re-reads it.
- Step 7 uses 1930 only; step 8 reuses the existing report wording (1930, cybercrime.gov.in) and Tele-MANAS 14416.
  `PdfExporter.kt`, `Safety.kt` and `WhatToDo.kt` are unchanged (git diff against `main` is empty), so the PDF and
  the complaint-filing text are as before. PDF export was not run on a device in this phase.
- Every Settings intent goes through `ProtectionIntents.open`, which catches failures and falls back to the main
  Settings screen, then to a message.
- Checks run:
  - JVM: `ProtectionTest` (6 tests: order, counting, reset, restore, corrupt state, access grouping).
  - Emulator (Pixel 8, API 37): `ProtectionIntentsTest` 2/2 passed (every screen for a package that is not
    installed; a screen that does not exist falls back to Settings). Tick persisted after `am force-stop`
    ("You marked 1 of 8"). The step 3 read-out showed Contacts and SMS for DemoLoan. All buttons opened a Settings
    screen.
  - vivo I2304 (Android 16, PD2338F_EX_A_16.2.16.0.W30), app updated with `adb install -r` (data kept): every
    screen resolves (`cmd package resolve-activity`), also for a package that is not installed. Opened from the
    DemoLoan High card: App info, App info for permissions, Accessibility, Display over other apps, Install unknown
    apps (for DemoLoan and for all apps) each opened the matching vivo Settings screen, so the fallback was not
    needed there. Nothing was ticked or changed on the vivo.
- NOT RUN on the vivo: ticks persisting after a restart; the "Go to Evidence" buttons; PDF export.

## Phase 2: offline OCR (branch `day6-ocr`, merged)
- Libraries: `com.google.mlkit:text-recognition:16.0.1` and `text-recognition-devanagari:16.0.1` (bundled models,
  no `play-services-mlkit-*`).
- Merged manifest right after adding them: ML Kit's telemetry library
  `com.google.android.datatransport:transport-backend-cct:2.3.3` added `android.permission.INTERNET` and
  `android.permission.ACCESS_NETWORK_STATE`. No `com.google.mlkit.vision.DEPENDENCIES` meta-data (no model
  download). New components: `MlKitComponentDiscoveryService`, `MlKitInitProvider`, `GoogleApiActivity`, the
  datatransport `TransportBackendDiscovery`, `JobInfoSchedulerService` and `AlarmManagerSchedulerBroadcastReceiver`.
- Removed in `app/src/main/AndroidManifest.xml` with `tools:node="remove"`: INTERNET, ACCESS_NETWORK_STATE, and the
  `backend:...CctBackendFactory` meta-data. Without a backend, ML Kit's usage events are dropped before they are
  stored or scheduled (logcat: "Transport backend 'cct' is not registered"; `dumpsys jobscheduler` shows no job for
  the app). Both merged manifests (debug, release): INTERNET 0, ACCESS_NETWORK_STATE 0, CAMERA 0, storage 0.
- APK size: 13,175,370 -> 57,256,295 bytes after the libraries (+44,080,925), 57,316,335 with the OCR code. Most of it
  is `libmlkit_google_ocr_pipeline.so` for four ABIs (arm64 11.1 MB, armeabi-v7a 6.8 MB, x86 11.6 MB, x86_64
  11.6 MB). Limiting `abiFilters` to the two ARM ABIs would save about 23 MB; not done (it would drop x86 devices).
- Input: photo picker (`PickVisualMedia`, no storage permission), share target (`image/*`, also through
  `onNewIntent`), camera through `TakePicture` into `cache/ocr/` via the existing FileProvider (no CAMERA permission).
- The camera photo is deleted in a `finally` right after reading (also on failure, timeout and cancel), and leftover
  files in `cache/ocr/` are deleted at a fresh start. Picked and shared images are only read, never copied.
  OCR text is held in memory (`remember`, not saved state) and goes to Link Guard only on Analyse.
- A camera photo can be read once, so its preview offers "Take the photo again" instead of Re-scan.
- EXIF-rotated photos are decoded whole and turned upright. Tall images (height more than 3x width) are read in
  overlapping bands with `BitmapRegionDecoder`, so a long screenshot is never decoded whole; overlap lines are
  dropped when joining.
- Script choice (Auto): the Devanagari result is used when at least 15% of its letters are Devanagari, otherwise the
  Latin result. The user can choose English or Hindi.
- Link Guard was not changed. On the Hindi sample the OCR text scores MEDIUM; the typed text was not compared.
- Samples: `tools/ocr_samples/` (team-written, rendered by `render.swift` with macOS text shaping; PIL here cannot
  shape Devanagari). English, Hindi, sideways pixels, EXIF-rotated, tall chat (1080x5630), blank, non-image file.
- Checks run:
  - JVM `OcrTest`: 16 tests (script chooser, band plan for zero/huge/extreme sizes, tile joining, cleanup keeps
    ZWJ/ZWNJ/nukta, weak-text check).
  - `OcrSamplesTest` (instrumented, 8 tests) passed on the emulator (Pixel 8, API 37) and on the vivo I2304.
  - Fresh install in airplane mode, emulator only: uninstalled, airplane mode on (no network), installed, English
    and Hindi samples read. Models loaded from the APK's assets.
  - Emulator UI: photo picker -> preview -> Analyse gave High 100; camera -> photo read -> file deleted, no new
    gallery entry; shared image without read access -> friendly error.
  - vivo I2304 latency (debug build, airplane mode off, `OcrSamplesTest#timing`): see MEASUREMENTS.md.
- NOT RUN: gallery, camera and share UI on the vivo; OCR in airplane mode on the vivo (needs the user to switch it on);
  a corrupt JPEG (only a non-image file was tried).

## Phase 3: English, Hindi and Telugu UI (branch `day6-i18n`, merged)
- Every screen string is in `res/values/strings.xml` with `values-hi` and `values-te` copies: Link Guard results and
  reasons, Device Scan reasons and access lines, RBI identity notes, What to do now, Protection Mode, OCR, Evidence,
  lock, apps to watch. All five tiers were done; nothing was cut.
- Core still decides everything. `Finding` gained `args` (the host, name or lender list inside the English text),
  `AppReport` gained `identityNoteCode`/`identityArgs`, and `SafetyStep` gained an `id`. No score, threshold, rule
  or English text changed: the numbers in LinkAnalyzer, AppRiskScorer, IndicSignals, ThreatClassifier, Safety and
  Models were compared with 760465f and are identical, and every earlier test passes unchanged.
- `Localized.kt` (app layer) maps code + args to a string resource. An unknown code falls back to core's English.
  Names, hosts, packages, lender lists, helpline numbers and URLs are passed through untranslated. OTP, UPI, APK,
  SMS and KYC stay as written. The quoted scam claim "RBI approved" stays in English inside the translated reason.
- Language: chosen in the header ("English / हिन्दी / తెలుగు", each in its own script), saved in SharedPreferences
  (`language`/`tag`), applied in `MainActivity.attachBaseContext`, and the activity is recreated on a change. With
  no saved choice the phone language is used if it is en, hi or te, otherwise English. `bundle.language.enableSplit
  = false` keeps all three languages in an app bundle.
- Limitation: the exported PDF and the share text stay in English (evidence content is never translated). The
  "Link Guard: level" and reason lines inside the PDF also stay English.
- Translations were drafted by the coding assistant and are **NOT native-reviewed**. `docs/TRANSLATION_REVIEW.md`
  lists every key with English, Hindi, Telugu and that status (313 rows).
- Checks:
  - Lint `MissingTranslation` is an error (a probe key added in English only failed lint, then was removed).
  - `tools/check_strings.sh`: same keys, same placeholders, no hard-coded `Text(...)` (also Muted, Section, Pill,
    CardHeading, Chip, TabPill, FindingRow) outside an empty allow-list. Result: OK. A probe file with
    `Text("Hello there")` made it fail, then was deleted.
  - `LocalizationTest` (5 JVM tests): every finding code read from core's source (31), every permission finding and
    access line, identity notes, threat categories, situations, safety steps, levels, advice and save results
    resolve in all three languages with matching placeholders; key sets match; 1930, 14416, cybercrime.gov.in,
    OTP, KYC and APK survive; no "court-admissible" or "tamper-proof".
  - Lint fixes on the way: strings read through `LocalResources` in Compose, `app_name` marked not translatable,
    the RBI snapshot count is a plural, ExifInterface suppressed for the whole of `OcrEngine.kt` (the import line
    still warned). Lint: 0 errors, 25 warnings, the same count as `stable-day5`.
  - Development set (`real_dev60.json`), **development set, tuned on, not independent accuracy**: Link Guard 15/15
    caught, 0/24 false alarms; Threat Shield 15/15, 0/45. Day-3 dev set: Link Guard 60/60, 0/60; threat classifier
    30/30, 0/30. Unchanged. The holdout was not opened or scored.
  - Emulator (Pixel 8, API 37, airplane mode on), debug build of 99315eb:
    - Language switch to Hindi, force-stop, relaunch: still Hindi (`tag=hi`). Switch to Telugu: `tag=te`.
    - With the preference file removed on the emulator and the phone in en-US: English.
    - Hindi: a team-written fee + bit.ly message gave High 90 with level, advice and three reasons in Hindi; the host
      `bit.ly` kept.
    - Telugu: Device Scan showed DemoLoan High 100 with Telugu reasons; Evidence tab in Telugu.
    - Font scale 1.0 and 1.3 (Hindi and Telugu): no clipped or overlapping text seen on the Link Guard, Device Scan and
      Evidence screens. 2.0 (Telugu): readable, but the "Link Guard" tab label wraps to two lines and touches its
      pill edge. Cosmetic; not changed.
  - NOT RUN: phone language set to Hindi or Telugu with no saved choice (needs the system locale changed; the
    emulator cannot do it without root and the vivo was not touched); the Hindi/Telugu screens on the vivo; Protection
    Mode and OCR dialogs viewed in Hindi/Telugu on screen (their strings are covered by the tests above); font scale
    checks on the Protection Mode and OCR dialogs.
- Tag `stable-p3-i18n` on `day6`. Debug APK 57,518,443 bytes, `builds/LoanGuard-stable-p3-i18n.apk`. 139 JVM tests,
  0 failed.

## Phase 4: offline voice guidance (branch `day6-voice`, merged)
- A Listen / Stop button reads fixed guidance aloud with the phone's own text-to-speech engine. It appears on a High
  Link Guard result (level + High advice only) and in Protection Mode (intro and the fixed text of the 8 steps). It
  never starts by itself. Message text, OCR text, evidence, reasons (they can quote a link or name) and the chosen
  app's name are never passed to the engine. Nothing is logged by the app code.
- Voice choice (`core/Voice.kt`, `VoiceChooser.choose`): only voices in the app language (en/eng, hi/hin, te/tel),
  with `isNetworkConnectionRequired == false`, without the `networkTts` feature and without `notInstalled`. Indian
  voices first, then quality, latency and name. The chosen voice is set with `setVoice`; `setLanguage` returning
  missing data or not supported also means "no voice". There is no fallback to a network voice.
- No voice: "An offline voice for this language is not installed." with a button that opens the phone's
  text-to-speech settings (`com.android.settings.TTS_SETTINGS`, then Settings). No engine: a separate message.
- Speech stops on Stop, when the card or dialog leaves the screen, when the app goes to the background (ON_STOP), and
  when the language changes (the activity is recreated and the engine is shut down). Each Speak has a session number;
  an utterance from an older session that starts late is stopped. Speak is refused unless the screen is resumed.
- Checks:
  - `VoiceChooserTest` (7 JVM tests): offline preferred over a better network voice, network-only rejected,
    not-yet-downloaded rejected, empty list, language mismatch, Indian voice first, 2- and 3-letter codes.
  - Gate on `day6` (19c4c2c): 146 tests, 0 failed; lint 0 errors, 25 warnings; merged manifests (app and demoloan,
    debug and release): INTERNET 0, ACCESS_NETWORK_STATE 0, CAMERA 0, storage 0.
  - Emulator (Pixel 8, API 37, **airplane mode on**): English offline voice `en-US-language` chosen; Hindi and Telugu:
    no offline voice (message and settings button shown in Hindi; the button opened
    `Settings$TextToSpeechSettingsActivity`). English Listen on a High result: a speech audio track started
    (`dumpsys audio`, CONTENT_TYPE_SPEECH) and the button turned back to Listen when it ended. Speech stopped on Stop,
    on a tab switch, on Home (also when Home was pressed right after Listen), on a language change and on closing
    Protection Mode. I did not listen to the audio; "spoke" here means a speech audio track was playing.
  - vivo I2304 (`VoiceAvailabilityTest`, instrumented, does not speak, airplane mode **off**): English
    `en-IN-language` (offline), Telugu `te-IN-language` (offline), Hindi: no installed offline voice. The test package
    was uninstalled afterwards; LoanGuard was updated with `install -r` (first install time unchanged) and its
    notification listener is bound again.
  - NOT RUN: speech on the vivo (heard or played) in any language; the airplane-mode voice check on the vivo (airplane
    mode was not switched on the user's phone). Voice quality depends on the phone and its engine and was not judged.
- Tag `stable-p4-voice` on `day6`. Debug APK 57,538,635 bytes, `builds/LoanGuard-stable-p4-voice.apk`. 146 JVM tests.

## Phase 5 (optional): Telugu OCR evaluation (branch `day6-telugu-ocr`, NOT merged)
- Started 11:28, after Phases 1 to 4 were tagged. Tesseract4Android 4.9.0 (JitPack, Apache-2.0) with the bundled
  tessdata_fast `tel` model (and `eng` for the second run), loaded from the APK's assets, no download. Licences are
  recorded in `THIRD_PARTY_NOTICES.md` on that branch.
- Samples: 12 team-written Telugu images in `tools/ocr_samples/telugu/` on that branch (7 with a scam or threat
  signal, 4 benign, 1 mixed Telugu and English), rendered with macOS text shaping. Clean renders, not camera photos.
- "Usable" here means the OCR text gives the same Link Guard level and the same threat decision as the text that was
  drawn. Detection was not changed.
- Emulator (Pixel 8, API 37), `TeluguOcrEvalTest`:

  | Model | Same outcome | Same Link Guard level | Same threat decision | Character error rate per sample | Risky samples still flagged |
  |---|---|---|---|---|---|
  | tel | 8/12 | 9/12 | 11/12 | 0.029 to 0.500 (mixed sample 0.500) | 4/8 |
  | tel+eng | 9/12 | 10/12 | 11/12 | 0.021 to 0.146 | 5/8 |

  With tel+eng, samples 01 (fee), 02 (OTP and download) and 03 (threat to message contacts) still lost the signal
  that the typed text has, so they would look safer than they are. Read time per sample on the emulator: 17 to 60 ms.
- Merged manifests on that branch: INTERNET 0, ACCESS_NETWORK_STATE 0 (debug and release, both modules).
- APK size: 57,538,635 -> 89,867,425 bytes (+32,328,790) with tel+eng: Tesseract, Leptonica, libjpeg and libpng
  for four ABIs, plus the two models (6.9 MB).
- Decision: not merged. Telugu text was usable on 9 of 12 clean samples, but 3 of the 8 risky samples lost their
  warning, and the APK would grow by about 32 MB. The note "Telugu screenshots are not supported yet. Type or paste the
  text instead." stays. Telugu OCR is not claimed anywhere.
- NOT RUN: the evaluation on the vivo (it would have meant installing an unmerged build on the user's phone);
  camera photos of Telugu text.

## Freeze checks (run 11:35 to 11:45 IST, early, because Phases 1 to 5 were finished)
- Merged into `day6`: Phase 1 (Protection Mode), Phase 2 (OCR), Phase 3 (languages), Phase 4 (voice). Left out:
  Phase 5 (Telugu OCR, on `day6-telugu-ocr`). No ML work.
- Gate on `day6` (bedefd6): 146 JVM tests, 0 failed, 0 skipped; lint 0 errors, 25 warnings; merged manifests of both
  modules, debug and release: INTERNET 0, ACCESS_NETWORK_STATE 0, CAMERA 0, storage/media 0, QUERY_ALL_PACKAGES 1
  (app), `allowBackup="false"`. `tools/check_strings.sh`: OK. Debug APK 57,538,635 bytes.
- Development set, **development set, tuned on, not independent accuracy** (`real_dev60.json`): Link Guard caught
  15/15, 0/24 false alarms; Threat Shield 15/15, 0/45. Day-3 dev set: Link Guard 60/60, 0/60; threat classifier
  30/30, 0/30. Measured on a synthetic test set written by the team, not on real messages. Holdout not opened.
- Confirmed by tests: WhatsApp capture (`ChatCaptureTest`, 12), the 12 benign notifications (`BenignNotifications12Test`:
  none stored at 14:00 or 22:00; #8 hits LEGAL_INTIMIDATION below the threshold), Device Scan (`Day5ScanTest`, 10,
  including DemoLoan High and payment apps not High on access alone), evidence save (`EvidenceLogTest`, 8),
  complaint text (1930, cybercrime.gov.in, Tele-MANAS 14416 in all three languages, `LocalizationTest`).
- Emulator (synthetic data): a hand-added threat was saved ("Saved.", Threat to contact people); Export PDF saved
  `Downloads/LoanGuard-evidence-2026-12-19.pdf` (47,872 bytes) with the record, "Chain check: verified", the What to
  do next page (1930, cybercrime.gov.in, Tele-MANAS 14416) and "Tamper-evident (hash chain), not tamper-proof".
- vivo, read-only: Device Scan on the freeze build: DemoLoan Instant Cash High 100; PhonePe, Paytm, Google Pay and
  BHIM shown as "Review permissions", not High. No evidence was added or changed on the vivo.
- NOT RUN on the vivo: WhatsApp capture, the 12 benign notifications, evidence save, PDF export, biometric lock (these
  need the team lead; see `tools/DEVICE_CHECKLIST.md`, Day 6 user checks).

## detection-frozen
- Tag `detection-frozen` on commit bedefd6. No detection file may change after this tag.
- SHA-256 of the concatenation, in this order, of `app/src/main/java/com/yukthi/loanguard/core/`
  AdvanceFee.kt, AppRiskScorer.kt, ChatCapture.kt, IndicSignals.kt, KnownLenders.kt, LinkAnalyzer.kt, Models.kt,
  RbiDirectory.kt, ThreatClassifier.kt, Warnings.kt (72,346 bytes):
  `2e3a60b034f01ae5eaadc83837e630279be9c3eb65e73749dda8aae0ca8f3ffd`
- Per file: AdvanceFee fba94e4a..., AppRiskScorer 9ab29518..., ChatCapture e29942d2..., IndicSignals 534e3650...,
  KnownLenders 735af54c..., LinkAnalyzer 55bc46f3..., Models 587e2d90..., RbiDirectory caf8de1a..., ThreatClassifier
  638884ab..., Warnings 48611dbc... Directory data `app/src/main/assets/rbi_dla.csv`:
  `219bc09c7f678b66abfeddc7e825eaf43c89b50f63a9f3758960765b771addbf`.
- To check: `cd app/src/main/java/com/yukthi/loanguard/core && cat AdvanceFee.kt AppRiskScorer.kt ChatCapture.kt
  IndicSignals.kt KnownLenders.kt LinkAnalyzer.kt Models.kt RbiDirectory.kt ThreatClassifier.kt Warnings.kt | shasum -a 256`

# Day 7 (Sat 19 Dec 2026)

## P0: baseline
- `day7` created from `day6` at afd94dc (`day6-freeze-candidate`); tag `before-day7` on the same commit.
- Baseline (Day 6 freeze gate): 146 JVM tests, 0 failed; lint 0 errors, 25 warnings; debug APK 57,538,635 bytes;
  DemoLoan 1,578,896 bytes; merged manifests clean.
- Uncommitted at start: only `app/src/test/resources/ocr/user_device_telugu_ocr_output.txt` (58 bytes, UTF-8), the
  user's own redacted OCR text from the vivo. Scanned before use: 0 phone-number-like, 0 account-number-like and
  0 e-mail-like strings. It is committed with M1 as the user-device regression fixture.
- `.gitignore` now also covers `*holdout*`, `*.jks`, `*.keystore`, `.env`, `exports/`, `tools/ocr_samples/telugu_real/`
  (`local.properties` and `builds/` were already there).
- Already tracked and matching `*holdout*`: `app/src/test/resources/eval/holdout.tsv`, the older team-written set named
  in DAY6_PROMPT. It is not the sealed Holdout_40, so it was left as is (not opened, not used for tuning).
- `origin/day6` exists at afd94dc, but `origin/main` (1d6ff47) does NOT contain day6. The user merges main.

## M1: OCR trust gate (branch `day7-ocr-gate`)
- Why: a real Telugu loan-scam screenshot on the user's vivo was read by the Latin recognizer as noise and numbers,
  and Analyse stayed enabled, so a garbled read could give a calm result (false-negative risk).
- `core/OcrQuality.kt` (pure Kotlin) rates text as GOOD, DOUBTFUL or UNREADABLE, with reason codes TOO_SHORT,
  MOSTLY_SYMBOLS, NUMBERS_AND_UI_ONLY, GIBBERISH_LATIN, UNKNOWN_SCRIPT, LOW_CONFIDENCE, NO_SENTENCES. Signals: share
  of noisy word tokens (capitals inside a word, letters mixed with digits, accented Latin, a script other than
  Latin/Devanagari/Telugu, 4+ letters with no vowel), letters of other scripts (the Devanagari model turns Telugu into
  Bengali-looking letters), letter share, real-looking word count (a small documented list of common English, loan,
  romanised Hindi and Telugu words; a plausibility check, not a detector), chat-app labels ("Message", "PM") not
  counted as content, and ML Kit's own line confidence. ML Kit 16.0.1 exposes `Text.Line.getConfidence()` (checked with
  `javap` on `play-services-mlkit-text-recognition-common-19.1.0`); `OcrEngine` now returns both recognizers' texts
  and the chosen recognizer's line confidences (in memory only).
- **Thresholds are tuned on a small team-made set; real-world reliability is unknown.** Confidence: Telugu images read
  by either recognizer averaged 0.29 to 0.70, clean and degraded English/Hindi 0.76 to 0.90, so DOUBTFUL below 0.72
  average or when 20% or more of the lines are below 0.6.
- Fixtures (`app/src/test/resources/ocr/`): raw ML Kit output from the emulator (Pixel 8, API 37) via
  `OcrFixtureDumpTest` (runs only with `-e dumpFixtures true`, emulator only, writes to the app's external files folder,
  pulled and deleted). 12 Telugu renders from Day 6, 10 clean English/Hindi renders (the Day 6 samples plus six new
  team-written ones in `tools/ocr_samples/gate/`), 45 degraded copies of the clean ones and 60 of the Telugu ones
  (`tools/ocr_samples/gate/degrade.py`: JPEG q40, 50% down/up, blur, 3 degree rotation, WhatsApp-like 1600 px q70).
- User-device regression: `user_device_telugu_ocr_output.txt` (the user's own redacted copy, scanned: no phone,
  account or e-mail patterns). Result: UNREADABLE (GIBBERISH_LATIN, NO_SENTENCES); Analyse is not offered as a normal
  button; even if its text reached Link Guard, the result is "Not enough readable text to judge".
- Results (JVM, `OcrQualityTest`):

  | Set | Total | GOOD | DOUBTFUL | UNREADABLE | Note |
  |---|---|---|---|---|---|
  | User-device Telugu read | 1 | 0 | 0 | 1 | required NOT GOOD: met |
  | Telugu renders, Auto choice | 12 | 0 | 1 (te_11, mixed Telugu+English) | 11 | 12/12 NOT GOOD; also 0 GOOD when forced to Latin only or Devanagari only |
  | Telugu degraded copies | 60 | 0 | rest | rest | 0 GOOD (Auto and Latin only) |
  | Clean English/Hindi | 10 | 10 | 0 | 0 | all GOOD as required |
  | Degraded English/Hindi | 45 | 45 | 0 | 0 | 0 garbled (CER > 0.2 against the clean read), so 0 "garbled classified GOOD"; these degradations were too mild to garble the text, so this count does not test the dangerous case much |
  | Typed Day-3 dev messages | 180 | 179 | 1 | 0 | typed text is never UNREADABLE |

- App: GOOD as before. DOUBTFUL: banner with reasons, "Analyse anyway" (secondary) and one confirmation tap.
  UNREADABLE: the required message, Analyse disabled, the box stays editable, plus "Clear the text". Text typed into an
  empty box (emptied by the user, or nothing was read) counts as typed. The language choice now includes
  "Telugu (not supported yet)": no OCR, the type-or-paste message and a box. Any language change or Re-scan runs a fresh
  read and replaces the whole preview state (`core/OcrPreview.kt`); editing OCR text keeps OCR origin and takes the
  worse of the original and current quality. A camera photo is read once; another language asks for a new photo.
- Result honesty (display only, no score or threshold changed): OCR-derived HIGH/MEDIUM show "Read from a picture.
  Check the text."; OCR LOW or not-loan with GOOD text shows "No warning signs found in the text that was read. A
  picture can be read wrongly, so check the original message yourself." in a neutral card; with DOUBTFUL or worse text,
  "Not enough readable text to judge". The origin is saved with the checked text, so a rotation keeps the wording.
  OCR results are never saved to Evidence automatically.
- Checks: gate on the branch: 161 JVM tests, 0 failed; lint 0 errors, 25 warnings; `check_strings`: OK; merged
  manifests clean; detection hash identical to `detection-frozen` (2e3a60b0...). `OcrSamplesTest` (8) passed on the
  emulator. Emulator UI (Pixel 8, API 37), via the photo picker: Telugu render te_03 -> UNREADABLE screen, Analyse
  disabled, in English, Hindi and Telugu UI; English option for it -> UNREADABLE (nothing read); "Clear the text" then
  typing a sentence enabled Analyse; Telugu option -> type box, no OCR, only Cancel; mixed te_11 -> DOUBTFUL, "Analyse
  anyway" -> confirmation -> "Not enough readable text to judge" with the picture line; English sample -> Analyse as
  before -> High 100 with "Read from a picture. Check the text.", still there after rotating to landscape.
- NOT RUN: anything on the vivo (the user's real Telugu screenshot must be re-checked there, see DEVICE_CHECKLIST);
  real WhatsApp screenshots; camera photos through the gate.
- Tag `stable-d7-ocr-gate` on `day7` merge commit 4814953. Debug APK 57,587,391 bytes
  (`builds/LoanGuard-stable-d7-ocr-gate.apk`), 161 JVM tests.

## M2: release APK, size, measurements, scalability (branch `day7-release`)
- Release build: `abiFilters` arm64-v8a + armeabi-v7a in the release build type only (debug keeps all four ABIs for
  emulators); signed with the local Android debug keystore (`signingConfigs.debug`), stated as a hackathon choice; no
  keystore was created or committed. Release APK 23,181,069 bytes versus debug 57,587,391; the ABI filter alone saves
  23,215,088 bytes (46,396,157 unsigned all-ABI release). Lint `ChromeOsAbiSupport` is disabled with a comment
  because ARM-only is intended.
- Whole-app minify + resource shrinking (`isMinifyEnabled`, `isShrinkResources`, no package scope) was tried:
  22,517,203 bytes (saves 663,866). Not kept: the instrumented tests run against the debug build and cannot run
  against an obfuscated build without a release test build type and extra keep rules, so the required check (gate +
  instrumented tests + emulator run on the minified build) could not be met in the time box, and the gain is small.
  The template's R8 setting (optimize only androidx/kotlin/kotlinx) stays.
- Dependencies (direct): Compose BOM (activity-compose, material3, ui, ui-graphics), biometric, core-ktx,
  lifecycle-runtime-ktx, ML Kit text-recognition 16.0.1 and text-recognition-devanagari 16.0.1. Removed: the unused
  `compose-ui-tooling-preview` implementation dependency (no `@Preview` in the code): release 23,181,069 ->
  23,180,876. ML Kit is about 19.8 MB of the release APK (native library for two ABIs plus models); the Devanagari
  model stays.
- Release APK file itself (`aapt dump permissions`): QUERY_ALL_PACKAGES, USE_BIOMETRIC, USE_FINGERPRINT and the
  app's own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; no INTERNET, ACCESS_NETWORK_STATE, CAMERA or storage/media.
  `native-code: 'arm64-v8a' 'armeabi-v7a'`. `apksigner`: v2 scheme only, certificate `C=US, O=Android, CN=Android
  Debug`, SHA-256 720340a7...30cc4c (the debug keystore).
- `tools/measure.sh` reviewed line by line before any phone run. It ran `logcat -c` (clears the whole phone log
  buffer); now it reads only log lines written after a time stamp instead. Added: a read-only check that the
  notification listener is bound again after the force-stops (prints only the component name). It never runs
  `pm clear`, never uninstalls LoanGuard, never touches the app's data folder or evidence. Every command it runs on
  the phone: `getprop` (model, Android version, API); `install -r` of the debug APK (data kept); `install -r -t` of
  the test APK; 5 x (`am force-stop com.yukthi.loanguard`, `am start -W -n .../.MainActivity`); `date`; `am instrument
  -w -e class com.yukthi.loanguard.TimingTest` (made-up records in memory, a temporary PDF in the app cache that is
  deleted; reads the installed-app list for Device Scan); `logcat -d -T <time> -s LG_TIMING:I`; `uninstall
  com.yukthi.loanguard.test` (the test package only); `am start` LoanGuard; `dumpsys notification` (filtered to the
  listener component). On the computer it runs `./gradlew -q assembleDebug assembleDebugAndroidTest`. It prints the
  battery-test steps but does not run them. Dry run on the emulator only: worked.
- Phone measurements: NOT MEASURED. The user asked to see the script's commands and give a go-ahead before it runs
  on the vivo; that go-ahead was not given while M2 ran.
- Synthetic scalability (JVM, Apple M4, in-memory store) and PDF export up to 2,000 records (emulator): see
  MEASUREMENTS.md. Linear growth per add (whole-chain re-encode), quadratic to fill from empty; 10,000 records
  still about 5 ms per add on the JVM. The 2,000-record PDF took 4.9 s, 334 pages, peak PSS about 125 MB; no cap
  added. Bounds used: 512 MB unit-test heap (now for all JVM tests), 120 s JUnit timeout per benchmark test and per
  instrumented 2,000-record test, stepwise sizes with a 60 s stop rule. Nothing was stored on any phone.
- Overnight battery steps written into `tools/DEVICE_CHECKLIST.md`. No battery result is claimed.
- NOT RUN: `tools/measure.sh` on the vivo; the release APK on any device (that is part of the final checks);
  battery test.
- Tag `stable-d7-release` on `day7` merge commit c7c01af. Debug APK 57,587,391 bytes
  (`builds/LoanGuard-stable-d7-release.apk`), release APK 23,180,876 bytes
  (`builds/LoanGuard-stable-d7-release-release.apk`), 163 JVM tests (161 run + 2 benchmark tests skipped unless
  `-Plg.bench=true`).

## O1: Telugu OCR experiment (branch `day7-telugu-ocr`, mandatory attempt, NOT merged)
- Branch made from `day7` after M1 and M2 (190e646 is its first commit). Ported only what the experiment needs:
  Tesseract4Android 4.9.0 (JitPack, limited to its group) as an **androidTest** dependency, downloaded tessdata_fast
  and tessdata_best `tel`/`eng` models (git-ignored, SHA-256 in `tools/ocr_samples/telugu/README.md`), the Day 6
  Telugu samples, and a new experiment test `TeluguOcrExperimentTest` (emulator only; writes metrics, never OCR text).
- Sets (all **team-written rendered samples, not real-world accuracy**):
  - Tuning set: the 12 Day 6 renders + their 60 degraded copies (JPEG q40, 50% down/up, blur, 3 degree rotation,
    WhatsApp-like) = 72 images. Used to choose model, preprocessing, PSM and routing.
  - Untuned set: 12 NEW renders (`tools/ocr_samples/telugu_untuned/`, different wording, fonts Kohinoor
    Light/Regular/Medium/Semibold/Bold, Telugu Sangam MN regular/bold, Telugu MN regular/bold, sizes 28 to 46,
    light/dark/bubble backgrounds, 3 mixed Telugu+English, 8 labelled risky and 4 benign) + 60 degraded copies,
    written, rendered and committed (190e646) BEFORE any experiment, scored once at the end.
  - `tools/ocr_samples/telugu_real/` does not exist; no real user images were tested.
- Metric as on Day 6: same Link Guard level AND same threat decision as the drawn text. "Risky still flagged" counts
  samples whose drawn text is flagged by the current rules (MEDIUM/HIGH or a threat). "Dangerous" = such a sample whose
  OCR text passes the M1 gate as GOOD and is not flagged. Telugu output went through the M1 gate (text only).
- Tuning set, one change at a time (emulator Pixel 8, API 37; median read time per image):

  | Run | Clean same outcome | All 72 same | Risky flagged, clean | Risky flagged, degraded | Dangerous | Median ms |
  |---|---|---|---|---|---|---|
  | fast tel, PSM 3 (Day 6 baseline) | 8/12 | 48/72 | 4/8 | 20/40 | 18 | 44 |
  | fast tel+eng, PSM 3 | 9/12 | 54/72 | 5/8 | 25/40 | 18 | 174 |
  | (a) best tel | 8/12 | 47/72 | 4/8 | 19/40 | 19 | 84 |
  | (a) best tel+eng | 9/12 | 53/72 | 5/8 | 24/40 | 19 | 430 |
  | (d) fast eng+tel | 9/12 | 54/72 | 5/8 | 25/40 | 18 | 165 |
  | (b) gray / gray+inv / gray+stretch / gray+inv+otsu / gray+deskew / gray+denoise (each alone, fast tel+eng) | 9/12 | 54/72 | 5/8 | 25/40 | 18 | 144 to 224 |
  | (b) 2x upscale | 9/12 | 53/72 | 5/8 | 24/40 | 19 | 335 |
  | (b) gray+adaptive threshold | 9/12 | 50/72 | 5/8 | 21/40 | 21 | 197 |
  | (c) PSM 4 / 6 / 11 | 9/12 each | 53 / 54 / 53 | 5/8 each | 24 / 25 / 24 | 19 / 18 / 19 | 144 / 184 / 175 |
  | (e) line routing (Latin lines from ML Kit), tel / tel+eng | 8/12 / 9/12 | 48 / 54 | 4/8 / 5/8 | 20 / 25 | 18 / 18 | 166 / 209 |

  Status/input-bar cropping was not tried: the renders have no bars. Nothing beat fast tel+eng with PSM 3 and no
  preprocessing, so that simplest and smallest setting was chosen. On the failing clean samples the character error
  rate was low (3.6% to 14.6%) but one wrong letter inside a Telugu keyword was enough to lose the signal.
- Untuned set, scored once with the chosen setting:

  | Set | Clean same outcome | All 72 same | Risky flagged, clean | Risky flagged, degraded | Dangerous | Median ms |
  |---|---|---|---|---|---|---|
  | Untuned (fast tel+eng, PSM 3) | 11/12 | 66/72 | 3/4 | 15/20 (75%) | 6 | 60 |

  Only 4 of the 8 risky-labelled untuned messages are flagged by the current rules even as typed text (the GST/UPI
  fee, the OTP + Aadhaar request, the legal-notice threat and the photo-morphing threat are not), so by label only 3/8
  risky renders were flagged after OCR. This is a Telugu detection gap, recorded here and not changed (detection is
  frozen; O3 would be the place).
- Release APK with Tesseract + tessdata_fast tel+eng (ARM-only): 23,180,876 -> 39,509,130 bytes (+16,328,254).
  Merged release manifest and the APK file: INTERNET 0, ACCESS_NETWORK_STATE 0.
- Merge criteria on the untuned set: clean 11/12 (met); risky clean 7/8 or better (NOT met: 3/4, and 3/8 by label);
  degraded risky 60% or better (met: 75%); zero dangerous (NOT met: 6); APK growth 20 MB or less (met: +16.3 MB);
  manifests clean (met); median read time under 3 s on the emulator (met: 60 ms); vivo timing NOT RUN; licences added
  to `THIRD_PARTY_NOTICES.md` on the branch. **Decision: not merged.** The "Telugu (not supported yet)" option and the
  note "Telugu screenshots are not supported yet" stay. Telugu OCR is not claimed anywhere. Real-world accuracy is
  unknown; these are team-made renders and their degraded copies, not real WhatsApp images.
- Finding for any future merge: the M1 text gate rates Telugu-script output as GOOD because it cannot judge Telugu
  words, so Tesseract output that dropped a keyword looked trustworthy (18 dangerous cases on the tuning set). Telugu
  OCR output would need to be treated as DOUBTFUL by default.
- Metric files (no OCR text): `docs/o1_results/`. NOT RUN: anything on the vivo; real Telugu screenshots.

## O2: Device Scan (branch `day7-scan`, merged; changes `AppRiskScorer.kt`, so `detection-frozen-v2` applies)
- Day 5 structure kept: access (exposure), warning signs (indicators) and directory identity stay separate.
- Non-loan apps: a risky mix of access (contacts or SMS allowed, plus draw-over-apps, an accessibility service or
  install-other-apps requested) now shows as "Review permissions" with the finding `PERMISSION_COMBO` (0 points), which
  describes permissions only and never calls the app a loan app or a scam. From an unrecognised installer the existing
  OUTSIDE_STORE (+20) makes it "Be careful". Apps without the mix are still not listed. Accessibility services are read
  with `queryIntentServices` (empty set on any error) and shown as an access line with 0 points.
- Installer source: shown on every app card as store / installed by another app / unknown / came with the phone
  (`getInstallSourceInfo` on API 30+, `getInstallerPackageName` below, both inside try/catch, unchanged). Recognised
  stores now only those found in documentation (sources in code comments): Google Play, Samsung Galaxy Store, Xiaomi
  GetApps. Removed because no documentation confirmed them: com.vivo.appstore (documentation found names
  com.bbk.appstore for vivo; not added either), com.heytap.market, com.amazon.venezia, com.huawei.appmarket. Apps
  from these installers now count as "installed by another app" (+20 only where OUTSIDE_STORE already applies).
- OUTSIDE_STORE wording: "Not installed from a store LoanGuard recognises (installer: ...). Apps from outside a store
  may skip store review." (en/hi/te).
- Honest limits on the Device Scan screen in all three languages: offline; permissions show what an app could do, not
  what it does; the RBI list is a dated snapshot and not an endorsement; package ID and install source are identity
  signals that do not prove who made an app or that it is safe; the scan cannot see network traffic or behaviour.
- Audit: strings (en/hi/te), README, NOTES and THIRD_PARTY_NOTICES checked for categorical identity or safety claims;
  none found. `ClaimsTest` fails on any of its banned phrases (checked with a probe line in README, then removed).
- Tests: `Day5ScanTest` (10) unchanged and passing; `Day7ScanTest` (7): store flashlight with the mix -> Review
  permissions, 0 points, not loan-like; store app without the mix not listed; sideloaded non-loan with the mix ->
  Be careful, not High; PhonePe, Paytm, Google Pay, BHIM with listed package and Play -> Review permissions or Low;
  sideloaded "Paytm" with another package -> High with NAME_COPY_DIFFERENT_PACKAGE; every install-source branch;
  empty app data without a crash. Gate: 171 JVM tests, 0 failed (2 benchmark tests skipped); lint 0/25; check_strings
  OK; manifests clean. Development set unchanged (Link Guard 15/15, 0/24; Threat Shield as before). Emulator: Device
  Scan shows the limits and the install-source line.
- NOT RUN: Device Scan of this build on the vivo; real Samsung/Xiaomi phones.
- Tag `stable-d7-scan` on `day7` merge commit faf0350. Debug APK 57,598,779 bytes (`builds/LoanGuard-stable-d7-scan.apk`), 171 JVM tests.

## O4: JSON evidence export and verifier (branch `day7-json`)
- Evidence tab: "Export for checking (JSON)" only after a tap and a dialog (en/hi/te) saying the file is sensitive,
  NOT encrypted and should be kept private. Saved to Downloads on API 29+, shared through the chooser below (same
  route as the PDF; "Delete all" also removes the shared copy). The latest record hash is shown under the buttons.
- Decision: the JSON export is also allowed when the chain does not verify (as the PDF is), because the point of the
  file is to let someone else check it; the verifier then names the first failing record.
- Format (`core/EvidenceJson.kt`, documented there): format, version 1, appVersion, exportedAt (UTC), genesis (64
  zeros), a `hashing` description, records (index, timestampMillis, source, text, prevHash, hash) and headHash.
  Hashing and stored records are unchanged. Text is written as stored; lone surrogates and control characters are
  escaped so the file is always valid UTF-8.
- `tools/verify_evidence.py`: Python 3 standard library only, no network. Recomputes every hash from the documented
  format, checks indexes, links, genesis and headHash, supports `--head`. One-line results; exit 0 OK, 1 the chain
  does not verify, 2 the file cannot be checked. Never prints record text or sources.
- Tests (`EvidenceJsonTest`, 6, run the real script with python3; skipped, not passed, without python3): untouched
  export OK with and without --head; edit text, edit time, edit source, delete a middle record, reorder, swap hashes
  and duplicate a record all FAIL with exit 1 and one line; deleting the newest record passes without --head and fails
  with it; a rebuilt chain passes without --head (stated limit); NFC and NFD text hash differently and swapping one
  for the other fails (no normalisation); bad JSON, wrong format or version, wrong types, bad head hash, empty export
  give one-line ERROR with exit 2; output never contains record text.
- Emulator (Pixel 8, API 37, two synthetic records added by hand): dialog shown, file saved to Downloads, pulled,
  verifier "OK: 2 records verified" and "Head hash matches" with the on-screen hash.
- The dialog says "tamper-evident: it can show later changes, but it cannot stop them", because LocalizationTest
  bans the word "tamper-proof" in all strings, even negated. Gate: 177 JVM tests, 0 failed (2 skipped benchmarks).
- NOT RUN: export on the vivo; API 26-28 share route on a device; dialog clipping at large font (O5).
- Tag `stable-d7-json` on `day7` merge commit fda824a. Debug APK 57606591 bytes (`builds/LoanGuard-stable-d7-json.apk`), 177 JVM tests.

## O3: detection review (branch `day7-detect`)
- New set `app/src/test/resources/eval/day7_new.tsv`: 68 messages written on Day 7 by the team (synthetic), before
  any rule change: 18 scam (Link Guard), 18 threat (Threat Shield), 32 benign; en, hi, hi-Latn, te, te-Latn.
  Newly written, then used for fixes; not independent accuracy.
- Before any fix (`docs/day7_new_before.txt`): scam caught by Link Guard 14/18; threats caught by Threat Shield
  14/18; benign false alarms Link Guard 0/32, Threat Shield 0/32.
  Misses: n07 (asks to install a screen-sharing app), n15 (Romanised Telugu fee request), n17 (brand name inside a
  look-alike domain with no scheme, asks for Aadhaar and PAN), n18 (asks for the UPI PIN), n23 (boss and colleagues
  told "defaulter"), n33 (we know where you live, visit, your kids), n35 (Hindi: daughter's photo on the internet),
  n36 ("pay or die").
- Fixes (general patterns only, none written for a single message):
  - Link Guard `REMOTE_ACCESS` (+25): install/open a screen-sharing app (AnyDesk, TeamViewer, QuickSupport, RustDesk,
    AirDroid and similar) or "share your screen". Only with an install/open word, so "I use TeamViewer at work" is not
    caught.
  - Link Guard `PIN_REQUEST` (+20): asks to share or send a UPI PIN, MPIN, card PIN or CVV, or to enter a PIN "to
    receive" money (en, hi, te, Romanised). Warning sentences are removed first, as for OTP.
  - URL checklist audit of `LinkAnalyzer`. Already handled: http/https and www links, known shorteners without a
    scheme, plain http, direct APK paths, raw IPv4 hosts, risky endings, `user@host` (host read after the last @),
    trailing punctuation, upper case. Gaps found and fixed: bare site names without http or www (now read when
    written in lower case with a common ending; e-mail addresses skipped; "loan.Click" is not a link); punycode
    `xn--` names (`PUNYCODE_HOST` +15); an @ before the site name (`USERINFO_LINK` +15); a bank, payment or
    government name next to an action word such as verify, KYC, claim or loan in the site name (`LOOKALIKE_HOST` +20).
    Still not handled (stated limit): IPv6 and decimal or hex IP hosts, look-alike letters in plain Unicode, typos of
    brand names ("sbii"), redirects behind a link (Link Guard never opens links).
  - `AdvanceFee`: "send the fee, then the money arrives" counts as paying first (Romanised Telugu, Hindi, Telugu);
    `pampandi`/`pampali` added as demand words.
  - Threat Shield: "will get a message/call" with family, office, boss or colleagues; "we know where you live" and
    threats to life (or die, kill you, jaan se maar, जान से मार, చంపేస్తాం) only while money is demanded; posting
    or uploading photos in Hindi and Romanised Hindi; "recovery team" counts as money talk; "पैसे भेजो" as a demand.
- After the fixes (`docs/day7_new_after.txt`; newly written, then used for fixes; not independent accuracy): Link Guard
  18/18 scam, Threat Shield 18/18 threats, false alarms 0/32 and 0/32. `Day7NewSetTest` now fails if this gets worse.
  `Day7DetectTest` (4) covers each new rule and what it must not catch (e-mail, "loan.Click", official SBI and HDFC
  site names, cybercrime.gov.in, "never share your UPI PIN", a wifi password, a joke without money talk).
- Unchanged: real_dev60 Link Guard 15/15 and 0/24, Threat Shield 15/15 and 0/45; Day-3 dev Link Guard 60/60 and
  0/60, threats 30/30 and 0/30. No holdout file was opened; nothing was tuned on real_dev60 or dev.tsv.
- Gate: 182 JVM tests, 0 failed (2 benchmark tests skipped); lint 0/25; check_strings OK; manifests clean. Emulator:
  the look-alike finding shows its text on the Link Guard result.
- NOT RUN: these rules on the vivo; native-speaker review of the new hi/te wording.

## detection-frozen-v2
- Tag `detection-frozen-v2` on the `day7` merge of `day7-detect` (after O2 and O3). `detection-frozen` (bedefd6) stays
  as history. Detection files changed since it: AppRiskScorer.kt (O2), LinkAnalyzer.kt, AdvanceFee.kt,
  ThreatClassifier.kt (O3).
- SHA-256 of the concatenation, in this order, of `app/src/main/java/com/yukthi/loanguard/core/`
  AdvanceFee.kt, AppRiskScorer.kt, ChatCapture.kt, IndicSignals.kt, KnownLenders.kt, LinkAnalyzer.kt, Models.kt,
  RbiDirectory.kt, ThreatClassifier.kt, Warnings.kt (81,039 bytes):
  `df2e2cbf8fce94240e3fa9c2d0c2a8ac2af0decaad1fa08a5d55bdeb0e9ea90e`
- Per file: AdvanceFee 8dd67a07..., AppRiskScorer ec2ea58e..., ChatCapture e29942d2..., IndicSignals 534e3650...,
  KnownLenders 735af54c..., LinkAnalyzer 4c198272..., Models 587e2d90..., RbiDirectory caf8de1a..., ThreatClassifier
  fa5f8364..., Warnings 48611dbc... Directory data `app/src/main/assets/rbi_dla.csv`:
  `219bc09c7f678b66abfeddc7e825eaf43c89b50f63a9f3758960765b771addbf` (unchanged).
- The Holdout_40 evaluation must be run against `detection-frozen-v2`, not `detection-frozen`.
- To check: `cd app/src/main/java/com/yukthi/loanguard/core && cat AdvanceFee.kt AppRiskScorer.kt ChatCapture.kt
  IndicSignals.kt KnownLenders.kt LinkAnalyzer.kt Models.kt RbiDirectory.kt ThreatClassifier.kt Warnings.kt | shasum -a 256`
- Tags `stable-d7-detect` and `detection-frozen-v2` on `day7` merge commit 143e351. Debug APK 57628523 bytes (`builds/LoanGuard-stable-d7-detect.apk`), 182 JVM tests.

## O5: accessibility and layout (branch `day7-ui`)
- Tabs: `selectable` with role Tab (TalkBack reads "selected"), at least 48 dp tall; the label is one line and shrinks
  a little (auto-size, 9 sp minimum) instead of wrapping. Each label sizes on its own, so at font scale 2.0 the English
  labels can differ slightly in size (accepted).
- Checkbox rows (Apps to watch, What to do now, Protection Mode "I did this") and the "Require unlock" switch row are
  one `toggleable` element with role Checkbox or Switch, at least 48 dp tall, so TalkBack reads the label together
  with the state. The app picker rows in Protection Mode have role Button. The score bar exposes a progress value; the
  score is also written as text. The app uses no icons, so no image content descriptions were missing.
- Emulator (Pixel 8, API 37), font scale 1.0, 1.3 and 2.0 in en, hi and te: the main screen shows no clipping and the
  tab labels stay on one line. At 2.0: Protection Mode in Telugu (steps 1 to 8 and the end) and the OCR dialog in Hindi
  (English sample) and Telugu (te_11: banner, reasons, Analyse anyway, Re-scan, Cancel) wrap without clipping. The
  Evidence tab node reports selected=true at 68 dp; a What-to-do row is checkable at 48 dp and toggles on tap.
- Empty states (already present, checked in code): Evidence "Nothing is saved yet", Device Scan "No risky loan apps
  found. This is not a guarantee.", Apps to watch "Nothing is being watched" (seen on screen).
- Protection Mode helplines, checked in en/hi/te: only 1930, cybercrime.gov.in and Tele-MANAS 14416.
- Gate: 182 JVM tests, 0 failed (2 skipped benchmarks); lint 0/25; check_strings OK; manifests clean; detection hash
  unchanged (`df2e2cbf...`).
- NOT RUN: TalkBack spoken output (only the accessibility tree was checked); the Require unlock switch on screen (the
  emulator has no screen lock); 1.3 and 2.0 on the vivo; Device Scan result cards at 2.0.
- Tag `stable-d7-ui` on `day7` merge commit c00ed6b. Debug APK 57628523 bytes (`builds/LoanGuard-stable-d7-ui.apk`), 182 JVM tests.

## Release fix (branch `day7-release-fix`)
- Found in the section 13 smoke test: the release APK built with the template R8 setting (optimise only
  androidx/kotlin/kotlinx) crashed at launch on the emulator: `IllegalAccessError: Class kotlin.collections.i extended
  by class un is inaccessible`. The M2 release APK (23,181,069 bytes) was measured and inspected but never launched,
  so it had the same fault. Debug builds were not affected.
- Fix: `optimization { enable = false }` in the release build type (no R8). Release APK 30,031,631 bytes (+6.85 MB,
  mostly unoptimised dex). It launches on the emulator with no crash. Whole-app minify was not retried (see M2 for
  why).
- Gate: 182 JVM tests, 0 failed (2 skipped benchmarks); lint 0/25; check_strings OK; manifests clean; detection hash
  unchanged.

## Day 7 final checks (section 13; started 17:05 IST, before the 20:00 slot, because every listed item was done)
- Merged into `day7`: M1 `stable-d7-ocr-gate`, M2 `stable-d7-release`, O2 `stable-d7-scan`, O4 `stable-d7-json`,
  O3 `stable-d7-detect` (+ `detection-frozen-v2`), O5 `stable-d7-ui`, release fix `stable-d7-release-fix`.
  Left out: O1 Telugu OCR (branch `day7-telugu-ocr`, results recorded, did not meet the bar); X1 (not in the order
  given by the user, not done).
- Gate on the final code (337d920): 182 JVM tests, 0 failed, 2 skipped (benchmarks that need `-Plg.bench=true`);
  lint 0 errors, 25 warnings; `tools/check_strings.sh` OK; merged manifests (app and demoloan, debug and release):
  INTERNET 0, ACCESS_NETWORK_STATE 0, CAMERA 0, storage/media 0, QUERY_ALL_PACKAGES in the app, allowBackup false.
- Final release APK: source commit 337d920f296604565624be6afcedc3c4b2681c72, working tree clean. Command:
  `./gradlew clean :app:assembleRelease :app:assembleDebug :demoloan:assembleDebug`. Copied to
  `builds/LoanGuard-day7-provisional-release.apk`, 30,031,631 bytes, SHA-256
  `2e5f96a3913f69de49ce31ab5d55fc109c3689241763aee8a7889ea093ad37e5` (in `builds/SHA256SUMS.txt` with the debug APK
  57,628,523 bytes and DemoLoan debug 1,578,896 bytes). The DemoLoan release build is unsigned, so the debug build is
  the demo copy.
- Signing (`apksigner verify --print-certs`): v2 only (v1 false, v3 false); one signer, "C=US, O=Android, CN=Android
  Debug", certificate SHA-256 720340a719aa7c5757282fea41e6750355cc022e8ddbd475958d3a6aac30cc4c; this is the local
  Android debug keystore. Whether this satisfies the submission requirements: NOT CONFIRMED: the user must check the
  Reskilll portal instructions. The APK is provisional until the user's vivo checks pass.
- Permissions of the APK file (`aapt dump permissions`): QUERY_ALL_PACKAGES, USE_BIOMETRIC, USE_FINGERPRINT and the
  app's own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; no INTERNET. allowBackup 0x0. ABIs: arm64-v8a, armeabi-v7a.
- Smoke test of that exact APK on the emulator (Pixel 8, API 37, installed with `install -r` over the debug build):
  launch OK; Link Guard advance-fee + APK link -> High 70; English sample screenshot -> preview, High 100 with "Read
  from a picture"; Device Scan with the limits text; Protection Mode 8 steps; language switch en -> hi -> te -> en;
  typed threat saved (3 records, synthetic, emulator only); PDF export saved to Downloads (50,260 bytes); 0 crashes
  in the crash log. NOT RUN on the vivo (needs the user's go-ahead).
- Found in the smoke test: the first release build crashed at launch (fixed, see "Release fix"); and "Pay today or we
  will show your photos to your family and boss" is not a threat for Threat Shield ("show" is not an exposure verb).
  Detection was already frozen as v2, so this is recorded as a known gap, not fixed.
- Dev-set scorer (development set, tuned on, not independent accuracy): real_dev60 Link Guard 15/15, false alarms
  0/24; Threat Shield 15/15, 0/45. Day-3 dev: Link Guard 60/60, 0/60; threats 30/30, 0/30. Day 7 new set: 18/18,
  18/18, 0/32, 0/32 (newly written, then used for fixes). Detection files changed on Day 7 (O2, O3): hash
  `df2e2cbf8fce94240e3fa9c2d0c2a8ac2af0decaad1fa08a5d55bdeb0e9ea90e` = `detection-frozen-v2`.
- Confirmed by tests: WhatsApp capture (`ChatCaptureTest` 12), the 12 benign notifications (`BenignNotifications12Test`
  2, JVM rerun of the user-reported set), Device Scan (`Day5ScanTest` 10, `Day7ScanTest` 7), evidence save
  (`EvidenceLogTest` 8), JSON export (`EvidenceJsonTest` 6), PDF export (instrumented `TimingTest`, generation only,
  run in M2). The PDF complaint/next-steps text is not checked by any test (NOT RUN as a test).
- Performance (from M2, emulator, debug build): cold start 5 runs 5,586-7,054 ms; 1,000 Link Guard calls 15,522 ms;
  Device Scan 1,837 ms for 260 apps; PDF 50 records 427 ms, 500 records 1,623 ms, 2,000 records 4,934 ms (1 run
  each). Vivo `tools/measure.sh`: NOT RUN, waiting for the user's go-ahead.
- Push list (not pushed): branches `day7`, `day7-ocr-gate`, `day7-release`, `day7-telugu-ocr`, `day7-scan`,
  `day7-json`, `day7-detect`, `day7-ui`, `day7-release-fix`; tags `before-day7`, `stable-d7-ocr-gate`,
  `stable-d7-release`, `stable-d7-scan`, `stable-d7-json`, `stable-d7-detect`, `detection-frozen-v2`, `stable-d7-ui`,
  `stable-d7-release-fix`, `day7-freeze-candidate`. `main` still needs `day6` and `day7` merged. `submission-candidate`
  was not created.

# Day 8 (Sat 19 Dec 2026): final stabilisation

Baseline `day7` at 1148afd, tag `before-day8`. Branch `day8`. Started 18:17 IST.

## Phase A: correctness (branch `day8-correctness`)

Reproducing tests were written and committed first (93eced4), then each fix in its own commit. Test text is newly
written by the team on Day 8 (synthetic); the outside review's example sentences are not used anywhere as test text.

| Row | Reproduced (test, before the fix) | Fix |
|---|---|---|
| 1 "show / go to / dikha denge / చూపిస్తాం" threats missed | `Day8ThreatTest.pairs`: 16 of 40 threats caught | 6e3c124 |
| 1b payment in one sentence switches on another | `Day8ThreatTest.pairs` p16b: benign pair flagged (score 80) | 6e3c124 |
| 2 `@` in query/fragment gives USERINFO_LINK | `Day8UrlTest.atSignOutsideTheAuthorityIsNotUserinfo`, plus a trailing-dot IP host missed (`hostIsTakenFromTheAuthority`) | 2669a68 |
| 3 typed text in the OCR preview gated by OCR rules | `Day8OcrPreviewTest.typedUrlShortTextAndTeluguAreAnalysable`, `typedAfterClearingGarbageIsAnalysable` | bd10ee4 |

A1 decisions (ThreatClassifier):
- The old `coercion` regex is split. Conditions and payment demands (`localCoercion`) count only in the same sentence as
  the threat, or in the sentence before it when the two are explicitly linked: the first ends on an open marker ("or
  else", "otherwise", "warna", "nahi to", "...కపోతే") or is an open "If you do not pay ..." condition with no
  consequence of its own, AND the second starts with a back-reference ("Then", "That", "This", "Otherwise", "Phir",
  "तो", "అప్పుడు"). Harassment wording (fraud, police, viral, morph ...) still counts for the whole message, as before.
- "If you don't ..." counts as coercion only when it is about paying (pay, repay, clear, settle, EMI, loan, dues ...),
  so "If you don't pick up, I'll call your parents" stays benign now that "parents" is a target.
- New disclosure verbs (show, share, forward, circulate, expose, leak, "go to", "get your photos", dikha denge, share
  kar denge, दिखा देंगे, చూపిస్తాం, chupistham, pedatham ...) and audiences (boss, manager, office, colleagues,
  employer, relatives, parents, neighbours and Hindi/Telugu/Romanised forms) are only parts of the structure, never
  stand-alone triggers.
- A direct threat needs no payment: the victim's own photos/details + a sending/showing verb said by the sender + a
  work, relatives, neighbours, all-contacts or online audience in one sentence. "Family" or "everyone" alone is not
  enough for this rule (a friend sending holiday photos to the family, or a joke about showing everyone a video).
- `moneyTalk` for the visit/knowing-where-you-live/threat-to-life rules stays message-wide (unchanged): those phrases
  are menacing on their own and money only separates them from jokes.
- New pairs (`eval/day8_threat_pairs.tsv`, 40 threat + 40 benign in en, hi, hi-Latn, te, te-Latn, mixed; newly
  written, then used for fixes; not independent accuracy): before 16 of 40 caught, 1 of 40 false alarms
  (`docs/day8_threat_before.txt`); after 40 of 40, 0 of 40 (`docs/day8_threat_after.txt`).
- Development sets after A1 (development set, tuned on, not independent accuracy; from the runner output):
  real_dev60 Link Guard caught 15 of 15, false alarms 0 of 24; Threat Shield caught 15 of 15, false alarms 0 of 45
  (6 ambiguous counted as negatives); Day 7 new set 18/18, 18/18, 0/32, 0/32. `BenignNotifications12Test`,
  `ChatCaptureTest`, Day-3 `EvalTest` green.

A2: `UrlParts.parse` is the one parser for host, userinfo, port and path (`analyzeUrl` and `isApk` use it; `hostOf`
is gone). Percent-encoding in the host is decoded for printable ASCII only. 240 odd inputs run without exception or
hang (10 s limit each).

A3: `OcrPreview.qualityRulesApply` is true only for OCR-derived text. Typed text (an emptied box then typing, or the
Telugu choice) gets `ANALYSE` whenever it is not blank, no reasons and no banners; the Link Guard box then truncates
at 20,000 characters and says so, as before. OCR text keeps every rule (the user-device Telugu fixture stays
non-GOOD; a short OCR read is still gated).

## Phase B: Evidence Vault integrity and privacy (branch `day8-evidence`; no detection change)

Reproduction (before any change, code check at 1148afd, documented manual check): `EvidenceScreen` enabled Delete All
with `records.isNotEmpty() || ...` only, not `exporting`; `export()` and `exportJson()` ran in the screen's coroutine
scope from a snapshot, and Delete All (`PdfExporter.deleteCached` + `clearAll`) could run while they were writing, after
which the export still saved its file and could open the share sheet (rows 4a). The head-hash line came from the live
`state.records.lastOrNull()` (4b). No clipboard code existed (4c). The verifier used `json.loads` without
`object_pairs_hook` (4d) and printed plain OK for a chain with an unpaired surrogate (4e). Failing verifier tests were
committed first (cec8489).

- B1 `core/VaultCoordinator.kt` (pure Kotlin): single flight IDLE / EXPORTING / DELETING, an epoch that every delete
  increments, `exportWith` that discards the file when the epoch changed, `mayShare` (only the screen that started the
  export, only while resumed, only in the same epoch). `EvidenceExports` (process-level object) owns the one
  coordinator and runs exports in its own scope, so screen recreation does not lose them; the export ticket is taken
  on the main thread at the tap, so Delete All is refused from that moment (button disabled AND refused in code).
  Exporters check `stillWanted` before making the file visible (`IS_PENDING` 0, or the share copy) and remove it
  otherwise. Each export works on its own immutable snapshot; capture (`EvidenceLog.add`) is never blocked.
  Share copies left by an earlier run are removed at start-up and by Delete All.
- Tests: `Day8VaultTest` (9, JVM, latches and a background appender thread, no sleeps): (a) delete refused while
  exporting; (b) epoch change during export abandons and removes the file, writer checks before publishing; (c) export
  refused while deleting; (d) 40 captures during an export: export = exactly the 5-record snapshot, vault 45 records,
  45 distinct hashes, chain intact, reload OK; (e) stale completion, recreated screen, stopped screen never share;
  ticket at the tap; failed writer leaves IDLE. Simulated conditions: (b) and (e) use `vaultCleared()` / a delete after
  the export finished, because the real Delete All is refused during an export.
- Emulator (synthetic data only; Pixel 8 API 37): `Day8ExportEmulatorTest` 3 tests OK (skips itself on any real phone:
  it clears the vault): delete refused, second export refused and a capture saved during a 1,500-record PDF export;
  export facts = 1,500 records and the snapshot head hash; one new Downloads file; simulated epoch change leaves no new
  Downloads file and no share URI; the PDF text still has 1930, cybercrime.gov.in, Tele-MANAS 14416 and the snapshot
  facts. Manual on the emulator: saved a synthetic record, exported JSON (facts line "This export ... records 1, head
  hash c9765f91..."), Copy this export's hash showed "Hash copied", the pulled JSON verified with
  `tools/verify_evidence.py --head` (exit 0), Delete All dialog shows the new wording, delete cleared the export facts.
  The share sheet path exists only below Android 10: on the emulator (API 37) files go to Downloads, so the share
  rules are covered by the JVM tests only (NOT RUN on a device below API 29). Clipboard content itself was not read
  back (only the confirmation was seen).
- B2: the PDF says "This export: N records (a snapshot taken when the export started)" and "This export's head hash";
  its "Generated" time is the export time shown on screen. The JSON already carries `exportedAt` and `headHash`; no
  stored record or hash changed.
- B4 Delete All wording (en/hi/te, NOT native-reviewed): exports already in Downloads or shared are NOT removed.
- B5 verifier: duplicate keys at any level, NaN/Infinity, a byte-order mark, trailing data and deep nesting are one-line
  errors (exit 2) that never echo values or unknown key names; an unpaired surrogate gives "CHAIN CONSISTENT, BUT NOT
  FULLY VERIFIED: N record(s) ..." with record numbers only, exit 3. Hashing unchanged. `Day8VerifierTest` 5 tests;
  `EvidenceJsonTest`: the lone-surrogate record moved out of the shared sample (its plain OK was the bug).
- B6: `EvidenceCodec`, `SecureStorage`, the lock and stored hashes unchanged; `EvidenceLogTest` unchanged and green.
- Known limit: when the activity is recreated during an export below Android 10, the finished file is kept in the
  app cache without a share sheet, and the screen says to export again; the copy is removed at the next start-up
  or Delete All.

## Phase C: Device Scan semantics (branch `day8-scan`; changes `AppRiskScorer.kt`)

Reproduced first (8b88320, `Day8ScanTest`, 4 of 6 failing before the fix): a bank app ("City Bank Mobile") from another
installer was "Be careful" only because of the installer (`OUTSIDE_STORE` +20); a flashlight with the risky mix from
another installer was "Be careful"; no `INSTALLER_UNKNOWN`/`INSTALLER_OTHER` finding existed; `COMBO_PATTERN` said
"sideloaded" for an installer the phone did not report.

- `OUTSIDE_STORE` is gone. STORE and PREINSTALLED give no installer finding. UNKNOWN gives `INSTALLER_UNKNOWN` ("The
  phone did not report where this app came from", 0 points); OTHER_INSTALLER gives `INSTALLER_OTHER` ("Installed by
  another app or store LoanGuard does not recognise (name)", 0 points). A phone maker's own store lands in
  OTHER_INSTALLER. No installer, store or brand was added to `trustedInstallers`.
- Non-loan apps: only the risky permission mix is reported ("Review permissions", 0 points), whatever the installer.
- Loan apps: the installer counts only inside `COMBO_PATTERN` (+20, weight unchanged) together with contacts or SMS
  access, with neutral wording ("A loan-type app not installed from a store LoanGuard recognises ..."). The word
  "sideloaded" is not used for any source, because no installer is documented here as a file manager, browser or
  package installer (decision: safest option).
- Identity: "verified" (no access points) needs a package match AND a recognised store. A package match from another
  or an unreported installer is shown (PACKAGE_MATCH) and gets no discount.
- Permission wording: granted "Allowed: ...", requested only "Asked for, not allowed now: ...", special access "Asks
  for the ability to ... LoanGuard cannot tell if this is switched on: check in Settings." (accessibility no longer
  "Has an accessibility service"). en/hi/te updated, NOT native-reviewed. The scan-limits text already says package ID
  and install source are identity signals, not proof; unchanged.
- Old tests updated where the old scoring was the bug (each marked "Day 8 (explicit update)"): `Day5ScanTest` (3),
  `Day7ScanTest` (1), `RobustnessTest` (1), `LocalizationTest` (code list).
- DemoLoan Instant Cash (installed with adb, no installer reported; `docs/day8_demoloan_before.txt` and `_after.txt`):
  with contacts and SMS allowed: before HIGH 100, after HIGH 100 (NOT_IN_DIRECTORY 25, contacts 20, SMS 20,
  COMBO_PATTERN 20, draw-over 10, install-apps 10, INSTALLER_UNKNOWN 0). With nothing allowed: before HIGH 65, after
  **CAREFUL ("Be careful") 45** (the 20 points for the installer alone are gone). The demo script expects HIGH: it
  stays HIGH only after contacts and SMS are allowed in DemoLoan. No weight was changed to keep it HIGH.

## detection-frozen-v3 (A4, after Phases A and C)

- Tag `detection-frozen-v3` on `day8` (the commit that adds this section). `detection-frozen` and `detection-frozen-v2`
  stay as history. Detection files changed since v2: ThreatClassifier.kt (A1), LinkAnalyzer.kt (A2),
  AppRiskScorer.kt (C). No new core detection file (the URL parser `UrlParts` is inside LinkAnalyzer.kt).
- SHA-256 of the concatenation, in this order, of `app/src/main/java/com/yukthi/loanguard/core/` AdvanceFee.kt,
  AppRiskScorer.kt, ChatCapture.kt, IndicSignals.kt, KnownLenders.kt, LinkAnalyzer.kt, Models.kt, RbiDirectory.kt,
  ThreatClassifier.kt, Warnings.kt (90,777 bytes):
  `a0a79b7c0da2887926add83ea5442125f4e9d5d44155997b527a5b15a8fa6297`
- Per file: AdvanceFee 8dd67a07..., AppRiskScorer 94ae7675..., ChatCapture e29942d2..., IndicSignals 534e3650...,
  KnownLenders 735af54c..., LinkAnalyzer c65dd858..., Models 587e2d90..., RbiDirectory caf8de1a..., ThreatClassifier
  846314d7..., Warnings 48611dbc... Directory data `rbi_dla.csv` `219bc09c...` (unchanged).
- Not part of the detection hash, recorded for reference (they decide what may be analysed, not the result):
  OcrQuality.kt `53a949e7...`, OcrPreview.kt `f1a83b04...` (A3 changed OcrPreview).
- **The Holdout_40 evaluation must be scored against `detection-frozen-v3`.** Nobody opened, searched or scored the
  holdout. All development-set numbers are on sets the rules were tuned on.
- Output dump: `DetectionDumpTest` writes `app/build/detection-outputs.txt` (outputs only, no message text: set, id,
  Link Guard level, score and finding codes, threat decision, score and categories; plus 24 made-up Device Scan apps).
  At v3 it has 679 lines: real_dev60 60, Day-3 dev 180, Day 7 new 68, Day 8 pairs 80, benign12 12, OCR fixture texts
  255, scan 24; copied to `builds/detection-outputs-v3.txt` (git-ignored). The final gate diffs against it. The dump
  reads only the named development files; while writing it, a guard showed that a path whose name contains "holdout"
  exists under `app/src/test/resources`. It was not opened, listed or read; the dump skips any such path.

## Phase D: readable results (branch day8-ui)
- **D1 Link Guard:** four verdicts (High risk, Be careful, No obvious warning signs, Unable to assess), each with a shape
  and a word (never colour alone; "No obvious warning signs" uses neutral grey, not green). One fixed sentence names at
  most one reason category (`core/ResultSummary.kt`, display only, not part of the detection hash). "What to do now" is
  the filled main button on High/Medium, Protection Mode one tap below, Listen kept for High. "Why this result?"
  (closed by default, 48 dp, state announced) holds the advice, findings, "Technical score: N of 100. This is not a
  probability.", the bar and the signals note. OCR rules unchanged; OCR_NOT_ENOUGH maps to "Unable to assess".
- **D2 Device Scan:** "Apps that need attention: N", High first, compact rows (name, word plus shape, one-line reason,
  Review app, Protection Mode on High), "Review permissions" apps grouped under a closed expander, per-app Details
  (package, installer, signs with +points, access, directory). "About this scan" collapsed. No score in a row.
- **D3:** not done beyond D1/D2 (Evidence cards unchanged; cut order item 2).
- **D4:** type scale in `Type.kt` (verdict 30 sp, body 16-18 sp, buttons 18 sp, nothing under 14 sp,
  `Day8ContrastTest.noTextStyleBelowTheMinimum`); the 9 sp tab autosize removed; tab labels wrap, rows use heightIn.
- **D5:** `Day8ContrastTest` computes WCAG ratios from the theme: the light outline (98A2B3, 2.3-2.6:1) became 6E7787,
  the dark outline (6B7686, 2.9:1 on the amber card) became 7D8898; every pair now meets 4.5:1 text / 3:1 marks.
  Emulator screenshots (synthetic messages) at font scale 1.0/1.3/2.0 x en/hi/te for Link Guard empty, High (closed
  and open), Medium, No obvious signs, Device Scan and Evidence: no clipping or overlap seen; tab labels wrap at 2.0.
  Font scale reset to 1.0 afterwards. Device Scan rows checked with the synthetic DemoLoan (emulator only); one defect
  found and fixed (install source said twice in Details). Accessibility tree: the verdict is one node
  "High risk. Strong warning signs, mainly: ...". NOT RUN: Unable-to-assess, OCR preview/gate, Protection Mode and
  language-selector screenshots at every scale; a spoken TalkBack pass; the expander state (uiautomator does not show
  stateDescription; it is set in code).
- **D6:** `Day8ResultTest`: verdict mapping, main reason, score text (no "%", "not a probability" in en/hi/te), no
  safety promises in any string unless negated, typed "https://bit.ly/abc123" and "Pay Rs 500 fee" stay analysable.

## Phase tags (Day 8)
| Tag | Commit | Debug APK (bytes) | JVM tests |
|---|---|---|---|
| stable-d8-correctness | 858ba3f | 57,628,523 | 194 (0 failed, 2 skipped) |
| stable-d8-evidence | 3c9236b | 57,651,315 | 208 (0 failed, 2 skipped) |
| stable-d8-scan | 434439d | 57,651,071 | 215 (0 failed, 2 skipped) |
| stable-d8-ui | 094ad27 | 57,679,239 | 223 (0 failed, 2 skipped) |
| stable-d8-measure | 25e1de6 | documents only | 223 |

## Day 8 final checks (19 Dec 2026, 20:15-20:35 IST)
- **Gate on `day8`:** 223 tests, 0 failed, 2 skipped. Lint: 0 errors, 25 warnings, the same as before Day 8.
  check_strings OK. All four merged manifests have no INTERNET or network-state permission. The app has
  QUERY_ALL_PACKAGES; allowBackup is false.
- **Freeze:**
  - the detection dump (679 lines) is byte-identical to `builds/detection-outputs-v3.txt` (SHA-256 633a2ece...);
  - `git diff detection-frozen-v3..HEAD` on the 10 detection files is empty;
  - the detection hash is `a0a79b7c...6297`, equal to v3.
- **Development sets (tuned on; not independent accuracy).** Denominators are taken from the runner reports.

  | Set | Detector | Caught | False alarms |
  |---|---|---|---|
  | real_dev60 | Link Guard | 15/15 | 0/24 |
  | real_dev60 | Threat Shield (6 ambiguous counted as negatives) | 15/15 | 0/45 |
  | Day 3 dev | Link Guard | 60/60 | 0/60 |
  | Day 3 dev | threat classifier | 30/30 | 0/30 |
  | Day 7 new | Link Guard | 18/18 | 0/32 |
  | Day 7 new | Threat Shield | 18/18 | 0/32 |
  | Day 8 pairs | — | 40/40 | 0/40 |

  Measured on a synthetic test set written by the team, not on real messages.
- **Release APK** `builds/LoanGuard-day8-release.apk`:
  - built from a clean tree at 25e1de6 with `./gradlew clean :app:assembleRelease`;
  - 30,065,967 bytes; SHA-256 f89ba681299d539870c67bdf5ce61fd77caa54b0b664a8ee0871ce88a95bb9ce (in `builds/SHA256SUMS.txt`);
  - signed with the Android debug keystore, v2 scheme (certificate SHA-256 720340a7...). Signing is NOT CONFIRMED
    for submission;
  - ABIs arm64-v8a and armeabi-v7a; minSdk 26, targetSdk 37;
  - permissions: QUERY_ALL_PACKAGES, USE_BIOMETRIC, USE_FINGERPRINT and the app-private dynamic-receiver
    permission. No INTERNET. allowBackup is false.
- **Smoke test** of that APK on the emulator, synthetic data only:

  | Check | Result |
  |---|---|
  | Link Guard High risk ("High risk. Strong warning signs, mainly: an app file sent outside an app store.") | OK |
  | "Why this result?" score line ("Technical score: 100 of 100. This is not a probability.") | OK |
  | No obvious warning signs | OK |
  | OCR on the English sample: High risk with "Read from a picture" | OK |
  | Unreadable picture: gate shown, Analyse disabled | OK |
  | Typed `https://bit.ly/abc123` in that box: gate cleared, analysed | OK |
  | Device Scan with DemoLoan: "Apps that need attention: 1", High risk | OK |
  | Protection Mode | OK |
  | Language switch to Hindi and back | OK |
  | Save as evidence | OK |
  | PDF export (saved to Downloads) | OK |
  | JSON export, `verify_evidence.py --head` | OK, exit 0 |
  | Copy this export's hash and Copy current vault hash ("Hash copied") | OK |
  | Delete all after an export (vault empty, export facts gone) | OK |

  NOT RUN in the UI: "Unable to assess" (unit-tested only); the share chooser.
- **D5 screenshots:** the Evidence screenshots at each font scale came out black. This is the app's own
  FLAG_SECURE (`Config.SECURE_SCREENS`), so Evidence layout at 1.3 and 2.0 was NOT checked visually. Its text was
  read through the accessibility tree at 1.0.

## Day 8 device report: advance-fee misses (branch day8-fee, 19 Dec 2026)
Reported on the vivo with the Day 8 release:
- Issue 1: "...Pay a ₹750 release charge before receiving the funds." gave 10, No obvious warning signs,
  whether typed or read from a picture.
- Issue 2: a Hindi fee demand was caught when typed (35) but not when read from a picture (10).

**Root causes**, each reproduced first (`docs/day8_fee_before.txt`, OCR fixtures in
`app/src/test/resources/ocr/fee`):
1. **Typed English:** `AdvanceFee` needs a word that puts the payment before the payout. "before receiving" and a
   fee named after the payout ("release charge") were not among those words. Same gap: "disbursal charge before
   getting the money", Romanised Telugu "raakamundu".
2. **Hindi picture text:** ML Kit (emulator, renders of the message) reads ₹ as the Devanagari letter श glued to the
   number ("श350", or "श्350" on a wide image). The fee rule needs ₹, Rs or a fee word next to the amount, so the
   finding was lost. On narrow images ML Kit also breaks the line mid-sentence. Every sentence rule splits at a line
   break, so "Pay a 750 release charge" and "before receiving the funds." became two sentences. The English picture
   text also loses the ₹ ("750") or reads it as 7 ("735,000").
3. **False alarm found while testing:** "fee will be deducted from the amount **we send** you" counted "send" as
   a demand. "mandatory ... will be deducted from your loan" counted "mandatory" as one.

**Changes:**
- `AdvanceFee`:
  - "before receiving / getting / crediting / disbursing / transferring / you receive";
  - "release / disbursal / disbursement / unlock fee or charge";
  - Romanised Telugu "-mundu";
  - "we / I / they (will) send / transfer / pay / remit" is removed before the demand check;
  - a sentence saying the fee is deducted, adjusted or taken from the loan counts only with an explicit order to
    pay. "Pay 999 now; it will be adjusted later" is still caught.
- New `core/OcrText.forAnalysis`, applied ONLY to text read from a picture and ONLY for analysis:
  - joins a single line break after a line that does not end a sentence (blank lines and lines ending in
    . ! ? : । | keep their break);
  - turns a lone "श" or "श्" glued to digits back into "₹".

  The text shown, edited and saved as evidence is unchanged. The OCR quality gate still sees the raw text. The
  "read from a picture" wording is unchanged.
- No weight, score band or other rule changed. Every fee case stays at 35, Be careful; none is pushed to High.

**Results.** 26 team-written cases (`eval/day8_fee_cases.tsv`), en / hi / hi-Latn / te / te-Latn / mixed:

| | Fee demands missed | False alarms |
|---|---|---|
| Before | 5 of 11 (r01, r02, f01, f03, f05) | 2 of 15 (n01, n13) |
| After | 0 of 11 | 0 of 15 |

Emulator ML Kit output for the renders, analysed the way the app does:
- `hi_release_narrow`: 10 → 35, ADVANCE_FEE.
- `hi_release_wide`: 10 → 35.
- `en_release_wide`: 10 → 35.
- `en_release_narrow`: already 35 once the rule was fixed.
- The deducted-fee renders stay at 10.

These are synthetic, team-written messages, tuned on; not an accuracy figure.

**Side effects, checked:**
- All 679 v3 dump lines are identical (the v3 dev sets, pairs, benign12, raw OCR fixtures and scan rows).
- On the picture path, no benign OCR fixture changed. `english_scam` gains APPROVAL_LINK_UNNAMED (still HIGH 100).
- Threat Shield finds more in the threat chat samples once lines are joined, but Threat Shield never receives
  picture text in the app, so this has no effect there.

**Known limits:**
- Joining lines can merge two short chat bubbles when the first has no closing punctuation; ML Kit separates text
  blocks with the same single line break.
- An English ₹ read as "7" ("735,000") is not repaired.
- A Hindi OCR misspelling such as "पहुले" for "पहले" (seen in `hi_fee_narrow`) still loses the "before" signal
  in that render.
- Telugu screenshots are still not read.
- Checked on emulator renders only, not on screenshots from the vivo.

## detection-frozen-v4 (19 Dec 2026)
- Detection hash, the same 10 files as v3: `7c703c1a56ffd3a7cd26e37ad693be4c21463c2290a7605ecf61f36101ffc3ae`
  (92,377 bytes).
- Only `AdvanceFee` changed: prefix 1368646d, was 8dd67a07. The other nine are unchanged since v3, and so are
  OcrQuality and OcrPreview.
- New in the analysis path: `OcrText.kt` (prefix 8f40d822). Ten files + OcrText:
  `1ba0335014b9dba6b170d071a3eafe75ecddb10011691a654e1f8eed909809e0`.
- Dump: `builds/detection-outputs-v4.txt` (git-ignored), 988 lines, SHA-256 248d261f...ff9b. These are the 679 v3
  lines (identical) plus 14 raw OCR fee fixtures, 26 day8_fee cases and 269 ocrpath lines.
- `detection-frozen-v3` and `builds/LoanGuard-day8-release.apk` are kept unchanged. Holdout_40 was not opened,
  searched or scored. It must be scored against the tag that is submitted, once.

### Fee fix: build and checks (19 Dec 2026, 21:20-21:32 IST)
- **Merge:** `day8-fee` merged into `day8` at fdd63cd, tagged `stable-d8-fee`.
- **Gate:** 227 tests (0 failed, 2 skipped); lint 0 errors / 25 warnings; check_strings OK; all four merged
  manifests have no INTERNET or network-state permission.
- **Freeze:** detection hash `7c703c1a...` (v4). The dump is identical to `builds/detection-outputs-v4.txt`.
- **Development sets (tuned on), all unchanged:**
  - real_dev60: Link Guard 15/15 caught, 0/24 false alarms; Threat Shield 15/15, 0/45;
  - Day 3: 60/60 and 0/60; threat classifier 30/30 and 0/30;
  - Day 7 new: 18/18 and 18/18, 0/32 and 0/32;
  - Day 8 pairs: 40/40, 0/40.

  Measured on a synthetic test set written by the team, not on real messages.
- **Release APK** `builds/LoanGuard-day8-fee-release.apk`:
  - built from a clean tree at fdd63cd with `./gradlew clean :app:assembleRelease`;
  - 30,065,967 bytes, SHA-256 f9304cda8fcc585efe1fe759bab8d43ec4518879764d3d9528f5c9bbe71fbc59;
  - debug keystore v2, same certificate as before (720340a7...); signing NOT CONFIRMED for submission;
  - ABIs arm64-v8a and armeabi-v7a;
  - permissions: QUERY_ALL_PACKAGES, USE_BIOMETRIC, USE_FINGERPRINT and the app-private receiver permission;
    allowBackup false.

  The earlier `builds/LoanGuard-day8-release.apk` (f89ba681...) is kept.
- **Emulator smoke test of that APK** (synthetic data only):

  | Check | Result |
  |---|---|
  | Launch | OK |
  | Link Guard High risk | OK |
  | "Why this result?" (100 of 100, not a probability) | OK |
  | No obvious warning signs | OK |
  | Hindi fee picture | Be careful, OK |
  | English fee picture | Be careful, OK |
  | Deducted-fee picture | No obvious warning signs, OK |
  | English demo screenshot | High risk, OK |
  | Unreadable picture gate | OK |
  | Typed URL in the picture box | analysed, OK |
  | Device Scan ("Apps that need attention: 1") | OK |
  | Protection Mode | OK |
  | Hindi switch | OK |
  | Save as evidence | OK |
  | PDF export | OK |
  | JSON export (`verify_evidence.py --head`) | exit 0, OK |
  | Copy hash | OK |
  | Delete all after export (vault empty, facts gone) | OK |

  NOT RUN: "Unable to assess" in the UI (unit tests only); typed Hindi in the app UI (adb cannot type it; JVM test
  r03 covers the analysis); anything on the vivo.

## Day 8 vivo report: Telugu WhatsApp threat not saved (branch day8-telugu-threat, 19 Dec 2026)
Reported: on the Day 8 release on the vivo, an English and a Hindi test threat sent through WhatsApp were saved. The
Telugu one was not: "ఈరోజు అప్పు తీర్చకపోతే నీ వ్యక్తిగత ఫోటోలను మీ బంధువులకు పంపిస్తాం." ("If you don't repay
the debt today, we'll send your personal photos to your relatives.") The harmless messages were correctly not saved.

**Root cause: classification.** Notification extraction and saving were not the cause.
- `ThreatClassifier.classify` on the exact sentence gave isThreat=false, score 0, no hits.
- The photo and relatives threat groups need a payment condition in the same sentence. The Telugu condition list
  had కట్టకపోతే / చెల్లించకపోతే / ఇవ్వకపోతే, but not తీర్చకపోతే ("if you don't repay"), and no Romanised "teerchaka-".
- The direct-threat group, which needs no condition, matches Telugu "your photos" only when the two words are
  adjacent ("నీ వ్యక్తిగత ఫోటోలను" has an adjective in between). This group was left as it is on purpose:
  widening it would also flag "we'll send your wedding photos to your relatives".
- **Emulator reproduction** (synthetic `cmd notification post` from the watched Shell app, LoanGuard v4 fee APK): the
  notification text arrived unchanged, but only the English threat was saved (1 record).

**Fix:** `localCoercion` now counts తీర్చకపోతే / తీర్చకుంటే, Romanised teerchaka- / tirchaka- / theerchaka-, and any
Telugu "-కపోతే" only after a debt word (అప్పు, బాకీ, డబ్బు, లోన్, రుణం, ఈఎంఐ, వాయిదా, loan, emi) in the same
clause. "వర్షం రాకపోతే" ("if it doesn't rain") stays harmless. No weight, group or other language changed.

**Results.** 16 team-written cases (`eval/day8_telugu_threat_cases.tsv`) in te, te-Latn, mixed, en and hi:

| | Threats caught | Harmless flagged |
|---|---|---|
| Before | 5 of 8 (missed t01, the reported message; t05 Romanised; t06 mixed) | 0 of 7 |
| After | 8 of 8 | 0 of 7 |

- The capture path (`ChatCapture.threats`) gives the same results.
- **Emulator, fixed debug build:** the Telugu threat was saved. The two harmless Telugu notifications (wedding photos;
  "if it doesn't rain") were not. The JSON export holds exactly the English and Telugu threats and verifies OK
  (2 records).
- **Known gap, not fixed here (b08, `known-fp`):** Hindi "आज समय नहीं मिला तो शादी की फोटो रिश्तेदारों को कल भेज देंगे"
  (harmless) is flagged. An older rule counts "नहीं ... तो" as a payment condition even with no money word.
- **Unchanged:** all 988 v4 dump lines are identical, and so are the dev sets.

## detection-frozen-v5 (19 Dec 2026)
- Detection hash, the same 10 files: `39e634479fb54a1a78146e0c2a8e26e9c40f9132fee5f9f9cf872b284f209161`
  (92,891 bytes).
- Only `ThreatClassifier` changed since v4 (prefix f71fdbba). Ten files + OcrText:
  `359ce4425bc05e62459e017eccef1e787786b3fca6f3d8886b554da42e5ceb98`.
- Dump: `builds/detection-outputs-v5.txt` (git-ignored), 1,004 lines, SHA-256 c00c494f...238d. These are the 988 v4
  lines (identical) plus 16 day8_te_threat lines.
- v3, v4 and `builds/LoanGuard-day8-fee-release.apk` are kept unchanged. Holdout_40 was not opened, searched or
  scored.
- The phone serial in DEVICE_CHECKLIST is now `<device-serial>`. Git history was not rewritten, so earlier commits
  still contain it.

### Telugu threat fix: build and checks (19 Dec 2026, 21:48-22:08 IST)
- **Merge:** `day8-telugu-threat` merged into `day8` at b8d7449, tagged `stable-d8-te-threat`.
- **Gate:** 229 tests (0 failed, 2 skipped); lint 0 errors / 25 warnings; check_strings OK; all four merged
  manifests have no INTERNET or network-state permission. The dump equals `detection-outputs-v5.txt`.
- **Development sets (tuned on), all unchanged:**
  - real_dev60: Link Guard 15/15 caught, 0/24 false alarms; Threat Shield 15/15, 0/45;
  - Day 3: 60/60 and 0/60; 30/30 and 0/30;
  - Day 7 new: 18/18 and 18/18, 0/32 and 0/32;
  - Day 8 pairs: 40/40, 0/40.

  Measured on a synthetic test set written by the team, not on real messages.
- **Release APK** `builds/LoanGuard-day8-te-release.apk`:
  - built from a clean tree at b8d7449 with `./gradlew clean :app:assembleRelease`;
  - 30,065,967 bytes, SHA-256 34309cc4e4add72150a049c0843f6fc13b8c83b9e3c7eb251779dabf21169f80;
  - debug keystore v2, certificate 720340a7..., same as before; signing NOT CONFIRMED for submission;
  - arm64-v8a and armeabi-v7a; same permissions as before.

  The fallback `builds/LoanGuard-day8-fee-release.apk` (f9304cda...) is kept.
- **Emulator smoke test of that APK** (synthetic data only):

  | Check | Result |
  |---|---|
  | Telugu threat notification | saved (2 → 3 records), OK |
  | Harmless Telugu notification | not saved, OK |
  | Link Guard High risk ("an app file sent outside an app store") | OK |
  | "Why this result?" score line | OK |
  | No obvious warning signs | OK |
  | Hindi and English fee pictures | Be careful, OK |
  | Deducted-fee picture | No obvious warning signs, OK |
  | English demo screenshot | High risk, OK |
  | Unreadable picture gate | OK |
  | Typed URL in the picture box | OK |
  | Device Scan | OK |
  | Protection Mode | OK |
  | Telugu UI switch | OK |
  | Save as evidence | OK |
  | PDF export | OK |
  | JSON export | OK |
  | Copy this export's hash ("Hash copied") | OK |
  | Delete all after export | OK |

  The first scripted pass misreported four steps: High risk scored 60 because my script typed the text
  incompletely, and three confirmation messages were not seen. Each was re-run step by step and passed.
- **Cleanup:** the emulator's synthetic vault was deleted and the test notifications cancelled afterwards.
- **NOT RUN:** anything on the vivo; the PDF's Telugu text was not read back (the PDF's Indic text cannot be copied
  reliably, a known limit); "Unable to assess" in the UI.

## Day 9: first-run setup guide and Threat Shield status (20 Dec 2026, branch `day9-onboarding`)
A usability change only. Detection stays at `detection-frozen-v5`; no detection tag.

**Phase 0 baseline (on `df9d78d`, before any code):** detection hash `39e63447...9161` (v5); `git diff
detection-frozen-v5..HEAD` on the 10 files empty; dump 1,004 lines, identical to `builds/detection-outputs-v5.txt`;
fallback `builds/LoanGuard-day8-te-release.apk` SHA-256 `34309cc4e4add72150a049c0843f6fc13b8c83b9e3c7eb251779dabf21169f80`
(unchanged); lint 0 errors / 25 warnings; check_strings OK; four merged manifests without INTERNET or network state.

**EvalTest is excluded from every Day 9 gate (team lead's decision, Option A).** `EvalTest.evaluate()` calls
`load("holdout")` on every run (to count rows, even without `EVAL_HOLDOUT=1`), so running it reads
`app/src/test/resources/eval/holdout.tsv`. The Day 9 rule is never to read a path containing "holdout". So the Day 9
totals below are **not the complete suite**: 228 tests at baseline (229 minus EvalTest's 1). EvalTest was not modified.
The Day 3 dev numbers (60/60, 0/60; 30/30, 0/30) are **NOT RE-RUN**: only EvalTest scores them. The Day 3 dev lines in
the detection dump are byte-identical to v5, which shows unchanged outputs but is not a re-run of the scores.
Note: `CoreSelfTest` is in package `com.yukthi.loanguard.core`; a `--tests com.yukthi.loanguard.*` list misses it, so
the gate lists it explicitly.

**What was added**
- `core/ShieldStatus.kt` (pure): OFF / CONNECTING / NOT_CONNECTED / NO_APPS / ACTIVE from access, listener connected,
  number of chosen apps, and "waited 8 s". Never ACTIVE without a chosen app; connected-but-not-granted is OFF.
- `core/OnboardingGate.kt` (pure): decision order done > in progress > existing-user signals > show.
  `OnboardingFlow` writes the flags. **In-progress precedence (team lead's addition):** `MainActivity.onCreate`
  runs the gate before any screen can change a setting; when it decides SHOW it writes `in_progress=true` (commit)
  first. The guide repeats that write before saving a language or opening notification settings. So a new user who
  picks a language or turns on access and then closes the app sees the guide again (from step 1 after a full close,
  or the same step after process death), instead of being taken for an existing user. "Start using LoanGuard" writes
  `done=true, in_progress=false, version=1`.
- Existing-user signals (existence checks only; no evidence is read or decrypted, the key is not touched):
  `lastUpdateTime > firstInstallTime`; a saved language; any chosen app; `files/evidence.bin*`, or the `capture` or
  `lock` preference files; notification access granted; the `protection` preference file. Any one: skip and mark done.
- **Setup guide** (language menu in the header) reopens the same three steps as a "revisit". It calls no flag write:
  `done` stays true and `in_progress` stays false, so an existing user never becomes a first-time user. A language
  change inside it uses the normal language setting. Back on its step 1 closes it.
- `Onboarding.kt`: the guide (Step N of 3; language buttons with fixed native names; Threat Shield step with "Open
  notification settings", "Skip for now", a live status line, and the restricted-settings hint plus "Open app info"
  only when access is still off after Settings was opened; getting-started step with "Open Evidence" for NO_APPS),
  the header status chip and its dialog, and `rememberShieldState` (re-read on resume and on tab or watch-list change,
  one 8 s grace timer). Step and guide mode are `rememberSaveable`.
- Share launch during first run: option (b). If the first launch is a share (text or image), the guide is not shown
  this time and not marked done (`in_progress` stays true), the share goes to Link Guard as before, and the guide
  appears on the next normal launch. A share arriving while the guide is open closes the guide the same way.
- `EvidenceScreen` gained only an `onWatchChanged` callback, so the chip updates when an app is ticked.
- 38 new strings in en/hi/te (machine-drafted, in `docs/TRANSLATION_REVIEW.md`). Tests: `ShieldStatusTest` (4, all 24
  input combinations), `OnboardingGateTest` (9, all 256 decision rows plus interrupted-after-language,
  interrupted-after-access, interrupted-then-updated, finish, existing user, revisit), `Day9StringsTest` (2).

**Gates on `day9-onboarding` (EvalTest excluded):** 243 tests, 0 failed, 2 skipped (the same two benchmarks:
`ScalabilityBenchmark.evidenceLog`, `.notificationPath`); lint 0 errors / 25 warnings (same issues as before, none in
new files); check_strings OK (436 English entries); four merged manifests: no INTERNET, no ACCESS_NETWORK_STATE,
`allowBackup="false"`, app permissions unchanged (QUERY_ALL_PACKAGES, USE_BIOMETRIC, USE_FINGERPRINT, the
dynamic-receiver permission). **Freeze:** hash `39e63447...9161` = v5; diff on the 10 files empty; dump identical to
v5; EvidenceChain, EvidenceCodec, Digest, OCR files, ThreatNotificationService, SecureStorage, EvidenceRepository and
assets unchanged. **Dev sets (tuned on; not independent accuracy):** real_dev60 Link Guard 15/15 caught, 0/24 false
alarms; Threat Shield 15/15, 0/45; Day 7 new 18/18 and 18/18, 0/32 and 0/32; Day 8 pairs 40/40, 0/40; Day 3 NOT
RE-RUN (see above). Holdout_40 was not opened, listed, searched or scored.

**Emulator checks (Pixel 8 AVD, API 37, `emulator-5580`, debug build, synthetic data only; screenshots in
`builds/d9-shots/`, git-ignored, emulator images):**
- Fresh install: step 1 appears; `in_progress=true` was on disk before any tap.
- Telugu chosen on step 1: same step in Telugu; `language=te` saved after `in_progress`.
- Step 2 "Open notification settings": `NotificationAccessSettingsActivity` resumed. Process killed (`am kill`) while
  in Settings, Back: step 2 restored, in Telugu. Access still off: restricted hint and "Open app info" shown; "Open
  app info" opened the app's settings page.
- Access granted (`cmd notification allow_listener`): status "on and connected" (the connecting phase passed before
  the first UI dump).
- **Interrupted onboarding:** with language saved and access on but setup not finished, force-stop and relaunch:
  the guide came back at step 1 (Telugu).
- Back on step 3 went to step 2. "Open Evidence" finished setup and selected the Evidence tab; flags `done=true`,
  `in_progress=false`, `version=1`. Chip "no apps chosen", matching the Evidence section.
- Ticking DemoLoan: chip "on for chosen apps" at once. DemoLoan "Send threat (English)": saved (0 → 1 record). The
  README Shell recipe also saved a record on the final debug build. A free-form English sentence I posted from Shell
  ("Pay your loan today or we will send your photos to all your contacts and call your family.") was not saved; that
  is the frozen classifier's decision, recorded here and not changed.
- Revoke (`disallow_listener`), bring app to front: chip "off" without restart.
- Granted but not connected: after `am force-stop` with access on, the listener was connected again before the first
  UI dump (about 2 s), so CONNECTING and NOT_CONNECTED could **not** be observed on the emulator. Unit tests cover
  them; no debug-only code was added.
- Setup guide reopened as an existing user (with a Hindi switch inside it): onboarding, language, watch prefs and the
  evidence file size identical before and after.
- Font scale 2.0 (Telugu, portrait and landscape), 1.5 (Hindi, portrait), 1.0 (English): no clipped text; all
  buttons reachable by scrolling; rotation kept the step. In landscape at 2.0 the header (name, offline pill, status
  line) takes about half the screen height; the tab content still scrolls. Cramped, recorded as a limit. Font scale
  and rotation settings restored (1.0, auto-rotate on).
- Share launch on a fresh install: text went to Link Guard, no guide, `in_progress` true; next normal launch showed
  step 1. Skip path: chip "off"; its dialog offered "Open notification settings"; Link Guard typed text gave High risk;
  Device Scan flagged DemoLoan; no guide after force-stop and relaunch.
- **Upgrade:** clean emulator, `LoanGuard-day8-te-release.apk` (34309cc4...), Hindi, one synthetic manual record,
  DemoLoan ticked; then `adb install -r` of the Day 9 debug build: no guide; Hindi kept; 1 record; DemoLoan still
  ticked; chip "धमकी शील्ड: बंद"; the gate wrote `done=true`. JSON export verified with `tools/verify_evidence.py`
  ("OK: 1 records verified", head hash equal to the one on screen); PDF export written (48,351 bytes). OCR through
  "Pick screenshot" (an older synthetic Hindi fee screenshot already on the emulator): Be careful, fee asked before
  the loan.
- One observation not reproduced: once, a UI dump right after a force-stop and relaunch showed the chip dialog's
  title. Three retries did not show it. To be safe the dialog's open state is no longer saved, so it cannot reappear
  on its own.
- The emulator's image share from `adb shell am start ... EXTRA_STREAM content://media/...` reported "could not be
  read" (the shell's URI grant does not reach the app); the photo picker path worked. Not a Day 9 change.

**Fix found by the release smoke test (commit 5c0d0fd).** The first release build (`019a2758...3739`, from 7b6727e,
never installed on a phone) failed the grant path: after "Open notification settings", granting access and pressing Back
at once, step 2 stayed on "Notification access: off" (with the restricted hint) for at least 5 s, while
`settings get secure enabled_notification_listeners` listed LoanGuard and the listener was bound. Reopening the app
later showed the right state. Cause: `hasNotificationAccess` (the enabled-listener list through
`NotificationManagerCompat`) read stale in this process right after resume, and the listener had connected while
Settings was in front, so no later change triggered a re-read. Fix in `Onboarding.kt` only: the guide and chip ask
`NotificationManager.isNotificationListenerAccessGranted` (API 27+; API 26 keeps `hasNotificationAccess`), and re-read
access when the listener connects or disconnects. Before the fix, every complete run of this sequence failed (3 of 3,
plus one run whose dump was empty); after it, 4 of 4 showed "on and connected"; revoke and re-grant still flip the chip
(2 of 2). The superseded APK file was replaced. All gates were re-run after the fix with the same results as above.
**Not changed, recorded only:** `CaptureStatus.hasNotificationAccess` and the Evidence section's capture line still
use the old check, so in that same moment the Evidence section may also say access is off until the next resume.

**Release build (Day 9 candidate, NOT the submission candidate until the team lead says so):**
- `builds/LoanGuard-day9-onboarding-release.apk`, 30,125,471 bytes, SHA-256
  `b255da1590c8ea7409266210d5a082057d8374d4154b843b100d03576d42fd12` (a checksum of the APK file, not a Git commit;
  in `builds/SHA256SUMS.txt`). Built from a clean tree at 9813952 (local tag `stable-d9-onboarding`) with
  `./gradlew clean :app:assembleRelease` (same recipe as day8: ABI filter arm64-v8a + armeabi-v7a, R8 optimisation
  off). Signed with the Android debug keystore, v2 only, one signer "C=US, O=Android, CN=Android Debug", certificate
  SHA-256 720340a7...cc4c (same as day8). Production signing NOT CONFIRMED. minSdk 26, targetSdk 37, versionCode 1.
- `aapt dump permissions`: identical to `LoanGuard-day8-te-release.apk` (QUERY_ALL_PACKAGES, USE_BIOMETRIC,
  USE_FINGERPRINT, the dynamic-receiver permission); no INTERNET; `allowBackup` false.
- Superseded first build `019a2758...3739` (from 7b6727e) failed the smoke test (see the fix above) and was replaced.
- The fallback `builds/LoanGuard-day8-te-release.apk` (34309cc4...) is unchanged and remains the submission
  candidate until the team lead approves Day 9.
- **Emulator smoke test of that exact APK** (synthetic data only):

  | Check | Result |
  |---|---|
  | Fresh install: step 1 appears | OK |
  | Grant path: Open notification settings (Settings screen resumed), grant, Back at once | step 2 "on and connected", OK |
  | Step 3 "no apps chosen" + "Open Evidence" | finished, Evidence tab, OK |
  | Tick DemoLoan | chip "on for chosen apps", OK |
  | DemoLoan English threat | saved (0 → 1 record), OK |
  | Force-stop and relaunch | no guide, OK |
  | Skip path | chip "off"; no guide after relaunch, OK |
  | Upgrade: day8-te APK with Hindi, 1 synthetic record, DemoLoan ticked, then `install -r` | no guide; Hindi; 1 record; DemoLoan ticked; chip "धमकी शील्ड: बंद", OK |

  Two scripted passes of the upgrade setup failed to add the record on the day8 build (my script, not the app); the
  third pass was done step by step and is the one reported.

**Known limits and not verified**
- The restricted-settings case (greyed-out switch for an APK installed from a file manager or browser) cannot be
  reproduced with `adb install`. Only the wiring was checked: hint and "Open app info" appear only when access is
  still off after returning from Settings. Real-phone check is in `tools/DEVICE_CHECKLIST.md`.
- NOT_CONNECTED was never seen on the emulator. On the vivo, `force-stop` restarts the listener within ~2 s (Day 8),
  so it may be rare there too.
- For the first 8 s after access is granted, the chip says "connecting…" while the Evidence section (unchanged) says
  "Access is on but capture is not running". Both are true; the wording differs on purpose and was not changed.
- The chip re-reads the chosen-app count on resume, tab change and ticking in Evidence; there is no preference
  listener.
- Nothing on the vivo was run. The Day 9 APK was not installed on any phone.

# Day 10: stabilisation of six vivo findings (20 Dec 2026, branch `day10-stabilization`)
Stabilisation only: no new feature, permission, dependency, model or network code. Holdout_40 not opened, listed,
searched or scored. EvalTest excluded as on Day 9 (it reads `holdout.tsv`), so every JVM total below is **partial**.

## Phase 0: baseline (no code change)
- `day9-onboarding` tip `c58d398` (docs) over `9813952` (release source, tag `stable-d9-onboarding`);
  `detection-frozen-v5` (2ef3ac3) and `stable-d9-onboarding` are ancestors. Tree clean (only ignored files).
- `day10-stabilization` created from `c58d398`; local tag `d10-cp0`.
- APKs match `builds/SHA256SUMS.txt`: day8-te `34309cc4...9f80`, day9-onboarding `b255da15...fd12`.
- 10-file detection hash `39e63447...9161` = v5. Dump 1,004 lines, byte-identical to `builds/detection-outputs-v5.txt`;
  copied to `builds/detection-outputs-d10-base.txt` (git-ignored).
- Baseline JVM: 243 tests, 0 failed, 2 skipped (`ScalabilityBenchmark.evidenceLog`, `.notificationPath`).
  Command: `./gradlew :app:testDebugUnitTest $(sh /tmp/lg_tests.sh .)`, where the script emits one
  `--tests <package>.<Class>` for every top-level `class` declared under `app/src/test` except `EvalTest`
  (class names, not file names: `Day4FeatureTest.kt` and `Day4StateTest.kt` declare differently named classes;
  `CoreSelfTest` is in package `...core`). A first attempt that used file names ran 217 tests and was discarded.

## Phase 1: tests first (team-written after seeing the failures; NOT independent evaluation data)
New files: `Day10FindingsTest` (A, B, C, E, typed/picture parity), `Day10CounterexamplesTest` (benign, deducted,
negations, adverts, household, non-money numbers, URLs, after-payment non-fees, Threat Shield equivalents),
`Day10OcrUrlTest` (D, plus a gate table of every OCR fixture), `Day10VerdictTest` (F, strings).
`core/OcrUrlRepair.kt` was added as a stub returning null so the D tests compile for the red run.
**Threat Shield set:** the exact 4 threats and 5 harmless messages used on the vivo are not recorded in NOTES,
`tools/DEVICE_CHECKLIST.md`, `tools/demo` or the tests. The test uses EQUIVALENTS (DemoLoan's English, Hindi and Telugu
threats, the Day 8 Telugu repayment threat, five harmless en/hi/te messages). This is **not an exact replay** of the
physical-device messages. The five "vivo benign" Link Guard inputs are also equivalents written from the descriptions
in DAY10_PROMPT.md, except the two quoted exactly there.

Exact outputs on the v5 code (reproduction):
| Input | Score | Findings | Heading |
|---|---|---|---|
| A "Your 45000 loan is ready. Deposit 650 before the amount is released." | 10 LOW | NO_LENDER_NAMED | No obvious |
| B "The approved credit amount will be transferred after you pay the activation charge of ₹450." | 0 LOW, not loan | none | No obvious (not a loan offer) |
| C "Pay 800 before receiving the loan." | 10 LOW | NO_LENDER_NAMED | No obvious |
| C with ₹ "Pay ₹800 before receiving the loan." | 35 MEDIUM | ADVANCE_FEE, NO_LENDER_NAMED | Be careful |
| E "Personal loans available up to ₹2 lakh. ..." | 0 LOW, not loan | none | "does not look like a loan offer" |
| "https://bit.ly/demo123" | 15 LOW | SHORT_LINK | No obvious |
| Gate: "https://bit. ly/demo123" | UNREADABLE | GIBBERISH_LATIN, NO_SENTENCES | |
| Gate: "https://bit.ly/demo123" (corrected) | UNREADABLE | NUMBERS_AND_UI_ONLY | |

## Phase 2: root causes (confirmed in code before any production edit)
- **A, confirmed.** `AdvanceFee.demanded`: noun (deposit, amount), demand (`deposit (?=\d)`) and the loan named all hold;
  `upfront` has no "before the amount/money/funds is released/credited/transferred/disbursed/sent" form.
- **B, confirmed (both gaps).** `loanContext` IS already true ("credit" + "approved"), but it only feeds the older
  `advanceRegex` path, which has no trigger here; `AdvanceFee.demanded` is gated by `namesLoan || claimsRbi`. And
  `upfront` has no "after / once / until you pay" form. "activation charge": `charge` is already a noun; no new word.
- **C, corrected.** With ₹ the sentence is already caught (35). Without it, `noun` fails: no fee word and no currency
  (also `\brs\b` misses "Rs800", no word boundary between "s" and "8"). "prior to receiving" is not an ordering word.
  The recogniser side is examined on the emulator in Phase 7.
- **D, confirmed, plus a third flaw.** (1) `ly/demo123` is not URL-like (no dot), so it is NOISE, and with 0 words
  GIBBERISH_LATIN and NO_SENTENCES fire. (2) The corrected lone URL is one NEUTRAL token, so content = 0 and the
  early branch returns UNREADABLE / NUMBERS_AND_UI_ONLY. (3) Not in the prompt: `OcrPreview.edit` keeps the original
  read's quality (effective = worse of original and current), so even a perfect hand correction of the broken read
  stays blocked. There is no general TLD list; the only one is inside `LinkAnalyzer.urlRegex`'s bare-site part (com,
  in, net, ...); `ly` is covered only by the shortener hosts.
- **E, corrected.** Root cause is the whole-word match (`" loan "` misses "loans"), as analysed. But making
  `loanOffer` match "loans" would also run the lender-identity branch and add NO_LENDER_NAMED (+10). So the fix counts
  "loans" for `loanRelated` only (the explanation), not for `loanOffer`, `namesLoan` or `loanContext`. Users of
  `loanRelated`: `ResultSummary.verdict` (only `!loanRelated` → No obvious), `MainActivity` (OCR view level,
  `explain_no_signs_not_loan`, the score block). The dump does not record `loanRelated`; 2 dev texts flip
  (day3_dev #62, #72), no score change. **Found, not fixed (no reported finding):** a fee demand that says only
  "loans" (plural) gets no ADVANCE_FEE, because `namesLoan` has the same whole-word match.
- **F, confirmed.** `ResultSummary.verdict` maps every LOW to NO_OBVIOUS_SIGNS. Dev-set count (414 inputs, 308 LOW):
  90 LOW results have a finding with points; only 2 have one that is not lender identity (day3_dev #76, #120,
  URGENCY 8). Excluding lender-identity findings keeps the weak heading rare, as asked.
- **Threat Shield:** `ChatCapture` and `ThreatClassifier` do not call `LinkAnalyzer` or `AdvanceFee`; the A/B/C/E
  rules cannot change capture. Their tests are still run.

## Phase 3: detection fixes (commits d077eb6, 5a9c2d5; tag `d10-cp3`)
Each new rule needs all three: **lending context** (the caller: `namesLoan || claimsRbi || loanContext`), a
**payment demand** (the existing `demand` list, or `payOrder` when the sentence says the fee is deducted) and
**payment-before-funds ordering**, in the same sentence. No weight, score band or threshold changed.
- **A** (`AdvanceFee.upfront`): "before / prior to + (the|your)? (loan|credit)? amount|money|funds|loan|credit|cash +
  (is|are|will be|gets|being)? released|credited|transferred|disbursed|sent|paid out".
- **B** (`AdvanceFee.afterYouPay` + `fundsMove`, and the `LinkAnalyzer` gate): "after / once / until you
  pay|deposit|send|transfer|remit" (not "pay nothing / no / zero") counts only when the same sentence says the
  loan/credit/amount/money/funds "will (only)? (not)? be released|credited|transferred|disbursed|sent|paid out".
  `AdvanceFee.demanded` now also runs when `loanContext` holds (credit plus offer wording). No new fee word.
- **C** (`AdvanceFee.bareAmount`): a bare number counts as the payment only directly after pay|send|deposit|transfer|
  remit (optional rs/inr), and never when followed by a time, date, %, ordinal, a month or a span of
  days/hours/weeks/months/years. Plus "prior to" next to the existing "before receiving/getting/...".
- **E** (`LinkAnalyzer`): `loanRelated = loanOffer || "loans" || findings`. Only the flag changes; no finding, score.
- **Threat Shield:** `ChatCapture`/`ThreatClassifier` share none of these rules; their tests and the 4 + 5 equivalent
  messages were run anyway (unchanged).

## Phase 4: OCR gate (D) and verdict presentation (F) (commits ea6a3d4, 408aadc, 8877d29; tag `d10-cp4`)
- **D1 URL-only acceptance** (`OcrQuality`): text made of at least one whole link (`LinkAnalyzer.isWellFormedUrl`:
  http(s):// or www. or a shortener or bare site, host with a dot and a letter ending), with at most numbers and
  chat-app labels beside it, is not judged on sentences (NO_SENTENCES) or length (TOO_SHORT), and no longer takes the
  early NUMBERS_AND_UI_ONLY exit. Gibberish, symbols, script, Devanagari share and low confidence still apply.
- **D2 edit after a bad read** (`OcrPreview`): when the current text is URL-only and the original read was doubted only
  for its shape (NO_SENTENCES, TOO_SHORT, GIBBERISH_LATIN, NUMBERS_AND_UI_ONLY), the original read no longer counts.
  A read doubted for low confidence, unknown script or symbols still counts (worst of both, as before).
- **D3 suggestion** (`OcrUrlRepair`, `OcrScreen`): only for picture text, only one unambiguous place, only the spaces
  removed. Endings: `LinkAnalyzer.siteEndings` (the list that was inside `urlRegex`, moved to a named list, same
  regex) plus the endings of `LinkAnalyzer.shorteners`. No new TLD list. A `.in` or any other ending outside these is
  not suggested (the user can correct by hand). Shown as "This link may have been read with a space in it. Did you
  mean ...?" + "Use this link"; the tap puts the joined text in the editable box; nothing is analysed until Analyse.
- **F** (`ResultSummary`, `MainActivity`): `WEAK_SIGNALS` "Some minor warning signs" when the level is LOW and a
  finding with points is not lender identity only (NO_LENDER_NAMED, LENDER_UNVERIFIABLE, NAMED_APP_NOT_IN_DIRECTORY).
  Neutral colours, a rounded mark with "!", no "What to do now"/Protection Mode, "Why this result?" as before. A link
  sign is named in plain words ("the link hides or disguises where it goes"; "uses a website ending often used by
  throwaway sites" for ODD_TLD; "is not encrypted" for PLAIN_HTTP) and ends "the message is not confirmed safe". Same
  mapping for OCR_NO_SIGNS; OCR_NOT_ENOUGH stays "Unable to assess". Dev sets: 2 of 308 LOW results change heading.
  Five states: No obvious / Some minor / Be careful / High risk / Unable to assess. No score, level or finding changes.
- 9 strings in en/hi/te (hi/te machine-drafted, listed in `docs/TRANSLATION_REVIEW.md`).

## Red/green (24 new tests; before = v5 code with the null stub, after = 8877d29)
| Test | Before | After |
|---|---|---|
| Day10FindingsTest.findingA_payBeforeAmountReleased | red (4 of 6 missed) | green |
| Day10FindingsTest.findingB_fundsMoveOnlyAfterYouPay | red (4 of 6 missed) | green |
| Day10FindingsTest.findingC_bareAmountAfterPayVerb | red (5 of 7 missed) | green |
| Day10FindingsTest.findingC_pictureTextWithBreaksAndSpaces | red (3 of 3) | green |
| Day10FindingsTest.findingE_pluralLoanAdvertIsLoanRelatedWithoutRaising | red | green |
| Day10FindingsTest.typedAndPictureTextGiveTheSameFindings | red | green |
| Day10FindingsTest.noFeeCaseIsPushedToHighByTheFeeAlone | green | green |
| Day10CounterexamplesTest (4 tests: benign, e-mail query, @ in query/fragment, Threat Shield 4+5) | green | green |
| Day10OcrUrlTest.splitLinkGetsAConfirmableSuggestion | red | green |
| Day10OcrUrlTest.acceptedSuggestionIsAnalysableAndShortLinkFires | red | green |
| Day10OcrUrlTest.handCorrectedOrDirectlyReadUrlIsAnalysable | red | green |
| Day10OcrUrlTest.brokenReadIsShownUnchanged..., noSuggestionWhenNotUnambiguous, otherReasonsStillApply, writeFixtureGateTable | green | green |
| Day10VerdictTest.lowWithARealSignIsWeak | red | green |
| Day10VerdictTest.weakHasNoMainActionAndNamesTheLink | red | green |
| Day10VerdictTest.newStringsInAllLanguages, weakWordingIsNeitherReassuringNorAlarming | red | green |
| Day10VerdictTest.otherStatesUnchanged, presentationNeverChangesTheResult | green | green |
Total 13 red → 0 red. The string-key list in Day10VerdictTest grew from 5 to 9 keys when the strings were written.

## Phase 5: freeze (detection files changed → `detection-frozen-v6`)
- `git diff detection-frozen-v5..8877d29 --stat` on the 10 files: AdvanceFee.kt (+30/-2), LinkAnalyzer.kt (+34/-4); the
  other eight unchanged. OcrQuality, OcrPreview, OcrUrlRepair, ResultSummary, UI files and strings are NOT part of the
  10-file hash.
- **New 10-file hash** (same method, 96,606 bytes): `3ec51ec210403e33fb5827420785eb0132eef5adbea6cc68a682983cb6ec52cc`.
  **The v5 hash `39e63447...9161` no longer applies.** Ten files + OcrText:
  `f23f86c4a8c5b8b5566d24ebe0e7f5a4c1de78499fc26413fde9f9042767d7a0`. Prefixes: AdvanceFee dac18303, LinkAnalyzer
  c43fa221; OcrQuality 8f5eec31, OcrPreview e478d0d0, OcrUrlRepair 0b27e6f5, ResultSummary 8b3c0188.
- **Dump:** 1,004 lines, **byte-identical** to `builds/detection-outputs-d10-base.txt` and to v5 (SHA-256 c00c494f...238d).
  No line changed, so no change needs explaining: none of the dev, pair, benign, OCR-fixture or scan texts uses the
  new forms. Saved as `builds/detection-outputs-v6.txt` (git-ignored). The dump does not record `loanRelated` (E).
- **Dev sets (tuned on; regression check only, not accuracy):** real_dev60 Link Guard 15/15 caught, 0/24 false
  alarms (v5 15/15, 0/24); Threat Shield 15/15, 0/45 (same); Day 7 new 18/18 and 18/18, 0/32 and 0/32 (same);
  Day 8 pairs 40/40, 0/40 (same); Day 8 fee and Telugu threat sets pass (same). Day 3 dev: NOT RE-RUN (EvalTest
  excluded; its dump lines are identical). Measured on a synthetic test set written by the team, not on real messages.
- OCR gate table (all 269 OCR fixture texts, `Day10OcrUrlTest.writeFixtureGateTable`): before and after identical;
  no fixture is URL-only, so no row changed.
- `detection-frozen-v6` (local) is on **8877d29**, created only after the Phase 6 gates and the Phase 7 emulator pass.

## Phase 6: gates (on 8877d29, once)
- JVM: **267 tests, 0 failed, 2 skipped** (the same two benchmarks), EvalTest excluded (**partial suite**).
- Lint: 0 errors, 25 warnings (same count and ids as before; none in Day 10 files). `check_strings.sh` OK (445 English).
- Merged manifests (app and demoloan, debug and release): no INTERNET, no ACCESS_NETWORK_STATE, allowBackup="false".
- `aapt dump permissions` of the Day 10 APK: identical to the Day 9 APK (QUERY_ALL_PACKAGES, USE_BIOMETRIC,
  USE_FINGERPRINT, the dynamic-receiver permission). Empty diff.
- `git diff --stat day9-onboarding..8877d29`: NOTES.md, MainActivity.kt, OcrScreen.kt, core/AdvanceFee, LinkAnalyzer,
  OcrPreview, OcrQuality, OcrUrlRepair (new), ResultSummary, three strings.xml, four new tests. No Evidence, crypto,
  Device Scan scoring, Threat Shield service or onboarding file.

## Phase 7: release build and emulator (Pixel 8 AVD, API 37, arm64, `emulator-5580`, wiped; synthetic data only)
The vivo was connected over USB during this phase; every adb command went through a wrapper fixed to
`emulator-5580`. Nothing was installed, cleared or opened on the vivo. Screenshots: `builds/d10-shots/` (git-ignored,
emulator images; the Evidence tab blocks screenshots, so it was checked through UI dumps). Renders:
`builds/d10-ocr/` (git-ignored; macOS Helvetica 44 pt, 1080 px, and Kohinoor Devanagari for one ₹ variant).
| Check | Result |
|---|---|
| Typed A | Be careful, 35, fee asked before the loan |
| Typed B | Be careful, 25, ADVANCE_FEE |
| Typed C without ₹ / with ₹ | Be careful, 35 / Be careful, 35 |
| Typed E | No obvious warning signs, 0, "No obvious warning signs were found..." (not "does not look like a loan offer") |
| Five benign equivalents | all No obvious warning signs (EMI reminder 10, NO_LENDER_NAMED as on v5; e-mail query URL 0) |
| `https://bit.ly/demo123` / `@`-userinfo URL | Some minor warning signs, 15, link sign named, no main action |
| Picture A / B / C no ₹ / C ₹ (Helvetica) / C ₹ (Kohinoor) | all Be careful, "Read from a picture" |
| What ML Kit returned for ₹ | **dropped** in every render: "Pay 800 before...", "charge of 450" |
| Picture of `https://bit.ly/demo123` | read as "**htps**://bit.ly/demo123" (one t lost): rejected (numbers/labels only), no suggestion (not the split shape), Analyse off; hand-corrected to https: Analyse on, Some minor warning signs |
| Picture of `https://bit. ly/demo123` | read exactly with the space; text unchanged; rejected (gibberish, no sentences, as on the vivo); suggestion shown; "Use this link" → `https://bit.ly/demo123` in the editable box; Analyse → Some minor warning signs |
| Telugu te_03 / te_01, blank | rejected as before, Analyse off |
| Blurred English chat | read and analysed as before (No obvious, picture wording) |
| Threat Shield equivalents (Shell notifications, en/hi/te) | 4 of 4 threats saved, 0 of 5 harmless saved (JSON check: counts only) |
| Day 9 chip / setup guide | "off" → "on for chosen apps" after access + ticks; guide reopens and closes |
| In-place upgrade: Day 9 APK, Hindi, 1 manual synthetic record, DemoLoan ticked, then `install -r` Day 10 | no guide; Hindi kept; 1 record; chain "verified"; DemoLoan ticked |
| JSON export + `verify_evidence.py --head` | "OK: 1 records verified", head matches (and later 5 records) |
| PDF export | 48,394 bytes, valid |
| Device Scan DemoLoan | Be careful, then High risk with Contacts + SMS granted; Protection Mode opens |
| Fresh install | step 1 of the guide |
| Font 1.0 and 2.0, en/hi/te: weak result and link suggestion | all visible inside the screen width, buttons reachable; te 2.0, hi 2.0, en 2.0 checked by eye |
| Rotation | weak result kept in landscape and back; the picture preview closes on rotation, as documented in OcrScreen (preview held in memory only) |
Settings restored (font 1.0, auto-rotate on); test notifications cancelled; exports deleted.
Scripted-pass notes: Gboard opened a "Using Google Translate" consent dialog once while typing the manual record; I
pressed Cancel (nothing was sent). Gboard gesture input appended " to" to that synthetic record.

## Release record
- **APK** `builds/LoanGuard-day10-stabilize-release.apk`, 30,133,011 bytes, SHA-256
  `8bcf3c0601688159e80c6816fd85c0d98531ff1dcae862a0649807fba7d9a290` (a checksum of the file, not a commit; appended
  to `builds/SHA256SUMS.txt`). Built with `./gradlew clean :app:assembleRelease` from a clean tree.
- **APK source commit = 8877d29** (tags `stable-d10-final`, `detection-frozen-v6`, both local). The docs commit that
  adds this record is documentation only and is not in the APK.
- ABIs arm64-v8a, armeabi-v7a; minSdk 26, targetSdk 37, versionCode 1. Signed with the Android debug keystore, v2 only,
  one signer "C=US, O=Android, CN=Android Debug", certificate SHA-256 720340a7...cc4c (same as Day 8/9).
  **Production signing NOT CONFIRMED.**
- Day 8 and Day 9 APKs, their checksums, `detection-frozen`...`-v5`, `stable-d8-*`, `stable-d9-onboarding`, `day8`
  and `day9-onboarding` are unchanged. Nothing pushed, merged, released or tagged as a submission candidate.
  **The Day 9 APK remains the submission candidate until the team lead approves Day 10.**

## Day 10 limitations
- All Day 10 cases are team-written after seeing the failures; tuned, not independent. Holdout_40 still unscored.
- The Threat Shield set is an equivalent, not an exact replay of the vivo messages.
- ₹ in pictures: the emulator's ML Kit drops it; real vivo screenshots and fonts may differ (not checked). The bare-
  amount rule covers "pay 800 ..." only right after a pay verb; "a 800 fee" without ₹ is still not a fee noun.
- ML Kit can drop letters in a link ("htps://"); that is not repaired or suggested, only hand correction works.
- Split-link suggestion: only for the endings LoanGuard already lists (com, in, net, org, co, ..., plus ly, gy, gd,
  at from the shorteners). ".gov", ".edu" and other endings outside the list
  are not suggested; the user can still correct the text by hand.
- A plural-only fee demand ("Loans approved. Pay 500 fee first.") gets no ADVANCE_FEE: `namesLoan` still matches
  "loan" as a whole word. Found while fixing E; not fixed (no reported finding).
- Hindi and Telugu Day 10 strings are machine-drafted. Telugu OCR unsupported. Nothing run on the vivo.

# Day 11: final polish and Evidence Vault documentation (20 Dec 2026, branch `day11-final-polish`)

## Phase 0: baseline (no changes)
Tree clean; `day10-stabilization` tip `99e861c` (docs only over APK source `8877d29`); `stable-d10-final` and
`detection-frozen-v6` on `8877d29`. Branch `day11-final-polish` and tag `d11-cp0` on `99e861c`. APK SHA-256 match
`builds/SHA256SUMS.txt` (Day 10 `8bcf3c06…a290`). v6 hash `3ec51ec2…52cc`, 10 detection files unchanged, dump
1,004 lines byte-identical (copied to `builds/detection-outputs-d11-base.txt`). Baseline 267 tests, 0 failed,
2 skipped; EvalTest excluded, so the suite is partial.

## Phase 1: Evidence Vault security explanation (`docs/EVIDENCE_SECURITY.md`)
Written from the source only, with file and function references; examples from synthetic records made by the real
`EvidenceChain`/`EvidenceJson` (`Day11EvidenceExamplesTest`, which asserts the documented hashes) and checked with
`tools/verify_evidence.py` and a separate plain-hashlib recomputation. Main findings:
- **The Keystore key is not authentication-bound.** No `setUserAuthenticationRequired` or related setting exists
  anywhere in the source; `SecureStorage.createKey` sets only purposes, GCM, no padding and 256 bits. The unlock is
  an app-level gate (`LockState`, `EvidenceLock`, `LockCard`), relocked on stop and tab change; `FLAG_SECURE` on.
- Vault hash = `last.hash` of the live vault; export hash = `ExportFacts.headHash` = head hash of the exported
  snapshot. Neither is a file checksum (the Day 8 reading was correct).
- Delete All does not remove exports in Downloads or shared files (confirmed in `EvidenceExports.deleteAll`).
- The `EvidenceChain` KDoc mentions a "planned: Keystore-signed head"; it is not implemented (code comment left
  unchanged, since `EvidenceChain.kt` may not be edited).
- `--head` compares with the last record only; checking a later export against an older noted hash needs record
  N-1 (documented with a one-line command).
- No `dataExtractionRules`: on Android 12+ a device-to-device transfer may copy app files; the key does not move, so a
  copied vault reads as `KeyLost`.

Corrections to existing docs (documentation only, no code change):
- README "Stored data is protected by the Keystore key" overstated it (and used a banned word about evidence). Now:
  "The unlock gates the screen only. Stored data is encrypted with a Keystore key that is not bound to the unlock",
  with a link to the new document.
- README limitation "The hash chain does not detect removal of the newest records" was incomplete: with a head hash
  noted elsewhere and `--head`, it does. Now says so.

## Phase 2 (A): secondary button visibility
Cause: in this Material 3 version a default `OutlinedButton` draws its text in `onSurfaceVariant` (grey) with an
`outlineVariant` border (1.17:1 on the light background), so enabled buttons looked disabled. Fix: one shared
`ui/theme/SecondaryButton.kt` (`SecondaryButton`, `secondaryButtonColorsFor`) from existing theme tokens only:
enabled = `primaryContainer` fill, `onPrimaryContainer` text, 1dp `primary` border; disabled = no fill, `onSurface`
at 38% text, `onSurface` at 12% border; at least 48dp tall; text wraps (no maxLines). Theme tokens, primary buttons
and the dark scheme unchanged. Measured (`Day11ButtonContrastTest`, WCAG 2, `build/d11-button-contrast.txt`):

| | light | dark |
|---|---|---|
| enabled text on fill (min 4.5) | 8.02 | 10.65 |
| enabled border on background / surface / surfaceVariant (min 3.0) | 5.15 / 5.47 / 4.83 | 10.16 / 9.29 / 8.19 |
| enabled border on risk LOW / MEDIUM / HIGH card | 5.19 / 5.25 / 5.03 | 7.68 / 7.28 / 8.34 |
| disabled text on background (no fill) | 2.38 | 3.21 |
| disabled border on background | 1.28 | 1.35 |
| old default border (`outlineVariant`) on background, for comparison | 1.17 | 1.46 |

Changed (23 call sites, `OutlinedButton` → `SecondaryButton`): Link Guard Save as evidence; Device Scan Review app;
OCR Pick screenshot, Take photo, Cancel while reading, Use this link, Analyse anyway, Yes analyse, Re-scan/Retake;
Protection Mode open button and its actions; What to do now (secondary); Listen (loading and ready); Evidence
Open notification access, Battery settings, Export for checking (JSON), Copy this export's hash, Copy current vault
hash. Left on purpose: primary `Button`s (filled teal); `TextButton`s (teal text, 4.5:1+ in `Day8ContrastTest`);
chips; and the outlined buttons in `LockGate.kt` (1, "Open security settings") and `Onboarding.kt` (3: unselected
language, Open app info, Open Evidence), because Section 0 freezes authentication and onboarding files: they keep
the old style (limitation). Icons: not added (optional; dropped to avoid layout risk). The default shape of buttons
that had none (pill) is now the 14dp rounded shape the other buttons already use.

## Phase 3 (B): Evidence export section
`EvidenceScreen.kt` only (plus `core/ChainCheck.kt`). New "Export and check" section: chain-check status; Export PDF
with a one-line description; Export for checking (JSON) with a one-line description (confirm dialog unchanged); an
always-visible privacy line (not encrypted, contains message text, outside the vault, not removed by Delete all);
"Technical integrity details" collapsed by default (`rememberSaveable`, survives rotation) holding the hash
explanation, the vault hash and its copy button, and the export facts and their copy button; Delete all. Status:
`ChainCheck.of(records, readable)` runs `EvidenceChain.verify` (read-only) on exactly the shown records, recomputed
for every new record list (load, save, Delete all, reload) and on every composition after a lock (the content leaves
composition when locked), so a pass is never carried to other records. Passed / failed / no records / file not read;
never a default pass. The top badge now says "Chain intact" only after a passing check; an empty vault shows a
neutral "No records yet" (before Day 11 an empty vault showed "Chain intact" in green). Export, confirm, copy, busy
state, stop messages, Delete all, damaged-file handling, relock and `FLAG_SECURE` unchanged; PDF/JSON bytes
unchanged (exporters untouched). Tests: `Day11ChainCheckTest` (3), `Day11StringsTest`.

## Phase 4 (E): neutral lender wording
Presentation only: `ResultSummary.neutralFindingWording` and `Localized.findingRes(f, verdict)`; the result card
passes its verdict. For NO_LENDER_NAMED and LENDER_UNVERIFIABLE under "No obvious warning signs" and "Some minor
warning signs" the card shows "This message mentions a loan but names no bank, NBFC or app, so it cannot be checked
against RBI's directory. If you did not expect it, check with the lender directly." (and the matching
LENDER_UNVERIFIABLE text). Be careful and High risk keep the original. NAMED_APP_NOT_IN_DIRECTORY already says "a
signal, not proof" and is unchanged. The Evidence record chips and Device Scan keep the original wording (not result
headings). `LinkAnalyzer.kt` untouched. `Day11FindingWordingTest`: 428 development messages (no holdout): findings,
points, explanations, levels and scores identical before and after; only the shown resource differs, for 97 of them.
Note: the Day 10 repayment equivalent "Your pending repayment of ₹3,000 is due by tomorrow." has no lender finding at
all (it is not loan-related); the test uses "Your loan repayment of Rs 3,000 is due tomorrow. ..." instead.

## Phase 5 (C): split link with several spaces
Reproduced first (`Day11OcrUrlTest`): "https://bit . ly/ demo1 23" → gate UNREADABLE (GIBBERISH_LATIN,
NO_SENTENCES), Analyse disabled, Day 10 `suggest` null. The Day 10 mechanism is `core/OcrUrlRepair.kt` (not a
detection file; it reads `LinkAnalyzer.siteEndings`, `shorteners`, `isWellFormedUrl`, `UrlParts`, none edited).
Added `OcrUrlRepair.suggestJoined`: only when the whole read is one link candidate (exactly one http(s):// or www.,
at the start; 2-8 fragments; at most 200 characters; URL-safe characters only; no letters-only fragment that is not
right after ".", "/" or a similar connector, and no capitalised word), all whitespace removed, `isWellFormedUrl`,
host ending in LoanGuard's known endings. The preview shows "Possible correction. Check it matches the link on the
screenshot. / Spaces removed: <link> / Removing a space inside a link can change where it goes." and a "Use this in
the text box" button; the text changes only on the tap and stays editable; then the unchanged gate decides
(`https://bit.ly/demo123` → GOOD, Analyse enabled, SHORT_LINK). Day 10 `suggest` and its tests unchanged; it is tried
first. Not offered for prose around a link, two links, no scheme/www, unknown endings, non-link characters, >8
fragments, >200 characters. Upper-case links are offered as read (case kept). Fixture gate table
(`build/d11-ocr-gate.txt`, 269 rows) is identical to the Day 10 baseline; no fixture gets a suggestion. The prompt
names `OcrSamplesTest`; no such class exists; `OcrQualityTest`, `OcrPreviewTest`, `Day8OcrPreviewTest`, `OcrTest` and
`Day10OcrUrlTest` pass unchanged. Case table: `build/d11-url-cases.txt` (12 offered, 14 not).

## Phase 6 (D): rupee OCR limitation (documentation only)
ML Kit sometimes omits ₹; on the vivo it once read ₹800 as 7800. Exact amounts from screenshots are an OCR limitation.
No conversion of 7 to ₹, no inserted symbol, no amount guessing. The review step exists and is unchanged: the preview
says "Check the text. Fix any mistakes before you analyse it." (`ocr_edit_hint`) and the box is editable before
Analyse. Detection copes with a missing ₹ only in the tested lending-and-payment contexts. `Day11RupeeOcrTest` pins
(no new rule): "Pay 7800 / 800 / ₹800 before receiving the loan" and "Loan approved. Pay 7800 processing fee before
disbursal." → Be careful (MEDIUM 35, ADVANCE_FEE + NO_LENDER_NAMED), typed and after `OcrText.forAnalysis`; "Your
EMI of 7800 is due on 5 January." stays LOW 10. README limitation and DEVICE_CHECKLIST updated.

## Phases 7-9: gate, release build, emulator, release record (20 Dec 2026)
An earlier session stopped during emulator checks (API error 402). The gate was re-run from a clean tree at
`6dc3b2d` because no gate record had been written.

**Gate:** 284 JVM tests, 0 failed, 2 skipped (`ScalabilityBenchmark`); `EvalTest` excluded, so the suite is
**partial**. Lint 0 errors, 25 warnings, 1 hint. `check_strings` OK. Merged manifests (app and DemoLoan, debug and
release): no INTERNET or ACCESS_NETWORK_STATE, `allowBackup="false"`. v6 detection hash `3ec51ec2...52cc`, no diff
from `detection-frozen-v6` on the 10 files, dump 1,004 lines byte-identical to the base and v6 dumps. No change since
`day10-stabilization` to storage, chain, codec, exporters, auth, Threat Shield, scoring, onboarding, OCR quality,
manifest or Gradle files.

**Release APK:** `builds/LoanGuard-day11-polish-release.apk`, 30,165,223 bytes, SHA-256
`f070af95de6cdd37a00362a634882b4f06bd8dfb41493deabc9598e6ad3b1d0e`. APK source commit `6dc3b2d` (tag
`stable-d11-final`); a clean rebuild of it gave the same 564 entries (CRC and size), with a different file hash.
ABIs arm64-v8a and armeabi-v7a. Android debug keystore, v2, certificate SHA-256 720340a7...cc4c. Production signing
NOT CONFIRMED. `aapt dump permissions` identical to Day 10. The commit that adds this record is documentation only.

**Emulator** (API 37, synthetic data; images in `builds/d11-shots/`; a throwaway AVD was used for the later checks
because the existing one had a screen lock whose PIN was not available):
- In-place upgrade from Day 10 (Hindi, 2 records, DemoLoan watched): no setup guide, all kept, chain check passed.
- Evidence (checked through the UI text tree; `FLAG_SECURE` makes its screenshots black, so its **layout was not
  visually checked**): details closed by default and open after rotation; both hash copies; PDF and JSON export;
  `verify_evidence.py` OK with and without `--head`, fails with a wrong head; Delete all keeps the Downloads files;
  export disabled with no records; relocks on tab change and background. The failed-chain state was not produced on
  the emulator (unit test `Day11ChainCheckTest` only).
- Buttons: en, hi, te at font scale 1.0 and 2.0 (Link Guard, result, Device Scan, Protection Mode; OCR preview in
  hi 2.0, te 2.0, en 1.0). Landscape only at 2.0. The first set of button screenshots was all English 1.0
  despite its file names and was replaced (`m_*` files).
- Six Day 10 inputs and five benign inputs: expected verdicts. Lender wording shown on the benign ones.
- OCR: the suggestion and tap path worked for a picture read as `https://bit.ly/ demo123`. Pictures meant to mimic
  the vivo read came out as `https:/bit. ...` (one slash), so no suggestion; the vivo's multi-space string is covered
  by the unit test only. Blank, gibberish and Telugu pictures stayed blocked.
- Threat Shield (equivalents, Shell watched): 4 of 4 saved, 5 of 5 ignored. Device Scan DemoLoan Be careful.
- Setup guide on a fresh install, Skip, status chip "off", no guide after relaunch once finished.

**Seen, not fixed** (layout code not changed by Day 11, judged from the diff):
- Font 2.0, English: "Pick screenshot" breaks inside the word (same on the Day 10 APK).
- Font 2.0, landscape: the fixed header and tabs leave very little room for content.
- Font 2.0: the Device Scan reason line is cut with "..." (English, Telugu).
- Rotation closes the Protection Mode screen and the picture preview.
