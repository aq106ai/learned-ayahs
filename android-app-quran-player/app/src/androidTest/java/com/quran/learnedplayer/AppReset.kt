package com.quran.learnedplayer

import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.service.PlayerStateHolder

/**
 * Puts the app back to a fresh install's state, with the given ayahs marked. The stores and
 * [PlayerSettings] are process-wide singletons, so this must run before MainActivity launches —
 * [BaseAppTest] does it from a rule, and tests that launch the app themselves call it first.
 */
internal object AppReset {

    fun reset(seed: Set<Int>) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // MainActivity shows a plain-View crash report instead of the UI whenever this
        // file exists, so one left behind — by an earlier crash or an earlier session,
        // since installs preserve app data — makes every later test fail with the
        // baffling "No compose hierarchies found in the app".
        java.io.File(context.filesDir, LearnedAyahsApp.CRASH_LOG).delete()
        PlayerSettings.init(context)
        LearnedAyahsStore.init(context)
        LearnedAyahsStore.clear()
        PlayerSettings.playbackMode = PlaybackMode.DEFAULT
        PlayerSettings.repeatMode = RepeatMode.DEFAULT
        PlayerSettings.revisionDelaySeconds = 0
        PlayerSettings.reciter = Reciter.DEFAULT
        PlayerSettings.showWordTranslations = true
        PlayerSettings.swipeToNavigate = true
        PlayerSettings.tapToAdvance = true
        PlayerSettings.tapAsks = false // a tap moves on; FirstStepsFlowTest asks
        PlayerSettings.recite = true
        PlayerSettings.microphoneRefused = false
        com.quran.learnedplayer.recite.MistakesStore.of(context).clear()
        com.quran.learnedplayer.recite.MistakesStore.checksOf(context).clear()
        com.quran.learnedplayer.recite.ReciteViewModel.partsForTest = null
        // Dark, not AppTheme.DEFAULT: the layout checks, store screenshots and videos were made in Dark,
        // and a test that wants Light sets it.
        PlayerSettings.appTheme = com.quran.learnedplayer.data.AppTheme.DARK
        PlayerSettings.ayahOverflowMode = com.quran.learnedplayer.player.AyahOverflowMode.DEFAULT
        PlayerSettings.wordReciter = com.quran.learnedplayer.data.WordReciter.DEFAULT
        PlayerSettings.seekInsideAyahAudio = false
        PlayerSettings.useWordClips = false
        PlayerSettings.wordView = false
        PlayerSettings.repeatWord = false
        PlayerSettings.playerBackground = com.quran.learnedplayer.video.PlayerBackgrounds.PLAIN
        PlayerSettings.showAyahTranslation = false
        PlayerSettings.translationEdition = PlayerSettings.DEFAULT_TRANSLATION_EDITION
        PlayerSettings.wordMeaningLanguage = PlayerSettings.DEFAULT_WORD_MEANING_LANGUAGE
        PlayerSettings.contentLanguage = "en"
        PlayerSettings.hiddenContent = null
        PlayerSettings.tafsirEdition = ""
        // The welcome guide would sit over every screen these tests drive; WelcomeGuideTest asks for it.
        PlayerSettings.seenIntro = true
        PlayerSettings.guideOpen.value = false // a test can end with it open, and the process goes on
        // So would its tips take room in the player; FirstStepsFlowTest, StartTipTest and WelcomeGuideTest ask for them.
        PlayerSettings.seenStartTip = true
        PlayerSettings.seenReciteTip = true
        PlayerSettings.seenSwipeTip = true
        PlayerSettings.lastGlobalId = 0
        LearnedAyahsStore.addAll(seed)
        PinsStore.init(context)
        PinsStore.clear()
        PlaylistStore.latest = null
        PlayerStateHolder.resetState()
        stopPlaybackService(context)
    }

    /**
     * The playback service outlives the activity, so one left running by the previous test still
     * holds that test's queue and position. A Next sent to it steps from there, not from the
     * position this reset just wrote: PlayerDefaultScreenTest saw two taps go from Ayah 2 to
     * Ayah 4. Stop it, as a fresh launch would find it; if it won't go in time, at least make
     * it load again rather than carry on.
     */
    private fun stopPlaybackService(context: android.content.Context) {
        if (!PlayerStateHolder.hasService()) return
        context.stopService(android.content.Intent(context, com.quran.learnedplayer.service.PlaybackService::class.java))
        val deadline = android.os.SystemClock.uptimeMillis() + 5_000
        while (PlayerStateHolder.hasService() && android.os.SystemClock.uptimeMillis() < deadline) {
            Thread.sleep(50)
        }
        PlayerStateHolder.forgetLoadedQueue()
    }

    fun wakeAndUnlock() {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input keyevent KEYCODE_WAKEUP")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        val pfd2 = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("wm dismiss-keyguard")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd2).use { it.readBytes() }
    }
}
