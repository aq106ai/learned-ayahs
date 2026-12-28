package com.quran.learnedplayer.data

data class AyahTrack(
    val index: Int,
    val globalId: Int,
    val surah: Int,
    val ayah: Int,
    val filename: String,
    val remoteUrl: String,
    val localPath: String? = null,
) {
    val label: String get() = SurahNames.trackTitle(surah, ayah)

    /** everyayah's directory for the reciter this track was made for, who need not be the one chosen now. */
    val reciterFolder: String get() = remoteUrl.substringBeforeLast('/').substringAfterLast('/')

    fun withLocalPath(path: String): AyahTrack = copy(localPath = path)
}

data class PlaylistSnapshot(
    val sourceFileName: String,
    val tracks: List<AyahTrack>,
    val refreshedAt: Long = System.currentTimeMillis(),
)

data class DownloadProgress(
    val completed: Int,
    val total: Int,
    val currentFile: String? = null,
)
