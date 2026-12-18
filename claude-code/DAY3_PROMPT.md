# Task: LoanGuard Day 3 - Harden, protect, prove (feature-complete day)

Read `CLAUDE.md` (project root), `NOTES.md` and `README.md` first and follow `CLAUDE.md` strictly (especially: NO INTERNET permission,
never "RBI approved", never "tamper-proof", never log message content, no unmeasured claims).
Then read every file you will touch before editing: `ThreatNotificationService.kt`, `EvidenceRepository.kt`, `EvidenceScreen.kt`, `MainActivity.kt`,
`InstalledAppsReader.kt`, `PdfExporter.kt`, `core/*.kt`, the existing tests and `AndroidManifest.xml`.

Day 2 (done and reviewed): encrypted evidence store (Keystore AES-GCM), hash chain, notification listener that saves only threats, manual add,
PDF export, Evidence tab. Today closes the gaps that would embarrass us in a demo, and adds measured proof for the pitch.

## Rules for today
- Priorities: P0 = A, B, C, D, E (must finish). P1 = F, G, H. P2 = I. Do them in order. Build + run unit tests + commit after each task.
- If time runs short, stop cleanly and report exactly which tasks are unfinished. Never leave the build broken.
- Every behaviour listed below as "edge case" needs a test (unit test where the logic is pure; otherwise a short manual test step you document in `NOTES.md`).
- Do not claim a check passed unless you ran it. In your final report, separate "verified by running" from "not verified".
- Any new dependency must be justified in `NOTES.md`. Allowed today: `androidx.biometric` (and what it needs). Nothing that needs INTERNET.
- All test data must be synthetic: no real phone numbers, no real people, no real message copied from anywhere.

---------------------------------------------------------------------------------------------------

## A. Capture every threat in a chat notification (P0)
Problem: the service reads only title + one text field. Chat apps (WhatsApp, Messages) bundle many messages into one notification
whose text says "3 new messages", so a threat inside the bundle is missed.

Do:
1. Read messages with `NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)`. For each message use its own text,
   sender name (`message.person?.name`) and timestamp. Skip messages written by the phone's user (compare with the style's user). If there is no
   MessagingStyle, fall back to `EXTRA_TEXT_LINES` (inbox style), then `EXTRA_BIG_TEXT`, then `EXTRA_TEXT`, with `EXTRA_TITLE` as sender.
2. Classify each message separately. Save only the messages that are threats (never the whole bundle, never a non-threat).
   Stored text: `"<sender>: <message>"`. Stored timestamp: the message timestamp if it is > 0, otherwise `sbn.postTime`.
   Source stays `"<app label> (notification)"`. If the conversation has a title (group chat) append it to the source: `"WhatsApp (notification) - <title>"`.
3. Chat apps re-post the whole history on every new message, so old threats would be saved again. Add to `core/EvidenceChain.kt`:
   `containsMessage(chain, source, text, timestampMillis): Boolean` (same source + text + timestamp anywhere in the chain) and use it in `EvidenceLog.add`
   together with the existing `isDuplicateOfLast`. Do not change `append`/`verify` or the hash format.
4. A genuinely repeated threat later (same text, different timestamp) must still be saved.
5. Dropped captures: if a threat is detected but cannot be stored (file unreadable, chain broken, disk full), count it. Keep a plain integer counter in
   SharedPreferences (no message content, no sender). Show on the Evidence screen: "N threatening messages arrived while saving was not possible."
   with a button to clear the counter. Reset the counter on "Delete all".

Edge cases to test (pure-logic parts in unit tests): bundle of 5 messages with 1 threat -> 1 record; same bundle re-posted with a 6th message -> still 1 record;
the user's own reply containing threat words -> not saved; empty text / null extras / null person -> no crash; 2,000+ character message -> truncated, no split emoji;
a Telugu/Hindi threat inside a bundle -> saved; very large bundle (50 messages) -> fast, no crash.

## B. Capture health and background survival (P0)
Problem: phones like vivo/iQOO can stop background services. The user must know whether capture is really running.

Do:
1. In `ThreatNotificationService`, keep an app-wide `CaptureStatus` (a `StateFlow<Boolean>` in a small object) set true in `onListenerConnected`
   and false in `onListenerDisconnected`/`onDestroy`.
2. Evidence screen shows one of three states: "Notification access is off" / "Capture is running" / "Access is on but capture is not running".
   In the third state show a "Restart capture" button that calls `NotificationListenerService.requestRebind(ComponentName(context, ThreatNotificationService::class.java))`.
   Also call `requestRebind` once from `MainActivity.onResume` when access is on but the service is not connected.
3. Add a "Keep capture alive" card with: a button to `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` (needs no permission; fall back to
   `ACTION_APPLICATION_DETAILS_SETTINGS`, then to a plain message if neither opens), and one short hint for vivo/iQOO phones (battery: allow
   background activity / high background power use, and allow autostart). Menu names differ between Funtouch OS and OriginOS versions, so write the
   hint generically ("In the phone's battery settings, allow LoanGuard to run in the background and to start automatically").
   Do NOT add `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
4. Wrap every `startActivity` to a settings screen in try/catch (some phones do not have every screen).

Edge cases: access revoked while the app is open (status updates on resume); service killed and restarted; settings screen missing; the status object is read
from the UI before the service has ever started (shows not running, no crash).

## C. Biometric / screen-lock gate for the Evidence tab (P0)
Evidence is sensitive; anyone holding the unlocked phone could read it.

Do:
1. Add `androidx.biometric`. `BiometricPrompt` needs a `FragmentActivity`, so change `MainActivity` to extend `FragmentActivity` and verify Compose and
   the share-sheet intent still work.
2. The whole Evidence tab (records, export, delete, manual add) is hidden until the user authenticates. Capture in the background is NOT affected.
   Authenticators: biometric or device PIN/pattern/password. Check the `androidx.biometric` documentation for which combinations are allowed on API 26-29
   versus 30+ and use `BiometricManager.canAuthenticate` to pick a valid combination. Do not use a negative button when device credential is allowed.
3. Re-lock when the app goes to the background (ON_STOP) and when the user leaves the Evidence tab. While locked, no record text may be composed
   or held in the UI tree (show only a lock card with an "Unlock" button).
4. If the phone has no screen lock or no usable authenticator: show a card "This phone has no screen lock, so evidence is not protected from someone who
   picks it up" with a button to `Settings.ACTION_SECURITY_SETTINGS`, and allow access (do not lock the user out of their own evidence).
5. A toggle "Require unlock" (default ON when an authenticator exists). Turning it OFF requires the user to be unlocked first.
6. Failure paths: user cancels -> stays locked, no error spam; too many attempts / lockout -> show the system message and stay locked;
   biometric hardware unavailable -> fall back to device credential; prompt shown while the app is in the background -> no crash.
7. Do NOT bind the Keystore key to user authentication (the background service must be able to write). State this honestly in README:
   "The unlock protects the screen. Stored data is protected by the Keystore key."
8. `FLAG_SECURE` behaviour stays: also active while the lock card is shown.

Tests: the lock state machine as pure Kotlin (locked/unlocked/unavailable, transitions on stop, tab change, toggle). Manual steps for the prompt itself go in `NOTES.md`.

## D. Detection accuracy: an honest evaluation, then targeted fixes (P0)
We found real false alarms with a quick probe (all confirmed on the current code):
- `"123456 is your OTP. Do not share OTP with anyone. - HDFC Bank"` -> MEDIUM (`OTP_REQUEST`). Genuine bank warning wrongly flagged. Same for
  `"Never share your OTP, PIN or CVV. Bank will never ask for it."`
- `"Hi, can you pay me Rs 500 first for the tickets, I will pay you back? Loan me some cash"` -> MEDIUM (personal chat treated as a loan scam).
- `"Your SBI personal loan application is approved. Visit your nearest branch with documents."` -> `NO_LENDER_NAMED`: a named bank is not recognised.
- `"Get instant loan on Navi app from Play Store"` -> `NO_LENDER_NAMED` although an app name is given. Check `assets/rbi_dla.csv` and explain why it is not matched
  (maybe the directory lists a different exact name) before changing anything.
- `"Pay Rs 99 processing fee to get your loan today, download app from bit.ly/x1"` -> only MEDIUM (50). A fee demand plus a shortened link should be HIGH.
And the Day-1 weakness: Telugu/Hindi wording lists are thin.

Do it in this order, strictly:
1. **Write the evaluation data first.** Create `app/src/test/resources/eval/dev.tsv` and `holdout.tsv`
   (columns: `expected<TAB>language<TAB>kind<TAB>text`; expected = SCAM / BENIGN for Link Guard, THREAT / OK for the threat classifier).
   - Link Guard set: at least 120 messages in dev and 80 in holdout, balanced, covering English, Hindi script, Telugu script, romanised Hindi/Telugu, and mixed.
     SCAM kinds: advance fee, APK link, APK instruction, OTP request, contacts-access demand, fake "RBI approved", KYC phishing, instant-no-documents, shortened or raw-IP link,
     combinations, subtle ones. BENIGN kinds: genuine bank/NBFC offers, EMI reminders, loan approved at branch, OTP messages with "do not share" warnings, security tips from banks,
     delivery/OTP/promo messages, normal chat, personal-chat uses of the word "loan" or "pay first", and messages that warn people about scams.
   - Threat classifier set: at least 60 in dev and 40 in holdout, THREAT (contacts threats, shaming/photo threats, legal intimidation, abusive pressure, in EN/HI/TE/romanised)
     versus OK (polite EMI reminders, receipts, normal chat, bank notices).
   - Fictional lender names and invented numbers only. No real people or real phone numbers.
   - **Write holdout.tsv now and never tune on it.** Tune only on dev.
2. Write a test (`EvalTest.kt`) that loads both files, runs `LinkAnalyzer` (with the real directory from `assets/rbi_dla.csv`) and `ThreatClassifier`, and prints:
   a confusion matrix and the per-language scam recall and false-alarm rate (SCAM counts as caught at MEDIUM or HIGH; a BENIGN message flagged MEDIUM or HIGH is a false alarm),
   plus the full list of misses and false alarms with their text and findings. Print the baseline numbers BEFORE changing any rule and save them in `NOTES.md`.
3. Fix the failures using the smallest change that explains each one. Examples of what is wanted (adapt, do not hard-code the probe strings):
   - `OTP_REQUEST` must not fire when the OTP phrase is part of a warning ("do not share", "never share", "don't share", "will never ask", and the Hindi/Telugu/romanised equivalents).
   - Recognise well-known bank/NBFC names (a short list of major Indian banks and NBFCs: SBI, HDFC, ICICI, Axis, Kotak, PNB, Bank of Baroda, Canara, Union Bank,
     IDFC First, Bajaj Finance, Tata Capital, and similar) as "a lender is named". It must NOT make the message safe: the finding stays informational (0 points) and the
     wording must say LoanGuard cannot verify who actually sent the message.
   - Personal chat ("pay me Rs 500 first for the tickets") must not be an advance-fee scam. Require loan context that is stronger than the word "loan" appearing once,
     for example loan context = "loan", "credit", "emi" AND some offer-like wording, or a lender/app name, and test the edge.
   - Fee demand + shortened/unknown link -> add a combination finding so it reaches HIGH, in the same style as `COMBO_FEE_APK`.
   - Add the Telugu/Hindi/romanised wording that the misses show you are missing. Keep using sentence-level groups in `IndicSignals.kt`. Every added term needs a test.
4. After tuning on dev, run holdout ONCE and record the numbers in `NOTES.md` exactly as measured, with the sentence:
   "Measured on a synthetic test set written by the team, not on real messages. Real-world accuracy is unknown."
5. All existing tests must stay green. Do not change the risk thresholds (LOW <20, MEDIUM 20-59, HIGH 60+) unless the evaluation clearly shows it is needed; if you do, explain why.
6. Never write an accuracy number anywhere in the UI. Numbers belong in `NOTES.md` and the README "Evaluation" section only, with the sentence above.

Edge cases that must have tests: ReDoS safety (a 100,000-character input finishes in well under one second; also a long string of repeated "pay " / "loan " tokens);
inputs of only digits, only emoji, only whitespace, only a URL; mixed case ("LOAN", "Loan"); full-width/zero-width characters inside Indic words (ZWNJ, ZWSP);
"http://", "HTTP://", `<https://...>`, URLs with ports and credentials; many URLs in one message; the word "apk" inside normal words.

## E. Demo fixtures: a safe fake loan app and a recovery-agent simulator (P0)
For the demo video and for judges testing on a phone, we need something harmless for Device Scan to find and a way to produce threats on demand.

Create a second Gradle module `:demoloan` (settings.gradle include) - a tiny separate app, package `com.yukthi.demoloan`, label **"DemoLoan Instant Cash"**.
- It must be obviously a test fixture: the first screen says "Demo app for LoanGuard. It does nothing harmful, collects nothing and has no internet access."
- Manifest: declare `READ_CONTACTS`, `READ_SMS`, `SYSTEM_ALERT_WINDOW`, `REQUEST_INSTALL_PACKAGES`, `POST_NOTIFICATIONS`. NO INTERNET. Do not use any of these permissions for real:
  it never reads contacts or SMS; permissions exist only so Device Scan has something to flag.
- Buttons: "Grant demo permissions" (runtime request for READ_CONTACTS, READ_SMS, POST_NOTIFICATIONS) and a "Recovery agent simulator" with:
  * "Send threat (English)", "Send threat (Hindi)", "Send threat (Telugu)": each posts a real local notification with a clearly fictional threatening message.
  * "Send chat bundle": posts one `MessagingStyle` notification with 4 messages (1 ordinary, 1 threat, 1 ordinary, the user's own reply) so task A can be demonstrated.
  * "Send harmless notification".
  * A 10-second delay option so the presenter can switch screens.
  All messages are synthetic and say they are demo text.
- Build it so `./gradlew :demoloan:assembleDebug` works and document `adb install -r demoloan/build/outputs/apk/debug/demoloan-debug.apk`.
- Verify, using the debug build installed via adb, that Device Scan flags it HIGH. Record the exact score and reasons in `NOTES.md`.
  If the score is not HIGH, say so and propose the smallest honest explanation. Do not tune the scorer just to make a demo app look bad.
- `tools/demo/DEMO_SCRIPT.md`: a step-by-step 90-second demo flow that uses only things that exist: (1) paste the scam message in Link Guard, (2) Telugu scam,
  (3) Device Scan finds DemoLoan, (4) simulator sends threats, (5) Evidence tab shows records, (6) export PDF, (7) show that no INTERNET permission exists.
  Also list the commands to post notifications from adb in English, and say plainly whether adb handles Telugu/Hindi text correctly on the test phone (test it; if not, say to use the simulator).

Edge cases: the demo app installed from adb has no store installer (`installer == null` or the shell) - confirm `AppRiskScorer` treats that as "outside a trusted store";
uninstalling the demo app removes it from the next scan; running on Android 13+ asks for notification permission once.

---------------------------------------------------------------------------------------------------

## F. Edge-case audit of Link Guard, Device Scan and Evidence (P1)
Review the code and fix defects. For each item below, either prove it already works (test or note) or fix it.

Link Guard:
- Blank/whitespace text: Check does nothing, no crash. Huge text: analyse the first 20,000 characters and tell the user "Only the first 20,000 characters were checked."
- Shared text arrives while the app is already open (`onNewIntent`) and when it is closed. Empty shared text. Shared text from several apps (`EXTRA_TEXT` vs `EXTRA_SUBJECT`).
- Result and input survive rotation and process death (`rememberSaveable`).
- A "Not a loan message" result still shows the neutral card; no error on repeated Check taps.
Device Scan:
- `getInstalledPackages(GET_PERMISSIONS)` can throw `TransactionTooLargeException` on phones with many apps. Make `InstalledAppsReader` robust: on failure fall back to
  listing package names first and reading permissions per package; skip a package that throws `NameNotFoundException`; never crash the scan.
- Scan runs off the main thread with a visible progress state, can be repeated, handles an app with a null label (fall back to package name), excludes LoanGuard itself.
- Empty result shows "No risky loan apps found. This is not a guarantee."
- Add a "Review app" button on each flagged app that opens `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` for that package (do NOT request `REQUEST_DELETE_PACKAGES`;
  the user can uninstall from that screen). Wrap in try/catch.
Evidence / PDF:
- Add to the PDF header: "Times come from this phone's clock." (a changed device clock changes the times; the hash chain cannot prove real time).
- Export with 500 records finishes without out-of-memory and pages correctly (test in a unit/instrumented test if possible, otherwise note it as unverified).
- Leftover `evidence.bin.tmp` after a crash is ignored or cleaned on the next write; storage full -> "Could not save" and the dropped-capture counter (task A) increases.
- Dark and light theme both readable; large font size does not clip the buttons (check with font scale 1.3).
- Check `.gitignore` and remove tracked `.idea/` files from git (`git rm -r --cached .idea`), keeping the shared run configurations out of the repo.

## G. Measurements for the pitch (P1)
We may only claim numbers we measured. Create `tools/measure.sh` (bash, uses adb) and `MEASUREMENTS.md` (a template where every value starts as `NOT MEASURED`).
`measure.sh` should, for a connected device: record model and Android version; install the debug APK; record APK size; measure cold start time
(`adb shell am start -W`); and print the commands for the battery test:
`adb shell dumpsys batterystats --reset`, run the phone normally for N hours with notification access ON and the screen mostly off, then
`adb shell dumpsys batterystats --charged com.yukthi.loanguard` and read "Estimated power use (mAh)" and the battery % drop. Also add an instrumented test (`androidTest`)
that times 1,000 `LinkAnalyzer.analyze` calls, one Device Scan, and one 50-record PDF export on the phone, and writes the timings to logcat in a fixed format
(timings only; never message content). Do not fill in any number yourself. The team runs it on two phones and pastes the results.

## H. Quality-of-life that strengthens the story (P1)
- On a HIGH-risk Link Guard result add a "Save as evidence" button. It stores the message with source `"Link Guard (pasted)"` through the same repository
  (so it appears in the PDF). It must work when the Evidence tab is locked (saving does not reveal anything) and show "Saved." or the reason it could not save.
- In the Evidence PDF "What to do next" keep exactly the verified helplines already used (1930, cybercrime.gov.in, Tele-MANAS 14416). Do not add other numbers.

## I. Docs (P2)
- Update `README.md`: status, the new features, the lock limitation (UI lock, not key-bound), the evaluation section (numbers copied from `NOTES.md`, with the synthetic-data sentence),
  how to install the demo app, known limits (keyword-based detection; chat apps only through notifications; no calls; head-hash truncation not detected).
- Update `NOTES.md` with every decision you made where this prompt was ambiguous.
- Do not describe the app as "AI" or "machine learning". It is on-device rule-based analysis.

---------------------------------------------------------------------------------------------------

## Final acceptance checklist (run these and report the real outputs)
1. `./gradlew assembleDebug testDebugUnitTest` is green, including the new eval and lock tests. Paste the summary line and the evaluation tables.
2. Merged manifests of BOTH modules contain no `android.permission.INTERNET`. Show the command and its output. (`app` must still hold only QUERY_ALL_PACKAGES
   plus the service binding; check what `androidx.biometric` adds and report it.)
3. On a device or emulator: enable notification access, install the demo app, press each simulator button. Evidence shows the English, Hindi and Telugu threats and
   exactly one threat from the chat bundle; the harmless notification adds nothing; pressing "Send chat bundle" twice adds nothing the second time.
4. Lock: Evidence is hidden until unlock; leaving the app and returning locks it; cancelling the prompt keeps it locked; with the toggle OFF it opens directly.
5. Capture status shows running / not running correctly; "Restart capture" works after force-stopping the app.
6. Device Scan finds DemoLoan Instant Cash and explains why. Uninstall it and rescan: it is gone.
7. Link Guard: all 5 probe messages from task D now behave as specified. A 100,000-character paste does not freeze the UI.
8. PDF export: opens, Telugu/Hindi render, header says times come from the phone's clock.
9. List anything you could not verify and why.

## Deliver
One commit per task, a short summary (what works, what is unverified), the evaluation tables, and the exact commands you ran.
