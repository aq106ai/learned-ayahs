package com.quran.learnedplayer.recite

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Why listening could not start or go on. The text for each is in [ReciteTexts]. */
class ReciteFailure(val code: String, message: String = code) : IOException(message)

/**
 * The listening model: downloaded once, after the student agrees, and kept where neither cloud
 * backup nor a transfer to a new phone copies it (`noBackupFilesDir`). A file is only ever moved
 * into place complete and checked; the engine checks it again whenever it loads.
 *
 * The numbers are those of web-app/static/js/core/reciteEngine.js; `ReciteDataTest` compares them.
 */
class ReciteModel(
    private val dir: File,
    private val urls: List<String> = DOWNLOADS,
    private val bytes: Long = BYTES,
    private val sha256: String = SHA256,
    private val open: (String) -> InputStream = ::fetch,
) {
    val file = File(dir, PATH)

    val isHere: Boolean get() = file.length() == bytes

    /** Cancelling the caller stops the download. Nothing of an unfinished one is kept. */
    suspend fun download(onProgress: (loaded: Long, total: Long) -> Unit) = withContext(Dispatchers.IO) {
        if (isHere) return@withContext
        // Asked first: with no room at all, not even an empty file can be made.
        if (dir.apply { mkdirs() }.usableSpace < bytes) throw ReciteFailure("space")
        file.parentFile?.mkdirs()
        // A name of its own: one just cancelled may still be waiting for its last bytes.
        file.parentFile?.listFiles { f -> f.name.endsWith(".part") && f.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() }
        val part = try {
            File.createTempFile("model", ".part", file.parentFile)
        } catch (e: IOException) {
            throw ReciteFailure("space", e.message ?: "space")
        }
        try {
            for ((i, url) in urls.withIndex()) {
                try {
                    fetchInto(part, url, onProgress)
                    break
                } catch (e: ReciteFailure) {
                    if (e.code == "space" || i == urls.lastIndex) throw e
                }
            }
            if (!part.renameTo(file)) throw ReciteFailure("network", "could not be saved")
        } finally {
            part.delete()
        }
    }

    /** The whole model from [url], checked, or a [ReciteFailure]. */
    private suspend fun fetchInto(part: File, url: String, onProgress: (loaded: Long, total: Long) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        var loaded = 0L
        try {
            open(url).use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        loaded += n
                        if (loaded > bytes) throw ReciteFailure("integrity")
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        onProgress(loaded, bytes)
                    }
                }
            }
        } catch (e: ReciteFailure) {
            throw e
        } catch (e: IOException) {
            // Another app may have filled the phone meanwhile.
            throw ReciteFailure(if (dir.usableSpace < LEAST) "space" else "network", e.message ?: "network")
        }
        if (loaded < bytes) throw ReciteFailure("network", "ended early")
        if (digest.digest().joinToString("") { "%02x".format(it) } != sha256) throw ReciteFailure("integrity")
    }

    /** False when it was not on this phone. */
    fun remove(): Boolean = file.delete()

    companion object {
        private const val NAME = "tilawa-v3-lite-c16-l256-int8-1.onnx"

        /**
         * Our own copy (.github/workflows/recite-models.yml), then Tilawa's release of the same file. Its
         * own site drops a model once there is a newer one, so that is never asked.
         */
        val DOWNLOADS = listOf(
            "https://github.com/aq106ai/learned-ayahs/releases/download/recite-models-v3/$NAME",
            "https://github.com/yazinsai/tilawa/releases/download/models-v3/$NAME",
        )
        const val PATH = "models/tilawa-v3-lite-c16-l256-int8/1/model.onnx"
        const val BYTES = 24869045L
        const val SHA256 = "532f6195f75e4801ce4f99797de891debc5dc6bde27d9cfc4d9a8ab87409533a"
        private const val LEAST = 256 * 1024L
        val MEGABYTES = Math.round(BYTES / 1e6).toInt()

        /** Ayahs the engine's reference divides into words differently: recitation is not offered. */
        val UNAVAILABLE = setOf(2 to 181, 8 to 6, 13 to 37, 37 to 130)

        fun offers(surah: Int, ayah: Int) = (surah to ayah) !in UNAVAILABLE

        /** The directory the engine is served models from. */
        fun directory(context: Context) = File(context.noBackupFilesDir, "recite")

        fun of(context: Context) = ReciteModel(directory(context))

        private fun fetch(url: String): InputStream {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                connection.disconnect()
                throw IOException("${connection.responseCode} fetching the model")
            }
            return connection.inputStream
        }
    }
}
