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
