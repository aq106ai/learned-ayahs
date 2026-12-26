package com.quran.learnedplayer.recite

import android.content.Context
import com.quran.learnedplayer.data.QuranConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** [word] counts from 0; [kind] is a [Reason]; [times]: in how many recitations. */
data class Mistake(val id: Int, val word: Int, val kind: String, val times: Int = 1)

/**
 * Words to look at again, newest first. On this phone only: a file in `noBackupFilesDir`, because
 * every SharedPreferences file goes into Android's cloud backup (res/xml/backup_rules.xml). It is
 * in no export either. A second such list ([checksOf]) holds the words that were not clear, so that a
 * doubt is never counted as a mistake.
 */
class MistakesStore(private val file: File) {
    private val _list = MutableStateFlow(read())
    val list: StateFlow<List<Mistake>> = _list.asStateFlow()

    fun note(id: Int, word: Int, kind: String, again: Boolean = false) {
        val had = _list.value.find { it.id == id && it.word == word }?.times ?: 0
        val times = if (again && had > 0) had else had + 1
        save(listOf(Mistake(id, word, kind, times)) + _list.value.filterNot { it.id == id && it.word == word })
    }

    fun remove(id: Int, word: Int) = save(_list.value.filterNot { it.id == id && it.word == word })

    fun clear() = save(emptyList())

    private fun save(list: List<Mistake>) {
        _list.value = list.take(MAX)
        runCatching {
            if (list.isEmpty()) {
                file.delete()
                return
            }
            file.parentFile?.mkdirs()
            val json = JSONArray()
            _list.value.forEach { json.put(JSONObject().put("id", it.id).put("word", it.word).put("kind", it.kind).put("times", it.times)) }
            val part = File(file.path + ".part")
            part.writeText(json.toString())
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun read(): List<Mistake> = runCatching {
        val json = JSONArray(file.readText())
        List(json.length()) { json.getJSONObject(it) }
            .map { Mistake(it.getInt("id"), it.getInt("word"), it.getString("kind"), it.optInt("times", 1).coerceAtLeast(1)) }
            .filter { it.id in 1..QuranConstants.VERSE_COUNTS.sum() && it.word >= 0 }
            .distinctBy { it.id to it.word }
            .take(MAX)
    }.getOrDefault(emptyList())

    companion object {
        const val MAX = 200

        fun file(context: Context) = File(context.noBackupFilesDir, "recite/mistakes.json")

        fun checksFile(context: Context) = File(context.noBackupFilesDir, "recite/checks.json")

        @Volatile private var shared: MistakesStore? = null
        @Volatile private var sharedChecks: MistakesStore? = null

        fun of(context: Context): MistakesStore =
            shared ?: synchronized(this) { shared ?: MistakesStore(file(context)).also { shared = it } }

        /** Words that were not clear. They may be fine. */
        fun checksOf(context: Context): MistakesStore =
            sharedChecks ?: synchronized(this) { sharedChecks ?: MistakesStore(checksFile(context)).also { sharedChecks = it } }
    }
}
