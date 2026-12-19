# Measurements

Only numbers measured on a real phone go here. Run `tools/measure.sh` with one phone connected, then paste its output.
Debug build, so timings are slower than a release build would be.

| Measurement | Phone 1 | Phone 2 |
|---|---|---|
| Model | NOT MEASURED | NOT MEASURED |
| Android version | NOT MEASURED | NOT MEASURED |
| Date measured | NOT MEASURED | NOT MEASURED |
| Debug APK size | NOT MEASURED | NOT MEASURED |
| Cold start, median of 5 (ms) | NOT MEASURED | NOT MEASURED |
| 1,000 LinkAnalyzer calls (ms) | NOT MEASURED | NOT MEASURED |
| One Device Scan (ms) / apps scanned | NOT MEASURED | NOT MEASURED |
| PDF export, 50 records (ms) / pages | NOT MEASURED | NOT MEASURED |
| PDF export, 500 records (ms) / pages | NOT MEASURED | NOT MEASURED |
| Battery test length (hours) | NOT MEASURED | NOT MEASURED |
| Estimated power use (mAh) | NOT MEASURED | NOT MEASURED |
| Battery % drop (whole phone) | NOT MEASURED | NOT MEASURED |

## Build baseline (measured on the build machine, not on a phone)

| Tag | Commit | Debug APK, app (bytes) | Debug APK, demoloan (bytes) | JVM unit tests |
|---|---|---|---|---|
| stable-day5 | 2b48a46 | 13,096,354 | 1,578,896 | 112 passed, 0 failed, 0 skipped |

Everything else above stays NOT MEASURED until it is run on a phone.

## OCR on the vivo I2304 (Android 16, PD2338F_EX_A_16.2.16.0.W30), 19 Dec 2026

Debug build, `OcrSamplesTest#timing` run alone in a fresh process. Auto language (both recognizers run).
Team-written samples from `tools/ocr_samples/`. Airplane mode was off; no network permission in the app.

| Sample | First read in process (ms) | Warm median of 5 (ms), after 1 warm-up | Warm runs (ms) |
|---|---|---|---|
| english_scam.png (1080x527) | 537 | 299 | 270, 279, 299, 330, 359 |
| hindi_scam.png (1080x388) | 195 | 235 | 206, 228, 235, 242, 258 |
| tall_chat.png (1080x5630, 3 bands) | 1,623 | 1,583 | 1,507, 1,577, 1,583, 1,599, 1,633 |

Only the English row is a cold start (first read in the process). The other "first" values come after it.
Memory: peak `TOTAL PSS` 270,358 KB from `dumpsys meminfo` sampled once a second during that run (16 samples). It
includes the test runner, which runs in the same process.

| APK size (debug) | Bytes |
|---|---|
| stable-day5 | 13,096,354 |
| + Protection Mode (stable-p1-protection) | 13,175,370 |
| + ML Kit libraries only | 57,256,295 |
| + OCR code, gate build on `day6-ocr` (1a9c9b9) | 57,316,335 |
| stable-p2-ocr, the copy in `builds/` | 57,576,445 (differs from the gate build by 260,110 bytes; cause not investigated) |
| + English/Hindi/Telugu UI, gate build on `day6` (8fe214d) | 57,518,443 |
| + offline voice guidance, gate build on `day6` (19c4c2c) | 57,538,635 |

## Offline voices found (19 Dec 2026)

Which installed offline text-to-speech voice LoanGuard would use. Found by `VoiceAvailabilityTest`; nothing was spoken.

| Device | Airplane mode | English | Hindi | Telugu |
|---|---|---|---|---|
| Emulator Pixel 8, API 37 | on | en-US-language | none installed | none installed |
| vivo I2304, Android 16 | off (not switched) | en-IN-language | none installed | te-IN-language |

## Telugu OCR evaluation, branch `day6-telugu-ocr` only (not in the app), 19 Dec 2026

Emulator Pixel 8, API 37. 12 team-written clean renders. "Same outcome" = same Link Guard level and same threat
decision as the drawn text. Measured on a synthetic test set written by the team, not on real messages.

| Model | Same outcome | Risky samples still flagged | APK (debug, bytes) |
|---|---|---|---|
| tel | 8/12 | 4/8 | 87,807,804 |
| tel+eng | 9/12 | 5/8 | 89,867,425 |

## Release APK size (Day 7, M2, build machine)

Release = `./gradlew :app:assembleRelease`, signed with the local Android debug keystore (hackathon build; no release
keystore exists). R8 optimizes only library packages (template setting); whole-app minify was tried and not kept.

| Build | ABIs | Bytes |
|---|---|---|
| Debug (`stable-d7-ocr-gate`) | arm64-v8a, armeabi-v7a, x86, x86_64 | 57,587,391 |
| Release before the ABI filter (unsigned) | all four | 46,396,157 |
| Release with the ABI filter (signed) | arm64-v8a, armeabi-v7a | 23,181,069 |
| Release with the ABI filter + whole-app minify + resource shrinking (trial, not kept) | arm64-v8a, armeabi-v7a | 22,517,203 |
| Release with the ABI filter, after removing the unused `ui-tooling-preview` dependency | arm64-v8a, armeabi-v7a | 23,180,876 |
| Release with the ABI filter and R8 optimisation OFF (Day 7 final fix; the only release build that launches) | arm64-v8a, armeabi-v7a | 30,031,631 |

The 23 MB builds above used the template R8 setting (optimise only androidx/kotlin/kotlinx) and crash at launch
(IllegalAccessError), found in the Day 7 final smoke test; those sizes are not of a working APK. Uncompressed dex in
the working build: 25,002,396 bytes.

ABI filter saving: 23,215,088 bytes. Largest parts of the release APK (compressed): `libmlkit_google_ocr_pipeline.so`
arm64 11,064,544 and armeabi-v7a 6,781,940; dex 2,290,259; ML Kit OCR models in assets 1,908,759 (the Devanagari
package also carries a Bengali line model); `resources.arsc` 746,792.

## Synthetic scalability (Day 7, M2; NOT a phone)

Made-up records only. JVM: build machine Apple M4, Java 25.0.1, unit-test heap capped at 512 MB, each test capped at
120 s (`ScalabilityBenchmark`, run with `-Plg.bench=true`). In-memory store: no Keystore encryption and no file I/O,
so phone times will be higher.

| Records | Encoded size (chars) | Encode (ms) | Load = decode + verify (ms) | Verify only (ms) | One more add at this size, median of 5 (ms) | Heap used (MB) |
|---|---|---|---|---|---|---|
| 100 | 38,494 | 1.2 | 5.2 | 2.2 | 0.21 | 38 |
| 1,000 | 389,494 | 0.9 | 9.8 | 5.9 | 0.75 | 73 |
| 10,000 | 3,908,494 | 5.2 | 36.7 | 21.5 | 5.06 | 178 |

Each add copies the record list and re-encodes (and on the phone re-encrypts and rewrites) the whole chain, so one add
grows linearly with the store and filling a store from empty is quadratic overall. At 10,000 records one add is still
about 5 ms on this machine; no step came near the 60 s stop.

Notification path (JVM, same machine): 10,000 synthetic notifications through `ChatCapture.threats`: median 47.0 µs,
p95 67.7 µs, max 658.1 µs per message (3,333 classified as threats). Duplicate lookup (`containsMessage`, a miss
scans every record) over 10,000 records: median 6.5 µs, max 532.5 µs (200 lookups).

PDF export, emulator Pixel 8 (`sdk_gphone16k_arm64`, Android 17, API 37), debug build, `TimingTest`, 1 run each:

| Records | Time (ms) | Pages |
|---|---|---|
| 50 | 427 | 9 |
| 500 | 1,623 | 84 |
| 2,000 (run because 500 took under 30 s) | 4,934 | 334 |

Peak `TOTAL PSS` of the app process during the 2,000-record export: 125,147 KB (`dumpsys meminfo`, sampled once a
second). No cap was added.

Emulator dry run of `tools/measure.sh` (same emulator; NOT phone numbers; cold start includes a debug build on an
emulator): cold start 6,005, 5,586, 6,362, 5,769, 7,054 ms (median 6,005); 1,000 LinkAnalyzer calls 15,522 ms;
Device Scan 1,837 ms for 260 apps.

## Telugu OCR experiment O1, branch `day7-telugu-ocr` only (not in the app), 19 Dec 2026

Emulator Pixel 8, API 37. Team-written renders and degraded copies, not real-world accuracy. Full table in NOTES.md (O1).

| Set | Setting | Clean same outcome | Risky flagged (clean / degraded) | Dangerous | Median ms per image | Release APK (bytes) |
|---|---|---|---|---|---|---|
| Tuning (72, used to choose) | fast tel+eng, PSM 3 | 9/12 | 5/8 / 25/40 | 18 | 174 | n/a |
| Untuned (72, scored once) | fast tel+eng, PSM 3 | 11/12 | 3/4 / 15/20 | 6 | 60 | 39,509,130 (+16,328,254) |

## Day 8 inventory, by device and build (19 Dec 2026)

Emulator numbers are not phone numbers. Every emulator run used synthetic data only. Nothing in this section was
measured on the vivo.

### Emulator Pixel 8 (`sdk_gphone16k_arm64`, Android 17, API 37), DEBUG build (`stable-d8-ui`, 57,679,239 bytes)

Run with `tools/measure.sh emulator-5580` at 20:15 IST:

| Measurement | Value |
|---|---|
| Cold start, `am start -W` TotalTime, 5 runs (ms) | 7,929, 5,037, 5,897, 5,249, 5,390 (median 5,390) |
| 1,000 LinkAnalyzer calls (ms) | 14,641 (about 15 ms each) |
| One Device Scan (ms) / apps | 1,982 / 261 |
| PDF export, 50 records (ms) / pages | 466 / 9 |
| PDF export, 500 records (ms) / pages | 1,937 / 84 |
| Notification listener registered after force-stops | yes (3 `ThreatNotificationService` lines) |

### Emulator, RELEASE build (`day8-measure`, R8 optimisation off, debug keystore, 30,065,967 bytes)

| Measurement | Value |
|---|---|
| Cold start after `am force-stop`, 5 runs (ms) | 3,212, 1,499, 412, 375, 486 (median 486) |
| Warm start (`LaunchState: HOT`) after Home, 5 runs (ms) | 44, 59, 51, 161, 75 (median 59) |

The first cold start after installing includes one-time setup; that is why it is far above the rest.

### vivo I2304, DEBUG build: NOT MEASURED on Day 8

### vivo I2304 (Android 16), RELEASE build `builds/LoanGuard-day8-release.apk` (f89ba681...), 19 Dec 2026, 20:55 IST

Installed with `adb install -r`; data kept (first-install date unchanged). Phone awake and unlocked.

| Measurement | Runs (ms) | Median |
|---|---|---|
| First launch after install (`am start -W` TotalTime) | 696 | n/a |
| Launch after `am force-stop`, reported as LaunchState WARM | 218, 198, 178, 184, 195 | 195 |
| Warm start after Home, LaunchState HOT | 73, 69, 67, 60, 73 | 69 |

The force-stop launches are not cold starts. With notification access on, the system restarts LoanGuard's process
within 2 s of a force-stop to run the notification listener (process seen as a service right after). A true cold
start would need notification access turned off: NOT MEASURED.

After the runs LoanGuard was reopened. Notification access was still on, and `ThreatNotificationService` was
listed and bound.

The fee-fix APK (`builds/LoanGuard-day8-fee-release.apk`) has NOT been measured on the vivo.

Needs the team lead's go-ahead (DAY8 §E). `tools/measure.sh` installs and times the debug build. The release build
can only be timed with `am start -W`: it has no test package.

### Still NOT MEASURED

- JSON export timing.
- OCR cold and warm on the release build. The Day 6 OCR table above is the debug build on the vivo.
- Notification latency.
- Battery. The steps are in `tools/DEVICE_CHECKLIST.md`, "Day 8 battery test".

No bottleneck was measured that needs a fix. Link Guard checks one message at a time: about 15 ms on a debug
emulator. Detection is frozen at v3.
