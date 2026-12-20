# Evidence Vault: how it works and what it can and cannot show

Written on Day 11 from the source code on branch `day11-final-polish` (APK source of Day 10: `8877d29`; no evidence
code changed since). Every statement names the file and function it comes from. All examples use synthetic records
with fictional lender names; no real evidence, vault file or key was read.

Paths are relative to `app/src/main/java/com/yukthi/loanguard/` unless they start with `tools/` or `docs/`.

---

## Mentor summary (one page)

- **What is saved.** Only messages LoanGuard judges threatening (from notifications of apps the user ticked, or a
  message the user saves by hand or from a High Link Guard result). Each record holds: index, time (phone clock),
  source label, message text (at most 2,000 characters), the previous record's hash and its own hash.
  (`core/EvidenceChain.kt` `EvidenceRecord`; `EvidenceRepository.kt` `EvidenceLog.add`, `EvidenceLog.limit`.)
- **How it is stored.** One file, `files/evidence.bin` in the app's private storage, encrypted with AES-256-GCM. The
  key lives in Android Keystore under the alias `loanguard_evidence_key` and cannot be exported.
  (`SecureStorage.kt` `SecureStorage.write`, `createKey`.)
- **Is the key bound to the fingerprint or screen lock? No.** There is no `setUserAuthenticationRequired` (or any
  related setting) anywhere in the source. The fingerprint/face/screen-lock prompt is an **app-level gate in front of
  the Evidence screen**. The key itself decrypts without a prompt for any code running as this app, which is what lets
  capture work in the background while the screen is locked. (`SecureStorage.kt` `createKey`; `EvidenceLock.kt`;
  `LockGate.kt` `LockCard`; `core/LockState.kt`.)
- **Hash chain.** Each record's SHA-256 hash covers its index, time, source, text and the previous record's hash, so
  changing, reordering or removing a record in the middle breaks the chain. (`core/EvidenceChain.kt` `hashOf`,
  `verify`.)
- **Vault hash and export hash** are both *the hash of the newest record* (the head hash of the chain): the vault hash
  of the live vault, the export hash of the snapshot at export time. **Neither is a checksum of the PDF or JSON
  file.** (`EvidenceScreen.kt` `EvidenceContent`; `core/VaultCoordinator.kt` `ExportFacts.of`;
  `core/EvidenceJson.kt` `headHash`.)
- **Exports are not encrypted.** The PDF and JSON go to Downloads (Android 10+) or to a share sheet (below 10). Delete
  All does **not** remove files already saved to Downloads or shared. (`PdfExporter.kt`, `JsonExporter.kt`,
  `EvidenceExports.kt` `deleteAll`.)
- **Independent check.** `tools/verify_evidence.py` recomputes every hash of a JSON export with the Python standard
  library. With `--head <hash noted earlier>` it also detects removal of the newest records. It cannot check a PDF.
- **Limits we state ourselves.** (1) Tamper-evident, not tamper-proof: whoever can rewrite the whole chain can
  recompute every hash, and removing the newest records or rebuilding everything is detected only against a head hash
  noted somewhere else earlier. (2) Times come from the phone's clock. (3) The unlock gates the screen, not the key;
  a rooted or instrumented phone, or code running as this app, can read the evidence. It is not legally certified.

---

## 1. How evidence is collected

### 1.1 Threat Shield (automatic, from notifications)

1. `ThreatNotificationService.onNotificationPosted` receives every notification the system gives the listener.
   It drops, before reading any text: LoanGuard's own notifications, apps the user has not ticked
   (`WatchedApps.isWatched`), ongoing notifications and group summaries.
2. `ThreatNotificationService.read` takes the text: chat messages (`MessagingStyle`) first, then inbox lines
   (`EXTRA_TEXT_LINES`), then the single big text or text. For inbox notifications only new lines are kept
   (`core/ChatCapture.kt` `LineHistory.newLines`, held as digests in memory).
3. `core/ChatCapture.kt` `ChatCapture.threats` drops messages written by the phone's user (`fromUser`) and empty
   ones, and keeps a message only if `ThreatClassifier.classify(body, time).isThreat`. The saved text is
   `"<sender>: <body>"` when the notification names a sender. The time is the message's own time when it has one,
   else the notification's post time.
4. The source label is built by `ChatCapture.source`: `"<app label> (notification)"`, plus `" - <conversation
   title>"` when there is one (a trailing "(3 messages)" count is removed).
5. On a worker thread, `EvidenceRepository.capture` calls `EvidenceLog.add`. If saving fails, the message is only
   counted (`DropCounter.record`, a digest held in memory and an integer in SharedPreferences `capture`), never
   stored.

### 1.2 Saves by the user

- **Evidence tab, manual add:** `EvidenceScreen.kt` `EvidenceContent.save` calls `EvidenceRepository.addThreat` with
  source `"manual"` (`EvidenceText.kt` `MANUAL_SOURCE`). If `ThreatClassifier` does not find a threat, the user must
  confirm "save anyway" first (`confirmSave` dialog).
- **Link Guard:** on a High result, `MainActivity.kt` `SaveAsEvidence` calls `addThreat` with source
  `"Link Guard (pasted)"` (`LINK_GUARD_SOURCE`). It works while the Evidence tab is locked and shows nothing already
  stored.
- For both, the time is the moment of saving (`System.currentTimeMillis()`), not when the message arrived
  (`EvidenceText.kt` `savedByUser`; the PDF prints "Saved on" for these and "Received" for the rest).

### 1.3 What a record holds

`core/EvidenceChain.kt` `EvidenceRecord(index, timestampMillis, source, text, prevHash, hash)`. Text longer than
2,000 UTF-16 characters is cut and followed by `"[truncated: original N characters]"` (`EvidenceLog.limit`).

### 1.4 Duplicates

`EvidenceLog.isRepost` decides, by the `Dedupe` mode chosen in `ChatCapture.threats`:

| Mode | When | Treated as a duplicate if |
|---|---|---|
| `MESSAGE_TIME` | message carries its own time | same source, text and time anywhere in the chain (`EvidenceChain.containsMessage`) |
| `LINE_HISTORY` | inbox line, earlier post unknown | same source and text within 24 hours |
| `NEW_LINE` | inbox line known to be new | never (two identical new lines are both real) |
| `LAST` | everything else, including user saves | same source, text and time anywhere, or the newest record has the same source and text and is less than 10 minutes apart (`isDuplicateOfLast`, `withinWindow`) |

The duplicate check runs before the chain-state check, so a re-post of a saved message is never counted as lost
(`EvidenceLog.add`).

### 1.5 What is NOT stored

- Notifications from apps the user did not tick, LoanGuard's own, ongoing ones and group summaries
  (`onNotificationPosted`).
- Messages that are not classified as threats, and messages written by the user (`ChatCapture.threats`).
- Images, attachments, contact details beyond the sender name shown in the notification, the app's package name
  (the label is stored instead), or any analysis result. Categories shown on a record are recomputed when it is
  displayed (`EvidenceText.kt` `details`; "Reanalysed with the current rules" note, `ev_reanalysed`, in `RecordCard`).
- Text of threats that could not be saved (only a count; `DropCounter`).
- Nothing is logged: `ThreatNotificationService.kt`, `EvidenceRepository.kt` and `SecureStorage.kt` contain no `Log` call.

## 2. Storage

All from `SecureStorage.kt`.

| Item | Value | Where |
|---|---|---|
| Cipher | `AES/GCM/NoPadding` | `TRANSFORMATION` |
| Key | AES, 256 bits, generated inside `AndroidKeyStore` | `createKey`: `KeyGenerator.getInstance(KEY_ALGORITHM_AES, "AndroidKeyStore")`, `setKeySize(256)` |
| Alias | `loanguard_evidence_key` | `KEY_ALIAS` |
| Purposes / mode / padding | encrypt and decrypt; `BLOCK_MODE_GCM`; `ENCRYPTION_PADDING_NONE` | `createKey` |
| Other key settings | none (no user authentication, no unlocked-device requirement, no StrongBox request) | `createKey` |
| File | `files/evidence.bin` in app-private storage | `FILE_NAME`, `write` |
| Layout | 12-byte IV, then ciphertext followed by the 16-byte GCM tag | `write` (`it.write(iv)`, `it.write(encrypted)`), `IV_BYTES`, `TAG_BITS = 128` |
| Plaintext | `EvidenceCodec.encode(chain)`: line `LG1`, then one line per record `index|time|base64(source)|base64(text)|prevHash|hash` | `core/EvidenceCodec.kt` |

- **Non-exportable key:** Android Keystore keys never leave the Keystore as raw bytes; the app only gets a handle
  (`existingKey` returns a `SecretKey` from `KeyStore.getKey`). The code does not request hardware backing, so
  whether the key sits in a TEE or StrongBox depends on the phone.
- **Fresh IV per write:** `write` calls `cipher.init(ENCRYPT_MODE, key)` without an IV, so the Keystore generates a
  random 12-byte IV for every encryption (randomised encryption is the Keystore default), and `check(iv.size == 12)`
  confirms its length. The IV is written in front of the ciphertext.
- **Atomic write:** the new file is written to `evidence.bin.tmp`, `fd.sync()`ed, then renamed over the old one; on
  any failure the old file is left as it was (`write`).
- **What the GCM tag protects:** integrity of the whole ciphertext under that key and IV. Any changed byte in the
  IV, ciphertext or tag makes decryption fail with `AEADBadTagException`. No associated data is used.
- **Failed decrypt** (`readFile`, `decryptFailure`, `EvidenceLog.load`):
  - file missing: `Empty`;
  - key missing (for example a restored or transferred phone): `KeyLost`;
  - file shorter than IV plus tag, or `AEADBadTagException`: `Corrupted`;
  - any other exception (for example a passing Keystore error): `TemporaryFailure`, shown as "Temporarily
    unavailable", nothing is changed and new threats are counted, not saved;
  - decrypts but does not decode, or decodes but `EvidenceChain.verify` fails: treated as damaged.
  Damage must be seen twice, at least 3 seconds apart (`CONFIRM_MILLIS`), before the file is renamed to
  `evidence.bin.damaged-<time>` (`SecureStorage.quarantine`) and a new empty list starts. Set-aside files are never
  removed automatically; the user is offered a PDF of a set-aside file when it can still be decrypted, and deletes
  them only after a confirmation that lists them by name (`EvidenceScreen.kt` damaged section, `confirmDamaged`).
- **Backup:** `android:allowBackup="false"` (`AndroidManifest.xml`). No `dataExtractionRules` file is set (lint
  reports `DataExtractionRules`); on Android 12+ a device-to-device transfer may therefore still copy app files. A
  copied `evidence.bin` cannot be decrypted on the new phone because the Keystore key does not move (`KeyLost`).

## 3. Is the Keystore key authentication-bound?

**Verified answer: no.** A search of the whole source tree (`app/src`, `demoloan/src`, `tools`) finds no
`setUserAuthenticationRequired`, `setUserAuthenticationValidityDurationSeconds`,
`setUserAuthenticationParameters`, `setInvalidatedByBiometricEnrollment`, `setUnlockedDeviceRequired`,
`setUserConfirmationRequired` or `setIsStrongBoxBacked`. `SecureStorage.createKey` sets only purposes, block mode,
padding and key size.

What the unlock actually does:

- `EvidenceScreen.kt` `EvidenceScreen` shows the records only when `LockState.contentVisible` is true; otherwise it
  shows `LockGate.kt` `LockCard`, which composes no record text.
- `LockCard` opens `BiometricPrompt` with `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` (or `DEVICE_CREDENTIAL` on API 30+
  when that is what works) (`EvidenceLock.authenticators`). Success calls `EvidenceLock.authenticated()`. The
  prompt returns no crypto object; it is not used to unlock the key.
- Relock: `MainActivity.onStop` calls `EvidenceLock.lock()` unless the activity is only rotating; changing to another
  tab (`BottomTabs` callback), and an incoming shared text or picture, also lock it (`MainActivity.kt`
  `LoanGuardApp`). A new process starts locked (`EvidenceLock` initial `LockState`).
- A phone with no screen lock shows the content without a prompt and says so ("evidence is not protected from
  someone who picks it up", `lock_no_screen_lock`); the user can also switch "Require unlock" off while unlocked
  (`LockState.requireUnlock`).
- `FLAG_SECURE` is set while the Evidence tab is shown (`EvidenceScreen.kt` `SecureWindow`, `Config.SECURE_SCREENS
  = true`): no screenshots, no recents thumbnail.
- `core/LockState.kt` says it in its own KDoc: "It protects the screen only, not the stored file."

What the Keystore does and does not give:

- **Does:** the key material cannot be copied out of the phone, so a copy of `evidence.bin` taken off the phone
  (backup, transfer, file copy) cannot be decrypted elsewhere. Other apps cannot use the key or read app-private
  files on a normal, unrooted phone.
- **Does not:** stop code running *as LoanGuard* on that phone from decrypting at any time without a prompt
  (that is how background capture works); stop a rooted or instrumented phone, or a debugger attached to the app,
  from using the key or reading memory; stop someone who unlocks the phone (or the Evidence tab) from seeing the
  records.

This section is an explanation only. No change is recommended or made here.

## 4. Hash chain

`core/EvidenceChain.kt`:

- **Genesis:** `GENESIS` = 64 zeros. The first record's `prevHash` is genesis.
- **Record hash input** (`hashOf`): fields `[index, timestampMillis, source, text, prevHash]`, the two numbers as
  decimal strings. Each field becomes `"<length>:<field>"` (length = number of UTF-16 code units, Kotlin
  `String.length`), and these are joined with nothing between them. The hash is lowercase hex SHA-256 of the UTF-8
  bytes. The length prefix stops two different field splits from giving the same payload. No Unicode normalisation.
  Documented again in `core/EvidenceJson.kt` (`HASHING` constant and KDoc).
- **`append`:** `prevHash` = previous record's hash (or genesis), index = chain size.
- **`verify`:** for every record, index must equal its position, `prevHash` must equal the previous record's hash
  (genesis for the first), and the stored hash must equal the recomputed one. One mismatch returns false.
- **When it runs:** on every load (`EvidenceLog.load`), on a set-aside file before its PDF
  (`EvidenceScreen.kt` `export`, `EvidenceExports.start` for `DAMAGED_PDF`). After a successful `add` the new chain
  is marked intact without re-running `verify`, because it is the verified chain plus one record made by `append`.
- **Head hash:** the newest record's hash (`EvidenceJson.headHash`; genesis for an empty list). Because each hash
  covers the previous one, the head hash commits to the whole chain up to that record.
- The KDoc of `EvidenceChain` mentions a "planned: Keystore-signed head". **It is not implemented.** No signature
  exists anywhere in the code.

## 5. Vault hash and export hash

Confirmed against the current code; the Day 8 reading was correct.

| Name on screen | String | Value in code |
|---|---|---|
| "Current vault, latest record hash" + "Copy current vault hash" | `ev_head_hash`, `ev_copy_vault_hash` | `state.records.lastOrNull()?.hash`, i.e. `last.hash` of the live vault (`EvidenceScreen.kt` `EvidenceContent`) |
| "This export ... head hash" + "Copy this export's hash" | `ev_export_facts`, `ev_copy_export_hash` | `facts.headHash` = `EvidenceJson.headHash(snapshot)` (`core/VaultCoordinator.kt` `ExportFacts.of`, made in `exportWith` from the snapshot that was exported) |

- Both are **head hashes of the chain**. **Neither is a checksum of the PDF or JSON file bytes**; hashing the file
  (for example with `shasum`) gives a different value, and two exports of the same records differ in bytes because
  the export time is written inside the file.
- The same value is printed in the PDF ("This export's head hash", `PdfExporter.kt` `Writer.write`) and stored as
  `headHash` in the JSON (`EvidenceJson.encode`).
- Right after an export, with no new record, the two are equal. When records are added later, the vault hash moves
  to the new newest record and the old export hash stays the same. The old export hash is then still inside the
  vault as the `hash` of record number *N−1* (zero-based), where *N* is the old export's record count, and as the
  `prevHash` of the record after it. (Shown in example 10.8.)
- Copying puts only the hash on the clipboard (`EvidenceScreen.kt` `copyHash`, label "LoanGuard hash").
- To prove later that nothing was removed from the end, the hash must have been noted **somewhere outside the phone,
  earlier** (written down, sent to someone). A hash read from the same phone at the same time proves nothing about
  removal.

## 6. Exports

| | PDF report | JSON copy |
|---|---|---|
| Code | `PdfExporter.kt` `export`, `Writer.write` | `JsonExporter.kt` `export`; content `core/EvidenceJson.kt` `encode` |
| Started by | "Export PDF" | "Export for checking (JSON)" and a confirmation dialog (`ev_json_title` / `ev_json_body`) |
| Content | Title, generation time (IST), "Times come from this phone's clock", record count, this export's head hash, a chain-check line, then per record: number, "Saved on"/"Received" time, source, re-analysed categories, outside-hours note, full text; helplines; footer "Tamper-evident (hash chain), not tamper-proof. Not legal advice." | `format`, `version` (1), `appVersion`, `exportedAt` (UTC, seconds), `genesis`, `hashing`, `records` (index, timestampMillis, source, text, prevHash, hash for every record), `headHash` |
| Scope | Every record of the snapshot taken at the tap (`EvidenceExports.start` → `VaultCoordinator.exportWith`) | the same |
| Chain-check line | from `state.chainIntact` at the tap (for a set-aside file: `EvidenceChain.verify` of its records) | none; the verifier recomputes |
| Encrypted | **No** | **No** |
| Written to | Android 10+: `Downloads/LoanGuard-evidence-<date>.pdf` via MediaStore; below 10: `cache/exports/` then a share sheet | `Downloads/LoanGuard-evidence-<date>.json`; below 10: `cache/exports/` then a share sheet |

- **Delete All** (`EvidenceExports.deleteAll`): refused while an export runs; removes `cache/exports/`
  (`PdfExporter.deleteCached`), forgets the last export's facts, and deletes `evidence.bin` and its `.tmp`
  (`EvidenceRepository.clearAll` → `SecureStorage.delete`). It **does not** remove files saved to Downloads or
  already shared, and set-aside damaged files are removed only after a second, separate confirmation. The dialog says
  this (`ev_delete_body`). An export that was running when the vault was deleted removes its own file
  (`VaultCoordinator` rule b, `ExportRun.Abandoned`).
- **Sharing implications:** a saved export is a normal file in Downloads. Any app with access to Downloads, and
  anyone it is sent to, can read the full message text. The Keystore and the unlock do not cover it. Delete All
  leaves it in place.

## 7. The independent verifier, `tools/verify_evidence.py`

- Python 3 standard library only, no network. Written from the documented format in `core/EvidenceJson.kt`.
- **Checks the file is a well-formed export** (`load`): exact top-level and record keys, `format`/`version`, genesis
  = 64 zeros, every hash 64 lowercase hex characters, integers where expected; rejects duplicate keys, NaN/Infinity,
  a byte-order mark, trailing data and an empty record list.
- **Recomputes** (`verify`, `record_hash`): for every record, index = position, `prevHash` = previous hash (genesis
  first), hash = SHA-256 of the length-prefixed payload; and `headHash` = the last record's hash.
- **`--head <hash>`** additionally compares the file's last record hash with a hash you noted earlier. That is the
  only way it detects removal of the newest records or a consistently rebuilt chain. It compares with the **last**
  record only: checking a *later* export against an older noted hash needs a look at record *N−1* (example 10.8).
- **Output** never contains record text or sources: only record numbers, counts, hash prefixes and the result.
- **Exit codes:** 0 OK; 1 FAIL (chain broken, or `--head` mismatch); 2 ERROR (file cannot be checked); 3 chain
  consistent but not fully verified (text with unpaired surrogates, hashed as "?").
- **PDF exports are not checked by it**, and cannot be: the PDF has no per-record hashes and its times are rounded
  to the minute.

## 8. Detection matrix

"Reference hash" means a head hash noted outside the phone before the change.

| Change | Detected? | Why |
|---|---|---|
| Edit a record's text | **Yes** | its hash no longer matches (`verify`; example 10.2) |
| Edit a timestamp | **Yes** | the time is a hashed field (example 10.3) |
| Reorder records | **Yes** | index and `prevHash` no longer match (example 10.4) |
| Delete a middle record | **Yes** | index and `prevHash` of the next record no longer match (example 10.5) |
| Delete the newest records (truncation) | **Only with a reference hash** | what remains is a valid shorter chain (example 10.6) |
| Delete everything | **Only with a reference hash** | an empty vault is valid; Delete All is a normal action |
| Append forged records at the end | **No** for content, by the chain alone | someone who can write the vault (code running as the app, or the app's own manual save) makes valid records; a reference hash shows the chain only grew, not that new records are genuine |
| Rebuild the whole chain consistently | **Only with a reference hash** | every hash is recomputed (example 10.7) |
| Replace the vault with another valid chain | **Only with a reference hash** | same as a rebuild; also needs the key, i.e. running as this app on this phone |
| Tamper with an exported JSON | **Yes** for edits, reorder, middle deletion and a changed `headHash` field; **only with `--head`** for truncation and a full rebuild | `verify_evidence.py` (examples 10.2–10.7, 10.9) |
| Tamper with an exported PDF | **No** | no tool checks a PDF; it is a readable report only |
| Modify the ciphertext file | **Yes** | GCM tag fails → `Corrupted`, set aside after a second read (`SecureStorage.readFile`, `EvidenceLog.load`); the old content is not recovered |

**Without a trusted head hash noted elsewhere, truncation and complete reconstruction cannot be detected.**

## 9. Wording we use, and why

- **"Tamper-evident, not tamper-proof."** The chain makes some changes visible (section 8). It cannot stop changes,
  and whoever controls the app or a rooted phone can rewrite the vault and every hash. This phrase is in the app
  (`ev_tamper_evident`, `ev_json_body`), the PDF footer and the verifier's docstring.
- **"Not legally certified."** No certification, signature, trusted timestamp or third-party custody is involved.
  Times come from the phone's clock, which the user can change. The PDF says "Not legal advice". Whether a court
  accepts any of it is not something the app can decide, and we make no claim about it.

## 10. Synthetic worked examples

Made with the app's own `EvidenceChain.append` and `EvidenceJson.encode` in
`app/src/test/java/com/yukthi/loanguard/Day11EvidenceExamplesTest.kt`, which also asserts every hash below. Lender
names are fictional. Commands, from the repository root:

```sh
./gradlew :app:testDebugUnitTest --tests com.yukthi.loanguard.Day11EvidenceExamplesTest
# writes app/build/d11-evidence/*.json
python3 -I tools/verify_evidence.py app/build/d11-evidence/intact.json --head 13cadafd405b16796066ed028d9f1050024ea6298814c0dd806cbcabbb0bc322
```

### 10.1 Intact 3-record chain

| # | time (IST) | source | text |
|---|---|---|---|
| 0 | 1 Dec 2026 10:00 (`1796099400000`) | `manual` | Fictional QuickRupee Loans: pay Rs 1999 processing fee before we release your loan (synthetic). |
| 1 | 10:05 (`1796099700000`) | `Messages (notification) - FakeLend Demo` | FakeLend Demo: repay today or we will message everyone in your contacts (synthetic). |
| 2 | 10:12 (`1796100120000`) | `Link Guard (pasted)` | Fictional Paisa Turant: send Rs 500 now or we share your photos (synthetic). |

Payload of record 0 (what is hashed):

```
1:013:17960994000006:manual95:Fictional QuickRupee Loans: pay Rs 1999 processing fee before we release your loan (synthetic).64:0000000000000000000000000000000000000000000000000000000000000000
```

| # | prevHash | hash |
|---|---|---|
| 0 | `0000…0000` (genesis) | `acb2a0b5c12f5aafb820993532cf944646aab1baf90efa08ae50ba7e9d50a03d` |
| 1 | `acb2a0b5…a03d` | `ad2cacb652040ee47a82e6fee85223ce50a3981bba262be3ca81f92aca2116f5` |
| 2 | `ad2cacb6…16f5` | `13cadafd405b16796066ed028d9f1050024ea6298814c0dd806cbcabbb0bc322` (head) |

The three hashes were also recomputed by a separate five-line Python script (plain `hashlib`, not the verifier) and
matched. `EvidenceChain.verify` = true.

```
$ python3 -I tools/verify_evidence.py app/build/d11-evidence/intact.json --head 13cadafd…c322
OK: 3 records verified. Head hash: 13cadafd405b16796066ed028d9f1050024ea6298814c0dd806cbcabbb0bc322
Head hash matches the value you noted.
exit 0
```

### 10.2 Edited text (record 1: "today" → "next month", hashes kept)

`EvidenceChain.verify` = false.
```
FAIL at record #1: content does not match its hash (stored ad2cacb65204..., computed ad145f521244...)
exit 1
```

### 10.3 Edited timestamp (record 1 moved one hour later)

`verify` = false.
```
FAIL at record #1: content does not match its hash (stored ad2cacb65204..., computed df181a76ea11...)
exit 1
```

### 10.4 Reordered (records 0, 2, 1)

`verify` = false.
```
FAIL at record #1: index is 2, expected 1 (a record was removed, added or moved)
exit 1
```

### 10.5 Deleted middle record (records 0, 2)

`verify` = false.
```
FAIL at record #1: index is 2, expected 1 (a record was removed, added or moved)
exit 1
```

### 10.6 Truncated (newest record removed)

`verify` = **true**: what is left is a valid chain ending at `ad2cacb6…16f5`.
```
$ python3 -I tools/verify_evidence.py truncated.json
OK: 2 records verified. Head hash: ad2cacb652040ee47a82e6fee85223ce50a3981bba262be3ca81f92aca2116f5
exit 0
$ python3 -I tools/verify_evidence.py truncated.json --head 13cadafd…c322
OK: 2 records verified. Head hash: ad2cacb652040ee47a82e6fee85223ce50a3981bba262be3ca81f92aca2116f5
FAIL: the head hash does not match the one you noted (13cadafd405b... expected, file ends at ad2cacb65204...). Records may have been removed from the end, or this is a different export.
exit 1
```

### 10.7 Rebuilt consistently (record 1 text changed, every hash recomputed)

`verify` = **true**, head `0a5b1956142ebc01519f96106068f4504a6620182fa6a36295008e2d0e433a0d`. Without `--head`:
`OK: 3 records verified`, exit 0. With `--head 13cadafd…c322`: `FAIL: the head hash does not match`, exit 1.

### 10.8 A later chain (one record added after the export of 10.1)

`verify` = true, new head `d7863c8c174ff5c02058a6156bb3b392b8550fc71370f9344bab717437c4b65f`. Record #2 still has hash
`13cadafd…c322` and record #3 has it as `prevHash`. `verify_evidence.py later.json --head 13cadafd…c322` reports a
mismatch (exit 1), because `--head` compares with the last record only. To check that the later chain contains the
earlier export unchanged:

```sh
python3 -I -c "import json,sys; d=json.load(open(sys.argv[1])); print(d['records'][2]['hash'] == sys.argv[2])" \
  app/build/d11-evidence/later.json 13cadafd405b16796066ed028d9f1050024ea6298814c0dd806cbcabbb0bc322
# True
```

### 10.9 Exported JSON with only `headHash` changed

```
FAIL: headHash 03cadafd405b... is not the last record's hash 13cadafd405b...
exit 1
```

Not reproducible off the phone: tampering with `evidence.bin` itself (the Keystore key exists only on the phone). The
failure path (`AEADBadTagException` → `Corrupted`) is covered by `decryptFailure` and by `EvidenceLogTest`
(`invalidDataIsCorruptedAndLeftUntouched`, `unreadableFileIsNeverOverwritten`, `brokenChainIsShownButNotExtended`).

## 11. How to explain it to mentors

**One paragraph.** LoanGuard saves only messages it judges threatening, on the phone, in one file encrypted with
AES-256-GCM. The key is generated inside Android Keystore and cannot be exported, so a copy of the file is useless
elsewhere. Every record is chained to the one before it with SHA-256, so if anyone edits, reorders or removes a record
in the middle, the app and an independent Python script both report it. The screen and the export show the head hash;
if the user writes it down or sends it to someone, removing the newest records or rebuilding the list can also be
shown later. It is tamper-evident, not tamper-proof, and not legally certified.

**Three likely questions.**

1. *"Is the evidence locked behind the fingerprint?"* The screen is; the key is not. The fingerprint or screen-lock
   prompt decides whether the Evidence tab shows records. The key is deliberately usable without a prompt, so threats
   can be saved in the background while the phone is in the pocket. Someone who can run code as LoanGuard, or has a
   rooted phone, can read the file.
2. *"Can a lender or the user fake the evidence?"* They cannot quietly change or remove a saved record in the middle:
   the chain breaks and the app shows it. Someone in control of the app could rebuild the whole list or remove the
   newest records consistently; that is only caught against a head hash noted elsewhere earlier. New records added
   with the app's normal save are not proven genuine by the chain.
3. *"Is the vault hash a checksum of the PDF?"* No. It is the hash of the newest record, which covers the whole chain
   before it. A PDF is a readable report and cannot be checked by our tools; the JSON export can be checked with
   `tools/verify_evidence.py`.

**The three limits we state ourselves.**

1. Tamper-evident, not tamper-proof: truncation and a full rebuild are detected only against a head hash noted
   elsewhere earlier.
2. Times come from the phone's clock.
3. The unlock gates the screen, not the key; exports are not encrypted and stay after Delete All.
