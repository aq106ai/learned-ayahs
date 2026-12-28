package com.quran.learnedplayer.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerSettingsThemeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun prefs() = context.getSharedPreferences("player_settings", Context.MODE_PRIVATE)

    @Test fun aNewInstallStartsInLightAndStaysLight() {
        prefs().edit().clear().commit()
        PlayerSettings.init(context)
        assertEquals(AppTheme.LIGHT, PlayerSettings.appTheme)
        // The first visit saves other settings without picking a theme; the next launch keeps Light.
        PlayerSettings.seenIntro = true
        PlayerSettings.lastGlobalId = 262
        PlayerSettings.init(context)
        assertEquals(AppTheme.LIGHT, PlayerSettings.appTheme)
        assertEquals("LIGHT", prefs().getString("app_theme", null))
    }

    @Test fun anInstallFromBeforeThatNeverChoseKeepsDark() {
        // Dark was the default and was saved only when picked: other settings, no theme.
        prefs().edit().clear().putBoolean("seen_intro", true).putInt("last_global_id", 262).commit()
        PlayerSettings.init(context)
        assertEquals(AppTheme.DARK, PlayerSettings.appTheme)
        assertEquals("DARK", prefs().getString("app_theme", null))
        PlayerSettings.init(context)
        assertEquals(AppTheme.DARK, PlayerSettings.appTheme)
    }

    @Test fun aSavedChoiceIsKept() {
        for (theme in AppTheme.entries) {
            prefs().edit().clear().putBoolean("seen_intro", true).putString("app_theme", theme.name).commit()
            PlayerSettings.init(context)
            assertEquals(theme, PlayerSettings.appTheme)
        }
    }
}
