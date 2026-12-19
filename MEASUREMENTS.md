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
