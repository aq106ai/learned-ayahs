package com.quran.learnedplayer.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The app's own portable format for backing up / syncing a learned selection:
 *
 * ```json
 * { "format": "learned-ayahs", "version": 1, "exportedAt": "2026-07-17T06:00:00Z",
 *   "count": 1842, "ayahs": ["1", "2:255", "36:1-83"] }
 * ```
 *
 * References rather than raw ids so the file stays readable, hand-editable, and writable by an
 * LLM. Parsing is deliberately lenient — anything [AyahRef] understands is accepted, including a
 * bare list of ids or refs — because these files are meant to be typed and pasted by people.
 *
 * Pins come with it as `"pins": [{ "ayah": "2:255", "name": "Morning" }]`, and their ayahs once more as `"bookmarks"`,
 * which is all that a web app from before the pins knows of them, and all that its files have.
 */
object LearnedAyahsExport {

    const val FORMAT = "learned-ayahs"
    const val VERSION = 1

    fun export(ids: Set<Int>, now: Date = Date(), pins: List<Pin> = emptyList()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(now)
        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAt", stamp)
            put("count", ids.size)
            put("ayahs", JSONArray(AyahRef.format(ids)))
            if (pins.isNotEmpty()) {
                put("bookmarks", JSONArray(AyahRef.format(pins.map { it.ayah }.toSet())))
                val named = pins.map { pin ->
                    val (surah, ayah) = AyahMapping.globalToSurahAyah(pin.ayah)
                    JSONObject().put("ayah", "$surah:$ayah").apply { if (pin.name.isNotEmpty()) put("name", pin.name) }
                }
                put("pins", JSONArray(named))
            }
        }.toString(2)
    }

    /** Suggested filename for the SAF create-document picker. */
    fun suggestedFileName(now: Date = Date()): String =
        "LearnedAyahs-" +
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now) +
            ".json"

    fun parse(text: String): AyahRefResult {
        // Structured file first: read the ayah/id array out of the JSON object.
        runCatching { JSONObject(text) }.getOrNull()?.let { json ->
            arrayOf("ayahs", "learnedAyahs").forEach { key ->
                json.optJSONArray(key)?.let { return fromArray(it) }
            }
        }
        // A bare array of refs or ids.
        runCatching { JSONArray(text) }.getOrNull()?.let { return fromArray(it) }
        // Otherwise treat the whole thing as free text — covers a pasted LLM reply or a
        // hand-typed list, and AyahRef already strips JSON punctuation.
        return AyahRef.parse(text)
    }

    /** The pins of a file, ayah and name, and one for each bookmark that has none. */
    fun parsePins(text: String): List<Pair<Int, String>> {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val named = json.optJSONArray("pins") ?: JSONArray()
        val pins = (0 until named.length()).mapNotNull { i ->
            val pin = named.optJSONObject(i) ?: return@mapNotNull null
            val ayah = fromArray(JSONArray(listOf(pin.opt("ayah")))).ids.singleOrNull() ?: return@mapNotNull null
            ayah to Pin.cleanName(pin.opt("name") as? String ?: "")
        }
        val bookmarks = json.optJSONArray("bookmarks")?.let { fromArray(it).ids }.orEmpty()
        return pins + (bookmarks - pins.map { it.first }.toSet()).map { it to "" }
    }

    private fun fromArray(array: JSONArray): AyahRefResult {
        val ids = sortedSetOf<Int>()
        val unparsed = mutableListOf<String>()
        for (i in 0 until array.length()) {
            when (val value = array.opt(i)) {
                is Int -> if (value in 1..TOTAL_AYAHS) ids += value else unparsed += value.toString()
                is String -> {
                    val parsed = AyahRef.parse(value)
                    ids += parsed.ids
                    unparsed += parsed.unparsed
                }
                else -> value?.let { unparsed += it.toString() }
            }
        }
        return AyahRefResult(ids, unparsed)
    }

    private const val TOTAL_AYAHS = 6236
}
