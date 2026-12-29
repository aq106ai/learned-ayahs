package com.quran.learnedplayer.data

/** Outcome of parsing free-form ayah references. */
data class AyahRefResult(
    val ids: Set<Int>,
    /** Tokens that matched nothing, so the UI can say what it ignored rather than drop it silently. */
    val unparsed: List<String>,
)

/**
 * The reference grammar shared by the quick-add box, the sync export/import, and the LLM prompt.
 *
 * Accepted tokens, comma- or newline-separated:
 * - `2:255`      a single ayah
 * - `36:1-83`    a range within a surah
 * - `112`        a whole surah
 * - `78-114`     a range of whole surahs
 * - `Al-Baqarah 255`, `Yasin 1-20`, `البقرة ٢٥٥`   by name, with an optional ayah/range
 *
 * Surah names are matched loosely (case, spaces, hyphens and a leading "Al" are ignored) because
 * the input may be typed by hand or written by an LLM. An Arabic or Urdu keyboard's own digits,
 * commas and letters are read like the others.
 */
object AyahRef {

    fun parse(input: String): AyahRefResult {
        val ids = sortedSetOf<Int>()
        val unparsed = mutableListOf<String>()

        for (token in tokenize(plain(input))) {
            val matched = parseToken(token, ids)
            if (!matched) unparsed += token
        }
        return AyahRefResult(ids, unparsed)
    }

    /**
     * Global ids as compact references: a fully-learned surah collapses to `112`, runs collapse
     * to `36:1-83`. Inverse of [parse].
     *
     * Where a run breaks is [AyahSections]' decision, so a reference and a section heading for the
     * same stretch always agree. Collapsing a whole surah to its bare number is this formatter's
     * own rule and belongs nowhere else.
     */
    fun format(ids: Set<Int>): List<String> {
        val refs = mutableListOf<String>()
        for ((surah, sections) in AyahSections.bySurah(ids).toSortedMap()) {
            val whole = sections.size == 1 &&
                sections[0].from == 1 &&
                sections[0].to == QuranConstants.VERSE_COUNTS[surah - 1]
            if (whole) {
                refs += surah.toString()
                continue
            }
            sections.forEach { refs += range(surah, it.from, it.to) }
        }
        return refs
    }

    private fun range(surah: Int, from: Int, to: Int): String =
        if (from == to) "$surah:$from" else "$surah:$from-$to"

    /** Arabic and Persian digits, commas and dashes as the grammar's own; invisible marks and vowel signs dropped. */
    internal fun plain(input: String): String = buildString(input.length) {
        for (c in input) when (c) {
            in '\u200B'..'\u200F', in '\u202A'..'\u202E', in '\u2060'..'\u2069', '\uFEFF', '\u061C', '\u0640',
            in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED' -> Unit
            in '\u0660'..'\u0669', in '\u06F0'..'\u06F9' -> append('0' + (c.code and 15))
            '،' -> append(',')
            '؛' -> append(';')
            '۔' -> append('.')
            in '\u2010'..'\u2015', '\u2212' -> append('-')
            else -> append(c)
        }
    }

    /** Splits on separators and strips JSON punctuation, so a pasted LLM reply parses as-is. */
    private fun tokenize(input: String): List<String> =
        input.split(',', '\n', '\r', ';', '[', ']', '{', '}')
            .map { it.trim().trim('"', '\'', '.', '·') .trim() }
            .filter { it.isNotEmpty() }
            // Drop the JSON scaffolding around the ayah list itself.
            .filterNot { it.startsWith("\"") || it.contains(':') && it.substringBefore(':').trim()
                .let { key -> key.equals("format", true) || key.equals("version", true) ||
                    key.equals("count", true) || key.equals("exportedAt", true) ||
                    key.equals("ayahs", true) || key.equals("learnedAyahs", true) } }

    private fun parseToken(token: String, into: MutableSet<Int>): Boolean {
        NUMERIC_AYAH.matchEntire(token)?.let { m ->
            val (s, from, to) = m.destructured
            return addRange(s.toInt(), from.toInt(), (to.ifEmpty { from }).toInt(), into)
        }
        SURAH_RANGE.matchEntire(token)?.let { m ->
            val (from, to) = m.destructured
            var any = false
            for (surah in from.toInt()..to.toInt()) any = addWholeSurah(surah, into) || any
            return any
        }
        WHOLE_SURAH.matchEntire(token)?.let { m ->
            return addWholeSurah(m.groupValues[1].toInt(), into)
        }
        NAMED.matchEntire(token)?.let { m ->
            val surah = surahByName(m.groupValues[1]) ?: return false
            val from = m.groupValues[2]
            val to = m.groupValues[3]
            return if (from.isEmpty()) {
                addWholeSurah(surah, into)
            } else {
                addRange(surah, from.toInt(), (to.ifEmpty { from }).toInt(), into)
            }
        }
        NAMED_ARABIC.matchEntire(token)?.let { m ->
            // The whole name only: part of one could mark another surah.
            val surah = arabicNames[normaliseArabic(m.groupValues[1])] ?: return false
            val (_, from, to) = m.destructured
            return if (from.isEmpty()) addWholeSurah(surah, into) else addRange(surah, from.toInt(), (to.ifEmpty { from }).toInt(), into)
        }
        return false
    }

    private fun addWholeSurah(surah: Int, into: MutableSet<Int>): Boolean {
        if (surah !in 1..114) return false
        return addRange(surah, 1, QuranConstants.VERSE_COUNTS[surah - 1], into)
    }

    /** Clamps to the surah's real length so "36:1-999" adds Ya-Sin rather than failing. */
    private fun addRange(surah: Int, from: Int, to: Int, into: MutableSet<Int>): Boolean {
        if (surah !in 1..114) return false
        val last = QuranConstants.VERSE_COUNTS[surah - 1]
        val lo = minOf(from, to).coerceAtLeast(1)
        val hi = maxOf(from, to).coerceAtMost(last)
        if (lo > last) return false
        for (ayah in lo..hi) into += AyahMapping.surahAyahToGlobal(surah, ayah)
        return true
    }

    private fun surahByName(raw: String): Int? {
        val needle = normalise(raw)
        if (needle.isEmpty()) return null
        val exact = (1..114).firstOrNull { normalise(SurahNames.latin(it)) == needle }
        if (exact != null) return exact
        val matches = (1..114).filter { normalise(SurahNames.latin(it)).contains(needle) }
        return matches.singleOrNull()
    }

    /** "Al-Baqarah" / "al baqarah" / "Baqarah" all reduce to the same key. */
    private fun normalise(name: String): String =
        name.lowercase()
            .replace(Regex("[^a-z]"), "")
            .removePrefix("al")
            .removePrefix("as")
            .removePrefix("ash")
            .removePrefix("an")
            .removePrefix("ar")
            .removePrefix("at")
            .removePrefix("az")

    /** One spelling for the ways Arabic and Urdu keyboards write a name: "سورۃ البقرہ", "البقرة" and "بقرة" are one key. */
    internal fun normaliseArabic(name: String): String =
        arabicLetters(name).removePrefix("سوره").replace(Regex("^ال(?=..)"), "")

    /** The same letters, with the words for "surah" and "the" still in front. */
    internal fun arabicLetters(name: String): String =
        name.replace(Regex("[أإآٱ]"), "ا")
            .replace(Regex("[ىیئ]"), "ي")
            .replace("ؤ", "و")
            .replace("ک", "ك")
            .replace(Regex("[ةہۂۃھۀە]"), "ه")
            .replace(Regex("[ء\\s]"), "")

    /** By every name: the other names some surahs go by, too. */
    private val arabicNames: Map<String, Int> by lazy {
        val others = mapOf(
            "بني إسرائيل" to 17, "ياسين" to 36, "يسين" to 36, "المؤمن" to 40, "حم السجدة" to 41,
            "الدهر" to 76, "الانشراح" to 94, "ألم نشرح" to 94, "الزلزال" to 99, "اللهب" to 111,
        )
        others.mapKeys { normaliseArabic(it.key) } + (1..114).associateBy { normaliseArabic(SurahNames.arabic(it)) }
    }

    private val NUMERIC_AYAH = Regex("""(\d{1,3})\s*:\s*(\d{1,3})(?:\s*-\s*(\d{1,3}))?""")
    private val SURAH_RANGE = Regex("""(\d{1,3})\s*-\s*(\d{1,3})""")
    private val WHOLE_SURAH = Regex("""(\d{1,3})""")
    private val NAMED_ARABIC = Regex(
        """([\u0621-\u06D3][\u0621-\u06D3 ]*?)\s*(?:(\d{1,3})(?:\s*-\s*(\d{1,3}))?)?""",
    )
    private val NAMED = Regex(
        """([A-Za-z][A-Za-z\-' ]*?)\s*(?:(\d{1,3})(?:\s*-\s*(\d{1,3}))?)?""",
    )
}
