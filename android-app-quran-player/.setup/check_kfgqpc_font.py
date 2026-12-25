#!/usr/bin/env python3
"""Checks the Madinah mushaf font (res/font/kfgqpc_hafs.ttf) and the rules that write our text for it.

    pip install fonttools uharfbuzz
    python -X utf8 .setup/check_kfgqpc_font.py [--offline FILE] [--write]

Fetches Quran.com's `text_qpc_hafs` (the Qur'an in this font's coding) for every word, compares it
with what CODINGS["kfgqpc-hafs"] (make_content_catalog.py) makes of ours, and lists every difference.
A word may differ in its pause marks, where the two editions do and ours are kept, or be one of
KNOWN; anything else fails. Then it shapes every word with HarfBuzz: no character without a glyph,
no dotted circle, and no glyph that Quran.com's own text does not also use, except the pause mark
"la" (U+06D9), which its edition no longer has. The font has glyphs that are black blobs, for the
characters it does not expect; this is what finds them.

--write saves app/src/test/resources/kfgqpc_hafs_reference.json, which both apps' unit tests read:
the SHA-256 of Quran.com's words, joined by line feeds, and those that differ from ours, by place;
and app/src/androidTest/assets/kfgqpc_hafs_widths.json, how wide each surah's words are together, in the
font's units, which MadinahFontTest compares with what a phone's own text shaping makes of them.
--offline FILE: {"1:1": [[type, text_uthmani, text_qpc_hafs], ...], ...} saved earlier.
"""
import argparse
import collections
import hashlib
import json
import re
import sys

from make_content_catalog import ASSETS, CODINGS, ROOT, fetch

FONT = ROOT / "app" / "src" / "main" / "res" / "font" / "kfgqpc_hafs.ttf"
OUT = ROOT / "app" / "src" / "test" / "resources" / "kfgqpc_hafs_reference.json"
WIDTHS = ROOT / "app" / "src" / "androidTest" / "assets" / "kfgqpc_hafs_widths.json"
PAUSE = re.compile("[\u06D6-\u06DB]")
RULES = [(re.compile(p), re.sub(r"\$(\d)", r"\\\1", r)) for p, r in CODINGS["kfgqpc-hafs"]]


def draw(text):
    for pattern, replacement in RULES:
        text = pattern.sub(replacement, text)
    return text


# Words with another difference, looked at one by one. Ours is kept in all of them.
KNOWN = {
    "11:13:3": "our text has two plain alifs in the word; theirs an alif wasla, and a dagger alif on a ya",
    "80:25:1": "our text lacks the hamza on the alif",
}


def known(place, ours, theirs):
    if theirs.replace("\u06E4", "") == ours:
        return "the line over the words of a sajda, which our text does not have"
    if theirs.replace("\u06E9", " \u06E9").replace("\u06E4", "") == ours:
        return "a space before the sajda sign, which they have in only some places"
    return KNOWN.get(place)


def reference(offline):
    if offline:
        return json.load(open(offline, encoding="utf-8"))
    out = {}
    for surah in range(1, 115):
        page = 1
        while page:
            d = fetch(f"/verses/by_chapter/{surah}?words=true&word_fields=text_uthmani,text_qpc_hafs&per_page=50&page={page}")
            for v in d["verses"]:
                out[v["verse_key"]] = [[w["char_type_name"], w["text_uthmani"], w["text_qpc_hafs"]] for w in v["words"]]
            page = d["pagination"]["next_page"]
    return out


def compare(text, ref):
    """[(place, ours drawn, theirs)] for every word, and whether each difference is an expected one."""
    pairs, kinds, bad = [], collections.Counter(), []
    for key, ayah in text.items():
        ours, theirs = ayah["words"], ref[key]
        if len(ours) != len(theirs):
            bad.append((key, "word count"))
            continue
        if draw(" ".join(w["text"] for w in ours)) != " ".join(draw(w["text"]) for w in ours):
            bad.append((key, "joined words are drawn differently"))
        for i, (w, t) in enumerate(zip(ours, theirs)):
            if w["char_type"] == "end":
                if draw(w["text"]) != w["text"]:
                    bad.append((key, "ayah number changed"))
                continue
            place, a, b = f"{key}:{i + 1}", draw(w["text"]), t[2]
            pairs.append((place, a, b))
            if a == b:
                kinds["equal"] += 1
            elif PAUSE.sub("", a) == PAUSE.sub("", b):
                kinds["other pause mark"] += 1
            else:
                why = known(place, a, b)
                if why:
                    kinds[why] += 1
                    print(f"  {place}: {why}")
                else:
                    bad.append((place, " ".join(f"{ord(c):04X}" for c in a), " ".join(f"{ord(c):04X}" for c in b)))
    return pairs, kinds, bad


def drawing(text, pairs):
    import uharfbuzz as hb
    from fontTools.ttLib import TTFont

    tt = TTFont(FONT)
    names, cmap = tt.getGlyphOrder(), tt.getBestCmap()
    font = hb.Font(hb.Face(hb.Blob.from_file_path(str(FONT))))

    def shape(s):
        buf = hb.Buffer()
        buf.add_str(s)
        buf.guess_segment_properties()
        hb.shape(font, buf)
        return buf

    def glyphs(s):
        return [names[g.codepoint] for g in shape(s).glyph_infos]

    allowed = {g for _, _, theirs in pairs for g in glyphs(theirs)} | {cmap[0x06D9]}
    allowed -= {names[0], cmap.get(0x25CC)}
    bad = []
    for place, ours, _ in pairs:
        strange = [g for g in glyphs(ours) if g not in allowed]
        if strange:
            bad.append((place, strange))
    for number in range(1, 287):
        digits = "".join(chr(0x660 + int(d)) for d in str(number))
        if len(glyphs(digits)) != 1:  # one ornament with the number in it
            bad.append((number, glyphs(digits)))
    widths = [0] * 114
    for place, ours, _ in pairs:
        widths[int(place.split(":")[0]) - 1] += sum(p.x_advance for p in shape(ours).glyph_positions)
    return bad, widths


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--offline", metavar="FILE")
    p.add_argument("--write", action="store_true")
    a = p.parse_args()
    text = json.loads((ASSETS / "quran_text.json").read_text(encoding="utf-8"))
    pairs, kinds, bad = compare(text, reference(a.offline))
    print(f"{len(pairs)} words:")
    for kind, n in kinds.most_common():
        print(f"  {n:6} {kind}")
    wrong, widths = drawing(text, pairs)
    bad += wrong
    for b in bad:
        print("WRONG", *b)
    if a.write and not bad:
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(json.dumps({
            "about": "Made by .setup/check_kfgqpc_font.py from Quran.com's text_qpc_hafs",
            "words": len(pairs),
            "sha256": hashlib.sha256("\n".join(t for _, _, t in pairs).encode("utf-8")).hexdigest(),
            "fontSha256": hashlib.sha256(FONT.read_bytes()).hexdigest(),
            "theirs": {place: theirs for place, ours, theirs in pairs if ours != theirs},
        }, ensure_ascii=False, indent=0) + "\n", encoding="utf-8", newline="\n")
        WIDTHS.parent.mkdir(parents=True, exist_ok=True)
        WIDTHS.write_text(json.dumps(widths) + "\n", encoding="utf-8", newline="\n")
        print("wrote", OUT.relative_to(ROOT), "and", WIDTHS.relative_to(ROOT))
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
