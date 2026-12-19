#!/bin/sh
# Checks the English, Hindi and Telugu string files:
#  1. the same keys (strings and plurals) in all three, except translatable="false";
#  2. the same placeholders (%1$s, %d, ...) in each translation as in English;
#  3. no hard-coded Text("...") with letters in the Kotlin UI, outside the allow-list below.
# Usage: sh tools/check_strings.sh   (from the project root). Exit code 0 means all checks passed.
cd "$(dirname "$0")/.." || exit 2
python3 - <<'PY'
import re, sys, pathlib, xml.etree.ElementTree as E
res = pathlib.Path("app/src/main/res")
def load(d):
    r = E.parse(res / d / "strings.xml").getroot()
    out, fixed = {}, set()
    for e in r:
        n = e.get("name")
        if e.get("translatable") == "false" or n == "app_name":
            fixed.add(n); continue
        if e.tag == "string":
            out[n] = "".join(e.itertext())
        elif e.tag == "plurals":
            for i in e:
                out[n + "#" + i.get("quantity")] = i.text or ""
    return out, fixed
en, fixed = load("values")
ph = lambda s: sorted(re.findall(r"%(?:\d+\$)?[sd]", s))
bad = 0
for lang in ("values-hi", "values-te"):
    t, _ = load(lang)
    base = lambda k: k.split("#")[0]
    ek = {k for k in en}; tk = {k for k in t}
    for k in sorted(ek - tk):
        # Hindi and Telugu use only one/other; an English "few/many" would still need "other".
        if base(k) + "#other" not in tk:
            print(f"{lang}: missing {k}"); bad += 1
    for k in sorted(tk - ek):
        if base(k) + "#other" not in ek:
            print(f"{lang}: extra {k}"); bad += 1
    for k in sorted(ek & tk):
        if ph(en[k]) != ph(t[k]):
            print(f"{lang}: placeholders differ in {k}: {ph(en[k])} vs {ph(t[k])}"); bad += 1
# Allowed literal Text("...") calls: none in screens. Debug-only or non-UI files may be listed here.
ALLOW = set()
src = pathlib.Path("app/src/main/java/com/yukthi/loanguard")
for f in sorted(src.glob("*.kt")):
    if f.name in ALLOW: continue
    text = f.read_text()
    # Text and the app's own text composables, also when the literal is on the next line.
    for m in re.finditer(r'\b(Text|Muted|Section|Pill|CardHeading|Chip|TabPill|FindingRow)\(\s*"([^"]*)"', text):
        if re.search(r"[A-Za-z\u0900-\u0C7F]", m.group(2)):
            line = text.count("\n", 0, m.start()) + 1
            print(f"{f}:{line}: hard-coded {m.group(1)}(\"{m.group(2)}\")"); bad += 1
print(f"keys: {len(en)} English entries, {len(fixed)} not translatable")
print("check_strings: " + ("OK" if bad == 0 else f"{bad} problem(s)"))
sys.exit(1 if bad else 0)
PY
