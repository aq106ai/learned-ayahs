#!/usr/bin/env python3
"""Corrects the slips in Quran.com's `text_uthmani`, which quran_text.json was made from.

    python -X utf8 .setup/fix_quran_text.py           # after quran_text.json is made again; does nothing twice
    python -X utf8 .setup/fix_quran_text.py --check   # fails if one of them is there

All 77,429 words were compared (check_kfgqpc_font.py) with the King Fahd Glorious Qur'an Printing
Complex's own text of the Madinah mushaf, `text_qpc_hafs`. These three are the only ones that differ in
their letters or spacing, and not only in a pause mark or in how the sajda is shown. Tanzil's Uthmani text
(tanzil.net) agrees with the Complex in all three. The owner approved the change on 26 December 2026.
Pause marks stay as Quran.com has them. Add a word here only with the same two sources.
"""
import re
import sys
from pathlib import Path

TEXT = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "quran_text.json"

# (ayah, word, as Quran.com has it, corrected)
SLIPS = [
    # A space inside the word.
    ("5:52", 12, "\u062F\u064E\u0627\u0653\u0626\u0650\u0631\u064E \u0629\u064C\u06ED \u06DA", "\u062F\u064E\u0627\u0653\u0626\u0650\u0631\u064E\u0629\u064C\u06ED \u06DA"),
    # Everyday spelling: two plain alifs. As 10:38, 11:35 and 46:8 have the same word.
    ("11:13", 3, "\u0627\u0641\u0652\u062A\u064E\u0631\u064E\u0627\u0647\u064F \u06D6", "\u0671\u0641\u0652\u062A\u064E\u0631\u064E\u0649\u0670\u0647\u064F \u06D6"),
    # No hamza on the alif.
    ("80:25", 1, "\u0627\u064E\u0646\u0651\u064E\u0627", "\u0623\u064E\u0646\u0651\u064E\u0627"),
]


def main():
    text = TEXT.read_bytes().decode("utf-8")
    found = 0
    for ayah, position, wrong, right in SLIPS:
        def word(w):
            return re.compile(r'("%s":\{"words":\[(?:(?!\]).)*?\{"position":%d,"text":")%s(")' % (ayah, position, re.escape(w)))

        text, n = word(wrong).subn(lambda m: m[1] + right + m[2], text)
        if n + len(word(right).findall(text)) not in (1, 1 + n):
            sys.exit(f"{ayah}, word {position}, is neither as Quran.com had it nor corrected: look at it again")
        found += n
        print(f"{ayah}, word {position}: {'was wrong' if n else 'right'}")
    if "--check" in sys.argv:
        sys.exit(1 if found else 0)
    if found:
        TEXT.write_bytes(text.encode("utf-8"))


if __name__ == "__main__":
    main()
