package com.quran.learnedplayer.data

/**
 * Our text, written the way one mushaf font wants it (`content_catalog.json` "codings"): the Madinah
 * mushaf font keeps the marks in places of its own, and draws some of ours as black blobs. The same
 * rules as the web's core/quranCoding.js; `.setup/make_content_catalog.py` has them, with reasons.
 *
 * The result is for drawing with that font and nothing else. Never store, copy, share, search or
 * read it aloud, and never code a text twice.
 */
class QuranCoding(rules: List<Pair<String, String>>) {
    private val rules = rules.map { (pattern, to) -> Regex(pattern) to to }

    /** [text], a word or words joined by spaces, in the font's coding. */
    fun code(text: String): String = rules.fold(text) { t, (pattern, to) -> pattern.replace(t, to) }
}
