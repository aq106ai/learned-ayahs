package com.quran.learnedplayer.data

import android.content.Context
import android.content.SharedPreferences
import com.quran.learnedplayer.ui.i18n.tx
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.security.SecureRandom

/**
 * A place in the Qur'an that the user marks, names and moves. It has an [id] of its own, so that two can be on one
 * ayah, and so that a new name and a move made on two devices could both hold. [name] is empty until it is given
 * one: it then shows its ayah, and follows it.
 */
data class Pin(val id: String, val ayah: Int, val name: String = "", val made: Long = 0) {
    /** "Al-Mulk · Ayah 12". */
    val place: String get() = placeOf(ayah)
    val label: String get() = name.ifEmpty { place }

    companion object {
        const val MAX_NAME = 40

        fun placeOf(globalId: Int): String {
            val (surah, ayah) = AyahMapping.globalToSurahAyah(globalId)
            return "${SurahNames.name(surah)} · ${tx("Ayah {0}", ayah)}"
        }

        /** A name as it is kept: one line, no spaces around it, not longer than [MAX_NAME] characters. */
        fun cleanName(name: String): String {
            val line = name.replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim()
            if (line.codePointCount(0, line.length) <= MAX_NAME) return line
            return line.substring(0, line.offsetByCodePoints(0, MAX_NAME)).trim()
        }
    }
}

/**
 * The user's pins, on this phone. Independent of [LearnedAyahsStore]: a pinned ayah doesn't have to be learned.
 * They took the place of bookmarks, a list of ayahs, which become pins the first time ([readPersisted]).
 *
 * Kept as the web app keeps and sends them (`static/js/core/pins.js`), a bookmark's id ("b255") included, so that
 * an account could one day hold those of both: `{"p3k9x0ab": {"ayah": 262, "name": "Morning", "made": 1767040000000}}`.
 */
object PinsStore {
    private const val PREFS = "bookmarks"
    private const val KEY_PINS = "pins"
    private const val KEY_BOOKMARKS = "bookmark_global_ids"
    private const val LETTERS = "0123456789abcdefghijklmnopqrstuvwxyz"

    private val VALID_AYAHS = 1..LearnedAyahsStore.TOTAL_AYAHS
    private val VALID_ID = Regex("[bp][0-9a-z-]{1,23}")
    private val random = SecureRandom()

    private var prefs: SharedPreferences? = null

    private val _pins = MutableStateFlow<List<Pin>>(emptyList())

    /** In the order they are listed: that of the Qur'an, and on one ayah the older first. */
    val pins: StateFlow<List<Pin>> = _pins.asStateFlow()

    /** Call once from Application.onCreate. */
    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _pins.value = sorted(readPersisted())
    }

    fun find(id: String): Pin? = _pins.value.firstOrNull { it.id == id }

    fun at(ayah: Int): List<Pin> = _pins.value.filter { it.ayah == ayah }

    fun add(ayah: Int, name: String = ""): Pin {
        val pin = Pin(newId(), ayah, Pin.cleanName(name), System.currentTimeMillis())
        put(pin)
        return pin
    }

    /** Adds [pin], or puts it in the place of the one with its id: a new name, a move, or an Undo. */
    fun put(pin: Pin) {
        if (pin.ayah in VALID_AYAHS) set(_pins.value.filter { it.id != pin.id } + pin.copy(name = Pin.cleanName(pin.name)))
    }

    fun remove(id: String) = set(_pins.value.filter { it.id != id })

    /** [moved] goes to the ayah of [new], which was only just put there and gives way to it. */
    fun moveInstead(new: Pin, moved: Pin) = set(_pins.value.filter { it.id != new.id && it.id != moved.id } + moved.copy(ayah = new.ayah))

    /** Pins from a file: ayah and name. Adds, never moves; what is there already is not added again. */
    fun addAll(list: List<Pair<Int, String>>) {
        val all = _pins.value.toMutableList()
        for ((ayah, given) in list) {
            val name = Pin.cleanName(given)
            val here = all.filter { it.ayah == ayah }
            if (ayah !in VALID_AYAHS || (if (name.isEmpty()) here.isNotEmpty() else here.any { it.name == name })) continue
            all += Pin(newId(), ayah, name, System.currentTimeMillis())
        }
        if (all.size > _pins.value.size) set(all)
    }

    fun clear() = set(emptyList())

    private fun newId() = "p" + String(CharArray(10) { LETTERS[random.nextInt(LETTERS.length)] })

    private fun sorted(pins: List<Pin>) = pins.sortedWith(compareBy(Pin::ayah, Pin::made, Pin::id))

    private fun set(pins: List<Pin>) {
        _pins.value = sorted(pins)
        val json = JSONObject()
        for (pin in _pins.value) json.put(pin.id, JSONObject().put("ayah", pin.ayah).put("name", pin.name).put("made", pin.made))
        prefs?.edit()?.putString(KEY_PINS, json.toString())?.remove(KEY_BOOKMARKS)?.apply()
    }

    private fun readPersisted(): List<Pin> {
        val raw = prefs?.getString(KEY_PINS, null)
        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() }
        val pins = json?.keys()?.asSequence()?.mapNotNull { id ->
            val pin = json.optJSONObject(id) ?: return@mapNotNull null
            Pin(id, pin.optInt("ayah"), Pin.cleanName(pin.optString("name")), pin.optLong("made").coerceAtLeast(0))
                .takeIf { it.ayah in VALID_AYAHS && VALID_ID.matches(id) }
        }?.toList().orEmpty()
        // Bookmarks of a version before the pins. The key is gone with the first change made here.
        val bookmarks = prefs?.getString(KEY_BOOKMARKS, null).orEmpty().split(",")
            .mapNotNull { it.trim().toIntOrNull() }.filter { it in VALID_AYAHS }.distinct()
        return if (raw != null) pins else bookmarks.map { Pin("b$it", it) }
    }
}
