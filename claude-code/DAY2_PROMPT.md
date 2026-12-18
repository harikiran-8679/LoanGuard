# Task: LoanGuard Day 2 - Evidence layer

Read `CLAUDE.md` first and follow it strictly. Then read `core/EvidenceChain.kt`, `core/EvidenceCodec.kt`, `core/ThreatClassifier.kt`,
`MainActivity.kt`, `AndroidManifest.xml` and `ui/theme/Theme.kt` before writing code.

## Goal
Let a borrower being harassed by a loan-recovery agent collect evidence safely, with no internet and no cloud:
1. Threatening notifications (WhatsApp/SMS/etc.) are detected on-device and saved, encrypted, as a tamper-evident hash chain.
2. The user can also paste a message manually.
3. The user can export the evidence as a clean PDF and see exactly what to do next (official Indian helplines).
Only messages classified as threats are stored. Normal notifications are dropped immediately and never saved or logged.

## Existing APIs you must reuse (do not rewrite them)
- `EvidenceChain.append(chain, timestampMillis, source, text): List<EvidenceRecord>`, `EvidenceChain.verify(chain): Boolean`,
  `EvidenceChain.isDuplicateOfLast(chain, source, text)`, `EvidenceChain.GENESIS`.
- `EvidenceCodec.encode(chain): String` and `EvidenceCodec.decode(data): List<EvidenceRecord>?` (null = invalid data).
- `ThreatClassifier.classify(text, timestampMillis): ThreatResult(score, hits, isThreat, outsideRecoveryHours)`;
  `ThreatCategory` = CONTACT_THREAT, SHAMING_OR_IMAGES, LEGAL_INTIMIDATION, PAYMENT_PRESSURE. `outsideRecoveryHours` is true when the message
  arrived before 08:00 or from 19:00 IST (RBI's recovery-hours expectation).

## Tasks (do them in order; build and commit after each)

### 1. `Config.kt`
`object Config { const val SECURE_SCREENS = true }`. When true, the Evidence screen window sets `FLAG_SECURE` (blocks screenshots and recents thumbnails).
Put a comment: set to false only while recording the demo video.

### 2. `SecureStorage.kt` (Android Keystore AES-GCM)
- Key alias `loanguard_evidence_key`, AES-256-GCM, generated in AndroidKeyStore, non-exportable. Do not require user authentication yet (biometric lock is Day 3).
- `fun write(context, plaintext: String)` and `fun read(context): ReadResult` where `ReadResult` is Empty / Ok(text) / Corrupted.
- Random 12-byte IV per write, stored with the ciphertext. Write atomically (temp file then rename) inside `context.filesDir`.
- Decryption failure (tampered file, lost key) must return `Corrupted`. Never crash and never silently wipe data.

### 3. `EvidenceRepository.kt`
- Singleton, thread-safe (`synchronized`), exposes `StateFlow<RepoState>` with: records, `chainIntact: Boolean`, `status` (Ok, Empty, Corrupted).
- `load(context)`: read -> `EvidenceCodec.decode` -> `EvidenceChain.verify`. Invalid data -> Corrupted, keep the raw file untouched.
- `addThreat(context, source: String, text: String, timestampMillis: Long): Boolean`: returns false if it is a duplicate of the last record
  (`isDuplicateOfLast`), otherwise appends, encodes, encrypts, saves.
- If the chain is Corrupted, do NOT append on top of it; surface the state to the UI.
- `clearAll(context)`: deletes the encrypted file and resets state.
- Each stored text is limited to 2,000 characters.

### 4. `ThreatNotificationService.kt` (`NotificationListenerService`)
- In `onNotificationPosted`: ignore our own package, ongoing notifications and group summaries. Read `EXTRA_TITLE` and `EXTRA_BIG_TEXT` / `EXTRA_TEXT`.
- Run `ThreatClassifier.classify(text, sbn.postTime)`. If `!isThreat`, return immediately. Do not store, log or keep any reference.
- If it is a threat: `EvidenceRepository.addThreat(source = "<app label> (notification)", text = title + ": " + body, ts = sbn.postTime)`.
  Do the work off the main thread.
- Manifest entry: `<service android:name=".ThreatNotificationService" android:exported="true" android:label="LoanGuard" android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">`
  with an intent-filter for `android.service.notification.NotificationListenerService`.
- Do not use any other permission.

### 5. `PdfExporter.kt`
- Use `android.graphics.pdf.PdfDocument`, A4, readable font size, automatic page breaks and word wrapping (Telugu/Hindi text must render; use the default
  typeface and check it on the device).
- Page 1 header: "LoanGuard evidence report", generated date and time, number of records, the chain head hash (last record hash) and whether the chain verified.
- Then each record: number, date-time (IST), source, detected categories (from the classifier), a note when it arrived outside 08:00-19:00, and the full text.
- Closing section "What to do next" using ONLY these verified facts:
  - National Cyber Crime Helpline: **1930** (24 hours), and the official portal **cybercrime.gov.in**.
  - Report the app to the lender's Grievance Redressal Officer, and note that RBI's Digital Lending Apps directory lists the lender's officer.
  - If you feel overwhelmed: Tele-MANAS **14416** (free, 24x7 mental-health helpline).
- Footer on every page: "Created on this device. Tamper-evident (hash chain), not tamper-proof. Not legal advice."
- Save to Downloads with `MediaStore.Downloads` on API 29+. On API 26-28 write to the app cache and share it with a `FileProvider` + `ACTION_SEND`.
  Return a result the UI can show ("Saved to Downloads/LoanGuard-evidence-<date>.pdf").

### 6. Evidence screen (third bottom tab "Evidence")
Add to the existing tab bar in `MainActivity` (tabs: Link Guard, Device Scan, Evidence). Match the existing minimal style.
- Top card: integrity badge ("Chain intact" / "Chain broken: records were changed" / "File unreadable"), number of records. Wording must say tamper-evident.
- Section "Automatic capture": explains in one sentence what notification access does ("Reads notifications on this phone only. Only threatening messages are saved. Nothing leaves the phone.").
  Shows whether access is on (`NotificationManagerCompat.getEnabledListenerPackages`) and a button opening `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`.
  Add a short hint: "On Android 13+, a sideloaded app needs: Settings > Apps > LoanGuard > top-right menu > Allow restricted settings."
- Section "Add manually": a text field + "Save as evidence" button. Classify first; if it is not a threat, ask "This does not look like a threat. Save anyway?"
  (a manual save of a non-threat is allowed, source "manual").
- Record list: newest first, each card shows time, source, category chips, 3 lines of text with "Show more", and an "outside 8am-7pm" tag when true.
- Buttons: "Export PDF" and "Delete all" (confirm dialog with clear wording; this cannot be undone).
- Empty state with one calm sentence.
- Apply `FLAG_SECURE` for this screen when `Config.SECURE_SCREENS` is true (clear it when leaving the screen).

### 7. Housekeeping
- Update the manifest (service, FileProvider if used). Keep `QUERY_ALL_PACKAGES`, `allowBackup="false"`, and NO INTERNET.
- Footer text in Link Guard stays as is.
- Add `NOTES.md` listing every decision you made where the prompt was ambiguous.

## Acceptance checks (run them and report the results)
1. `./gradlew assembleDebug` succeeds with no new warnings about our code.
2. Merged manifest contains no `android.permission.INTERNET`. Print the check command and its output.
3. On the phone/emulator, after enabling notification access, run:
   `adb shell cmd notification post -S bigtext -t "Recovery" t1 "Pay now or we will send your photos to all your contacts and file a police case"`
   The Evidence tab must show one new record with categories CONTACT_THREAT and/or SHAMING_OR_IMAGES / LEGAL_INTIMIDATION.
   Then run `adb shell cmd notification post -S bigtext -t "Mom" t2 "Dinner at 8?"` : nothing may be added.
4. Posting the same threat twice in a row adds only one record.
5. Close and reopen the app: records are still there and the chain shows intact. The stored file in the app's private directory is not readable as text.
6. Delete all removes everything after confirmation.
7. Export PDF produces a readable multi-page PDF containing the records, the head hash, and the helplines.
8. The Evidence screen cannot be screenshotted when `SECURE_SCREENS = true`.
9. Unit tests: add tests for the repository logic that can run without Android (dedupe, corrupted-data handling via an injectable storage interface), and run them.

## Deliver
Commit history with one commit per task, a short summary of what works, anything not verified (e.g. things you could not test without a device),
and the exact commands you ran. Do not claim a check passed unless you ran it.
