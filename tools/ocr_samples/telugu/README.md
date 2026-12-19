# Telugu OCR evaluation (Day 6, Phase 5, branch `day6-telugu-ocr` only)

12 team-written Telugu samples (`te_01.png` ... `te_12.png`, text in `truth.tsv`), rendered by `render_telugu.swift`
with macOS text shaping. None comes from a development or holdout set. 7 contain a scam or threat signal, 4 are
benign, 1 mixes English and Telugu.

Models (not committed; put them in `app/src/main/assets/tessdata/` before running):

| File | Source | SHA-256 | Licence |
|---|---|---|---|
| tel.traineddata (2,769,654 bytes) | https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/tel.traineddata | d10691fddd5b67802e1c12800ebb321d3b8bcd8d24a2ac3ff206f93188c04ab5 | Apache-2.0 |
| eng.traineddata (4,113,088 bytes) | https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata | 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2 | Apache-2.0 |

Run (emulator or a secondary device):
`adb shell am instrument -w -e langs tel+eng -e class com.yukthi.loanguard.TeluguOcrEvalTest com.yukthi.loanguard.test/androidx.test.runner.AndroidJUnitRunner`
then `adb logcat -d -s LG_TEOCR`. Only metrics are logged, never text.

Day 7 (O1) also used tessdata_best (put them in `app/src/androidTest/assets/tessdata_best/`; fast ones in
`app/src/androidTest/assets/tessdata_fast/`; all git-ignored):

| File | Source | SHA-256 |
|---|---|---|
| tel.traineddata (9,098,795 bytes) | https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/tel.traineddata | 81b0a1cfaf8bbf0f87da72b8c348264c6f24130766f5c4ade733fc20c05aaccc |
| eng.traineddata (15,400,601 bytes) | https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/eng.traineddata | 8280aed0782fe27257a68ea10fe7ef324ca0f8d85bd2fd145d1c2b560bcb66ba |

Experiment test: `TeluguOcrExperimentTest` (emulator only, `-e o1 true`, see its header for arguments). Results (metrics
only, no OCR text) in `docs/o1_results/`.
