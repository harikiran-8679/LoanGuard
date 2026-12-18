# LoanGuard (Team Yukthi, iQOO Builders Cup Round 2)

Offline Android shield against predatory loan apps. Kotlin + Jetpack Compose (Material3), package `com.yukthi.loanguard`,
minSdk 26. Test phone: vivo I2304. Submission deadline: 20 Dec 23:59 IST. Prototype must be feature-complete on 19 Dec.

## Non-negotiable rules
1. **The app must NEVER request the INTERNET permission** (or ACCESS_NETWORK_STATE-based networking, any HTTP/analytics/crash SDK,
   Firebase, ads, or a network library). The "works offline, nothing leaves this phone" claim depends on it.
   After any manifest or dependency change, check the MERGED manifest has no `android.permission.INTERNET`
   (`./gradlew :app:processDebugMainManifest` then grep the merged manifest under `app/build/intermediates/`, or use Android Studio's Merged Manifest tab).
2. Never write or display the phrase "RBI approved" as a claim. RBI does not approve apps. The directory is RBI's public list, reported
   by lenders and not validated by RBI. A missing name is a signal, not proof.
3. Evidence is **tamper-evident, not tamper-proof**. Never say "tamper-proof" or "court-admissible" anywhere.
4. Never log message text, notification text or evidence content (no Log.d of user data). No analytics.
5. No unmeasured claims in UI or docs (no accuracy percentages, "99%", "AI-powered" unless it is true on-device AI that exists in the code).
6. Do not add dependencies without a reason. Prefer the Android SDK and what is already in the project. No Room, Hilt, or network libraries.
7. Keep `QUERY_ALL_PACKAGES` (sideloaded APK use) and `android:allowBackup="false"`.

## Architecture
- `core/` is **pure Kotlin/JVM, no Android imports**: `LinkAnalyzer`, `IndicSignals`, `RbiDirectory`, `AppRiskScorer`, `ThreatClassifier`,
  `EvidenceChain`, `EvidenceCodec`, `Models`. Keep it Android-free so it stays unit-testable.
- Android layer: `MainActivity` (Compose UI, tabs), `InstalledAppsReader`, `ui/theme/Theme.kt`, plus new files described in the task prompt.
- Data: `assets/rbi_dla.csv` (columns: lender, app, package; 1,285 apps, a snapshot of RBI's public directory).
- Evidence storage format: `EvidenceCodec.encode(chain)` string, encrypted with Android Keystore AES-GCM before touching disk.

## UI style
Clean, minimal, calm. Teal accent, dark and light themes already defined in `Theme.kt` (use `riskFg` / `riskBg` for risk colours).
Plain language a worried borrower understands. No emojis, no clutter, no new colour palette. Short sentences.

## Working method
- Read the files you will touch before editing. Make small, reviewable changes. Commit after each finished task with a clear message.
- Build (`./gradlew assembleDebug`) after each task. Fix every compile error and new lint error before moving on.
- Core logic changes need a test. `test/CoreSelfTest.kt` is a plain `main` harness; if the project has no place for it, port the checks to JUnit under `app/src/test`.
- If something is ambiguous, pick the safest reasonable option, write it down in `NOTES.md`, and continue. Do not stop to ask unless it blocks the build.

## What already exists (done, tested, do not rewrite without a test)
- **Link Guard**: explainable text analysis of pasted/shared messages. Never opens links. Score: LOW <20, MEDIUM 20-59, HIGH 60+.
  English, Romanised, Hindi and Telugu rules (`IndicSignals` checks word groups inside one sentence). Informational findings have 0 points.
- **Device Scan**: installed apps with install source and permissions; matches the RBI directory by package ID first, then by name.
  Generic directory names such as "Personal Loan" are ignored on purpose.
- **Evidence**: Keystore AES-GCM file, hash chain (`EvidenceChain`, `EvidenceCodec`), notification listener that saves only threats, manual add, PDF export.
- **RBI directory**: `assets/rbi_dla.csv` (lender, app, package), snapshot of RBI's public list. RBI does not validate it. A missing name is a signal, not proof.
- Honest limits that must stay stated: keyword-based detection (not AI/ML); chat apps only through notifications; the hash chain does not detect removal of the newest records;
  times come from the phone's clock.

## Evaluation rules (Day 3 onward)
- Test data is synthetic. Accuracy numbers live only in NOTES.md and README, always with: "Measured on a synthetic test set written by the team, not on real messages."
- Tune rules on the dev set only. Never edit or tune on the holdout set.
- Never show an accuracy number in the app UI.
