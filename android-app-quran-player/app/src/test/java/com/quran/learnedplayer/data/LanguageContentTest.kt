package com.quran.learnedplayer.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.TapChoice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The translation and word meanings that go with the app's language; the same cases as contentLanguage.test.js. */
@RunWith(RobolectricTestRunner::class)
class LanguageContentTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val catalog get() = ContentCatalog.get(context)
    private fun prefs() = context.getSharedPreferences("player_settings", Context.MODE_PRIVATE)
    private val shown get() = PlayerSettings.showWordTranslations to PlayerSettings.showAyahTranslation

    @Before
    fun newInstall() {
        prefs().edit().clear().commit()
        PlayerSettings.init(context)
    }

    @After
    fun putBack() = newInstall()

    @Test
    fun each_language_brings_its_own_and_another_edition_in_it_stays() {
        LanguageContent.follow(catalog, "ur")
        assertEquals("qc-234", PlayerSettings.translationEdition)
        assertEquals("ur", PlayerSettings.wordMeaningLanguage)
        PlayerSettings.translationEdition = "qc-54"
        LanguageContent.follow(catalog, "ur")
        assertEquals("qc-54", PlayerSettings.translationEdition)
        LanguageContent.follow(catalog, "id")
        assertEquals("qc-33" to "id", PlayerSettings.translationEdition to PlayerSettings.wordMeaningLanguage)
        LanguageContent.follow(catalog, "en")
        assertEquals("en-saheeh" to "en", PlayerSettings.translationEdition to PlayerSettings.wordMeaningLanguage)
        assertEquals(true to false, shown)
    }

    @Test
    fun arabic_hides_both_and_the_next_language_shows_what_was_shown_before() {
        PlayerSettings.showWordTranslations = false
        PlayerSettings.showAyahTranslation = true
        LanguageContent.follow(catalog, "ar")
        assertEquals(false to false, shown)
        assertTrue(LanguageContent.isHidden)
        LanguageContent.follow(catalog, "ar")
        LanguageContent.follow(catalog, "ur")
        assertEquals(false to true, shown)
        assertFalse(LanguageContent.isHidden)
    }

    @Test
    fun someone_new_gets_the_phones_language_and_an_update_changes_nothing() {
        assertFalse(LanguageContent.isBehind("en"))
        newInstall()
        assertTrue(LanguageContent.isBehind("ur"))
        LanguageContent.follow(catalog, "ur")
        assertFalse(LanguageContent.isBehind("ur"))
        assertTrue("the phone has another language now", LanguageContent.isBehind("id"))

        prefs().edit().clear().putBoolean("seen_intro", true).commit()
        PlayerSettings.init(context)
        assertFalse("from before this", LanguageContent.isBehind("ur"))
        assertEquals("en-saheeh" to "en", PlayerSettings.translationEdition to PlayerSettings.wordMeaningLanguage)
    }

    @Test
    fun a_tap_has_three_answers_whatever_was_saved_before_there_were_three() {
        assertEquals(TapChoice.OPTIONS, PlayerSettings.tapChoice)
        for ((advance, asks, wanted) in listOf(
            Triple(true, false, TapChoice.NEXT), Triple(false, false, TapChoice.NOTHING), Triple(false, true, TapChoice.NOTHING),
        )) {
            prefs().edit().putBoolean("tap_to_advance", advance).putBoolean("tap_asks", asks).commit()
            PlayerSettings.init(context)
            assertEquals(wanted, PlayerSettings.tapChoice)
        }
        for (choice in listOf(TapChoice.OPTIONS, TapChoice.NEXT, TapChoice.NOTHING, TapChoice.OPTIONS)) {
            PlayerSettings.tapChoice = choice
            PlayerSettings.init(context)
            assertEquals(choice, PlayerSettings.tapChoice)
        }
    }
}
