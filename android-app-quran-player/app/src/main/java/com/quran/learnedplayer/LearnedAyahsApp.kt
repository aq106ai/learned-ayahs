package com.quran.learnedplayer

import android.app.Application
import android.os.Build
import com.quran.learnedplayer.data.ContentRepository
import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.i18n.localesOf
import com.quran.learnedplayer.data.LanguageContent
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.player.PlayerSettings
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class LearnedAyahsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PlayerSettings.init(this)
        LearnedAyahsStore.init(this)
        PinsStore.init(this)
        ContentRepository.init(this)
        // The interface language, before anything builds text.
        UiStrings.use(this, UiStrings.resolve(PlayerSettings.uiLanguage, localesOf(resources.configuration)))
        LanguageContent.catchUp(this)
        // Parse the bundled Qur'an text now, off the main thread: the first screen needs it, and
        // the playback service would otherwise parse ~5 MB of JSON on the main thread at a cold
        // start in Word-by-word mode.
        Thread({ QuranDataRepository(this).warmUp() }, "quran-text-warmup").start()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val version = runCatching {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(packageName, 0).versionName
                }.getOrNull() ?: "?"
                File(filesDir, CRASH_LOG).writeText(
                    buildString {
                        append("Learned Ayahs $version\n")
                        append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
                        append("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                        append("Time: ${java.time.Instant.now()}\n")
                        append("Thread: ${thread.name}\n\n")
                        append(sw.toString())
                    },
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val CRASH_LOG = "last_crash.txt"
    }
}
