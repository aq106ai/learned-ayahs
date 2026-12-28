package com.quran.learnedplayer.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Ayah recitations, kept under `filesDir/audio/<reciter folder>/`.
 *
 * An ayah's folder comes from the ayah ([AyahTrack.reciterFolder]), never from the reciter chosen at the
 * moment: a list outlives a change of reciter, and its files would land under the new name for good, since a
 * file that is there is never fetched again.
 */
class AudioDownloader(private val context: Context) {
    private val allAudio: File get() = File(context.filesDir, "audio")

    /** The chosen reciter's folder, for the intro clips only: they are the same recording for everyone. */
    private val audioRoot: File
        get() = File(allAudio, QuranConstants.RECITER_FOLDER)

    private fun folderOf(track: AyahTrack): File = File(allAudio, track.reciterFolder)

    fun localFileFor(track: AyahTrack): File = File(folderOf(track), track.filename)

    fun localAudhuFile(): File = File(audioRoot, QuranConstants.AUDHU_FILENAME)

    fun localBismillahFile(): File = File(audioRoot, QuranConstants.BISMILLAH_FILENAME)

    fun hasCachedAudhu(): Boolean {
        val file = localAudhuFile()
        return file.exists() && file.length() > 0L
    }

    fun hasCachedBismillah(): Boolean {
        val file = localBismillahFile()
        return file.exists() && file.length() > 0L
    }

    suspend fun cacheAudhuBillah(): Boolean = withContext(Dispatchers.IO) {
        cacheIntroFile(QuranConstants.AUDHU_URL, localAudhuFile())
    }

    suspend fun cacheBismillah(): Boolean = withContext(Dispatchers.IO) {
        cacheIntroFile(QuranConstants.BISMILLAH_URL, localBismillahFile())
    }

    suspend fun cacheIntroClips(): Pair<Boolean, Boolean> = withContext(Dispatchers.IO) {
        cacheAudhuBillah() to cacheBismillah()
    }

    private fun cacheIntroFile(url: String, dest: File): Boolean {
        if (dest.exists() && dest.length() > 0L) return true
        audioRoot.mkdirs()
        return downloadFile(url, dest)
    }

    suspend fun attachLocalPaths(tracks: List<AyahTrack>): List<AyahTrack> =
        withContext(Dispatchers.IO) {
            attachLocalPathsSync(tracks)
        }

    /**
     * Maps tracks to their cached files if present. Uses a single directory listing rather than
     * a per-track exists()/length() stat pair — for a full surah (up to 286 tracks) that's up to
     * 572 blocking syscalls, which stalled playback when this ran on the service's main thread.
     */
    fun attachLocalPathsSync(tracks: List<AyahTrack>): List<AyahTrack> {
        // One folder, but for a list made while the reciter was being changed.
        val cached = tracks.map { it.reciterFolder }.distinct().associateWith { folder ->
            File(allAudio, folder).listFiles()?.associateBy { it.name } ?: emptyMap()
        }
        return tracks.map { track ->
            val local = cached[track.reciterFolder]?.get(track.filename)
            if (local != null && local.length() > 0L) {
                track.withLocalPath(local.absolutePath)
            } else {
                track
            }
        }
    }

    suspend fun downloadTo(track: AyahTrack, dest: File): Boolean = withContext(Dispatchers.IO) {
        downloadFile(track.remoteUrl, dest)
    }

    /** Every reciter's folder. The word clips' (WordAudioDownloader) is beside them and is not one. */
    private fun reciterFolders(): List<File> =
        allAudio.listFiles()?.filter { it.isDirectory && it.name != "wbw" } ?: emptyList()

    /** Blocking. What [removeSaved] would free. */
    fun savedBytes(): Long = reciterFolders().sumOf { folder -> folder.listFiles()?.sumOf { it.length() } ?: 0L }

    /** Blocking. Removes the saved ayahs and intro clips of every reciter. */
    fun removeSaved() = reciterFolders().forEach { it.deleteRecursively() }

    private fun downloadFile(url: String, dest: File): Boolean = AtomicDownload.toFile(url, dest)
}
