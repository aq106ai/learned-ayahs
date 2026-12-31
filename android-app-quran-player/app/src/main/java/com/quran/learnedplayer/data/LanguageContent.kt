package com.quran.learnedplayer.data

import android.content.Context
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.i18n.UiStrings

/** What was shown under the Arabic before an app language that has no translation hid it. */
data class HiddenContent(val words: Boolean, val ayah: Boolean)

/**
 * The translation and the word meanings follow the app's language, so that nobody has to change them in Settings as
 * well. They do when the language has changed since they last did, or is chosen again. Someone from before this keeps
 * what they had until then, and an edition chosen in Settings stays until the language changes. Where Quran.com has
 * neither (Arabic), both are hidden rather than shown in English, and what was hidden comes back with the next
 * language. The web's is `core/contentLanguage.js`; change both.
 */
object LanguageContent {
    /** Whether they have to change for the app's language now, at the app's start: the phone's own can have changed. */
    fun isBehind(language: String): Boolean {
        val last = PlayerSettings.contentLanguage
        if (last != null) return last != language
        if (PlayerSettings.freshInstall && language != "en") return true
        PlayerSettings.contentLanguage = language // English is what a new install has, and an older one keeps its own
        return false
    }

    fun follow(catalog: ContentCatalog, language: String) {
        val edition = catalog.translationsIn(language).firstOrNull()
        val words = catalog.wordMeanings.any { it.id == language }
        if (edition == null && !words) {
            if (PlayerSettings.hiddenContent == null) {
                PlayerSettings.hiddenContent = HiddenContent(PlayerSettings.showWordTranslations, PlayerSettings.showAyahTranslation)
            }
            PlayerSettings.showWordTranslations = false
            PlayerSettings.showAyahTranslation = false
        } else {
            // Another edition in the same language is a choice, and stays.
            if (edition != null && catalog.translation(PlayerSettings.translationEdition).language != language) {
                PlayerSettings.translationEdition = edition.id
            }
            if (words) PlayerSettings.wordMeaningLanguage = language
            PlayerSettings.hiddenContent?.let {
                if (it.words) PlayerSettings.showWordTranslations = true
                if (it.ayah) PlayerSettings.showAyahTranslation = true
                PlayerSettings.hiddenContent = null
            }
        }
        PlayerSettings.contentLanguage = language
    }

    /** At the app's start. */
    fun catchUp(context: Context) {
        if (isBehind(UiStrings.current)) follow(ContentCatalog.get(context), UiStrings.current)
    }

    /** Hidden for an app language that has none: nothing brings them up in another one unasked. */
    val isHidden: Boolean get() = PlayerSettings.hiddenContent != null
}
