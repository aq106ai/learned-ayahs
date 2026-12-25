package com.quran.learnedplayer.recite

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.QueueBuilder
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.i18n.tx
import kotlinx.coroutines.launch

/** Keeps a recitation across a rotation; the player's screen ends it when the player is left. */
class ReciteViewModel(app: Application) : AndroidViewModel(app) {
    lateinit var controller: ReciteController
        private set

    init {
        val clips = PlayerClips(app) { own ->
            controller.notices.trySend(if (own) tx("That recording could not be played.") else tx("That word's audio could not be loaded."))
        }
        controller = ReciteController(partsForTest?.invoke(app) ?: phoneParts(app, clips), viewModelScope)
        viewModelScope.launch {
            // What is true now, not what was emitted: a move made by the recitation is already in it.
            PlayerStateHolder.uiState.collect {
                val now = PlayerStateHolder.uiState.value
                controller.playerChanged(now.currentTrack?.globalId, now.isPlaying)
            }
        }
    }

    override fun onCleared() = controller.leave()

    companion object {
        /** A test's engine and microphone, set before the player opens. */
        @VisibleForTesting
        var partsForTest: ((Application) -> ReciteParts)? = null

        private fun phoneParts(app: Application, clips: ReciteClips): ReciteParts {
            val model = ReciteModel.of(app)
            return ReciteParts(
                player = AppPlayer(app),
                mistakes = MistakesStore.of(app),
                checks = MistakesStore.checksOf(app),
                clips = clips,
                microphone = PhoneMicrophone(app),
                newEngine = { WebReciteEngine(app, model) },
                supported = { ReciteEngineHost.missing(app) == null },
                online = { online(app) },
                modelIsHere = { model.isHere },
                download = model::download,
            )
        }

        private fun online(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }
}

/** The app's own player, moved without ever sounding. */
class AppPlayer(context: Context) : RecitePlayer {
    private val quran = QuranDataRepository(context)

    override val following: AyahTrack?
        get() {
            val state = PlayerStateHolder.uiState.value
            state.tracks.getOrNull(state.currentIndex + 1)?.let { return it }
            if (state.mode != PlaybackMode.FULL_SURAH || state.repeatMode == RepeatMode.SURAH) return null
            val surah = state.currentTrack?.surah ?: return null
            val next = QueueBuilder.nextSurahAll(surah)
            return if (next > surah) QueueBuilder.surahAllAyahs(next).first() else null
        }

    override val isPlaying get() = PlayerStateHolder.uiState.value.isPlaying

    override fun words(surah: Int, ayah: Int) = quran.wordsForSync(surah, ayah).filter { !it.isEnd }.map { it.text }

    override fun moveTo(track: AyahTrack) = PlayerStateHolder.moveTo(track)

    override fun pause() {
        if (PlayerStateHolder.isServiceReady()) PlayerStateHolder.pause()
    }
}
