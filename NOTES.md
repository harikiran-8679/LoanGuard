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
