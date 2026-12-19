#!/usr/bin/env python3
"""Checks a LoanGuard JSON evidence export, independently of the app. Python 3 standard library only, no network.

Usage: python3 tools/verify_evidence.py export.json [--head <expected-head-hash>]

Written from the documented format (app/src/main/java/com/yukthi/loanguard/core/EvidenceJson.kt), not from app code:
  fields  = [index as decimal, timestampMillis as decimal, source, text, prevHash]
  payload = "".join(f"{len16(f)}:{f}" for f in fields), where len16 = number of UTF-16 code units
  hash    = lowercase hex SHA-256 of the UTF-8 bytes of payload; no Unicode normalisation; an unpaired surrogate is
            encoded as "?" (as Java does)
  the first prevHash is 64 zeros (genesis); headHash is the last record's hash.

Tamper-evident, not tamper-proof: someone who rewrites the whole file can recompute every hash. Removing the newest
records is detected only with --head and a head hash noted down at export time.

Output never contains record text or sources: only record numbers, hash prefixes and the result.
Exit codes: 0 OK, 1 the chain does not verify, 2 the file cannot be checked (one-line error).
"""
import hashlib
import json
import os
import re
import sys

FORMAT = "loanguard-evidence"
VERSION = 1
GENESIS = "0" * 64
MAX_BYTES = 200 * 1024 * 1024
TOP_KEYS = {"format", "version", "appVersion", "exportedAt", "genesis", "hashing", "records", "headHash"}
RECORD_KEYS = {"index", "timestampMillis", "source", "text", "prevHash", "hash"}
HEX64 = re.compile(r"^[0-9a-f]{64}$")


class Unusable(Exception):
    """The file cannot be checked."""


def len16(s):
    return len(s.encode("utf-16-le", "surrogatepass")) // 2


def record_hash(index, ts, source, text, prev):
    fields = [str(index), str(ts), source, text, prev]
    payload = "".join(f"{len16(f)}:{f}" for f in fields)
    return hashlib.sha256(payload.encode("utf-8", "replace")).hexdigest()


def is_int(v):
    return isinstance(v, int) and not isinstance(v, bool)


def load(path):
    try:
        size = os.path.getsize(path)
    except OSError:
        raise Unusable(f"file not found or not readable: {os.path.basename(path)}")
    if size > MAX_BYTES:
        raise Unusable(f"file is too large to check ({size} bytes, limit {MAX_BYTES})")
    try:
        with open(path, "rb") as f:
            raw = f.read()
        data = json.loads(raw.decode("utf-8"))
    except UnicodeDecodeError:
        raise Unusable("file is not UTF-8 text")
    except (json.JSONDecodeError, RecursionError, ValueError):
        raise Unusable("file is not valid JSON")
    if not isinstance(data, dict):
        raise Unusable("top level is not a JSON object")
    if data.get("format") != FORMAT:
        raise Unusable("not a LoanGuard evidence export (wrong or missing 'format')")
    if not is_int(data.get("version")) or data.get("version") != VERSION:
        raise Unusable(f"unsupported version (expected {VERSION})")
    keys = set(data.keys())
    if keys != TOP_KEYS:
        missing, extra = sorted(TOP_KEYS - keys), sorted(keys - TOP_KEYS)
        raise Unusable(f"unexpected fields (missing: {missing or 'none'}, extra: {extra or 'none'})")
    for k in ("appVersion", "exportedAt", "hashing"):
        if not isinstance(data[k], str):
            raise Unusable(f"'{k}' is not a string")
    if data["genesis"] != GENESIS:
        raise Unusable("'genesis' is not 64 zeros")
    if not isinstance(data["headHash"], str) or not HEX64.match(data["headHash"]):
        raise Unusable("'headHash' is not a 64-character lowercase hex string")
    records = data["records"]
    if not isinstance(records, list):
        raise Unusable("'records' is not a list")
    if not records:
        raise Unusable("'records' is empty: nothing to check")
    for n, r in enumerate(records):
        if not isinstance(r, dict):
            raise Unusable(f"record #{n} is not an object")
        if set(r.keys()) != RECORD_KEYS:
            raise Unusable(f"record #{n} has unexpected fields")
        if not is_int(r["index"]) or not is_int(r["timestampMillis"]):
            raise Unusable(f"record #{n}: 'index' and 'timestampMillis' must be integers")
        if not isinstance(r["source"], str) or not isinstance(r["text"], str):
            raise Unusable(f"record #{n}: 'source' and 'text' must be strings")
        for k in ("prevHash", "hash"):
            if not isinstance(r[k], str) or not HEX64.match(r[k]):
                raise Unusable(f"record #{n}: '{k}' is not a 64-character lowercase hex string")
    return data


def verify(data):
    """Returns (ok, message). Never includes record text."""
    records = data["records"]
    for n, r in enumerate(records):
        if r["index"] != n:
            return False, f"FAIL at record #{n}: index is {r['index']}, expected {n} (a record was removed, added or moved)"
        expected_prev = GENESIS if n == 0 else records[n - 1]["hash"]
        if r["prevHash"] != expected_prev:
            return False, f"FAIL at record #{n}: prevHash {r['prevHash'][:12]}... does not match the previous hash {expected_prev[:12]}..."
        h = record_hash(r["index"], r["timestampMillis"], r["source"], r["text"], r["prevHash"])
        if h != r["hash"]:
            return False, f"FAIL at record #{n}: content does not match its hash (stored {r['hash'][:12]}..., computed {h[:12]}...)"
    if data["headHash"] != records[-1]["hash"]:
        return False, f"FAIL: headHash {data['headHash'][:12]}... is not the last record's hash {records[-1]['hash'][:12]}..."
    return True, f"OK: {len(records)} records verified. Head hash: {records[-1]['hash']}"


def main(argv):
    args = argv[1:]
    head = None
    if "--head" in args:
        i = args.index("--head")
        if i + 1 >= len(args):
            print("ERROR: --head needs a value", file=sys.stderr)
            return 2
        head = args[i + 1].strip().lower()
        del args[i:i + 2]
        if not HEX64.match(head):
            print("ERROR: --head must be a 64-character hex hash", file=sys.stderr)
            return 2
    if len(args) != 1:
        print("usage: python3 tools/verify_evidence.py export.json [--head <expected-head-hash>]", file=sys.stderr)
        return 2
    try:
        data = load(args[0])
        ok, message = verify(data)
    except Unusable as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return 2
    except Exception as e:  # never a stack trace
        print(f"ERROR: could not check the file ({type(e).__name__})", file=sys.stderr)
        return 2
    print(message)
    if not ok:
        return 1
    if head is not None:
        actual = data["records"][-1]["hash"]
        if actual != head:
            print(f"FAIL: the head hash does not match the one you noted ({head[:12]}... expected, file ends at {actual[:12]}...). "
                  "Records may have been removed from the end, or this is a different export.")
            return 1
        print("Head hash matches the value you noted.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
