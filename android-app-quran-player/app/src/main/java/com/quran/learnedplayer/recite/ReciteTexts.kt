package com.quran.learnedplayer.recite

import com.quran.learnedplayer.ui.i18n.tx

/** What the student is told. The same words as web-app/static/js/views/recite.js wherever both fit. */
object ReciteTexts {
    fun problem(code: String) = when (code) {
        "unsupported" -> tx("This phone's Android System WebView is too old for Recite & review. Update Android System WebView in the Play Store, then try again.")
        "denied" -> tx("Recite & review needs the microphone to hear you. Allow it, then try again.")
        "blocked" -> tx("The microphone is turned off for this app. Open the app's settings, allow the microphone, then try again.")
        "busy" -> tx("The microphone could not be opened. Another app may be using it.")
        "lost" -> tx("The microphone was disconnected.")
        "interrupted" -> tx("Listening has stopped, because a call or another app needed the sound.")
        "silenced" -> tx("Listening has stopped, because the phone turned the microphone off. Check the microphone switch in quick settings, and that no other app is using it.")
        "offline" -> tx("You are offline, and the listening model is not on this device yet. Connect to the internet to download it once.")
        "network" -> tx("The download did not finish. Check your connection, then try again.")
        "space" -> tx("There is not enough free space on this phone for the listening model.")
        "integrity" -> tx("The downloaded file was damaged, so it was not kept. Please try again.")
        "engine" -> tx("The listening model could not start on this device.")
        "idle" -> tx("Listening has stopped, because nothing was heard for a while.")
        "other" -> tx("Something was heard, but none of it was this ayah. Try again from its first word.")
        "nothing" -> tx("The ayah was not heard. Check that the right microphone is on and recite a little closer to it.")
        else -> tx("Something went wrong while listening. Please try again.")
    }

    fun label(result: WordResult) = when (result) {
        WordResult.CORRECT -> tx("Correct")
        WordResult.MISTAKE -> tx("Mistake")
        WordResult.NOT_REACHED -> tx("Not reached")
        WordResult.NOT_SURE -> tx("Not sure")
    }

    /** What was wrong with a word, for the student. */
    fun explain(mark: Mark) = when (mark.result) {
        WordResult.CORRECT -> tx("This word was heard as expected.")
        WordResult.NOT_REACHED -> tx("You had stopped before this word, or it was not heard.")
        WordResult.MISTAKE -> mistake(mark.reason, mark.own != null)
        WordResult.NOT_SURE -> when (mark.reason) {
            Reason.OPENING -> tx("The first word was not heard. You may have skipped it, or said it just as listening began.")
            Reason.LAST, Reason.ENDING -> tx("This was the last thing heard, and it was not clear enough to judge.")
            Reason.PARTLY -> tx("Some of this word sounded different, but not enough to call it a mistake.")
            Reason.MISSED -> tx("This word was hardly heard, or not at all.") + if (mark.own != null) aroundIt() else ""
            else -> tx("This word was not heard clearly enough to judge.")
        }
    }

    private fun aroundIt() = " " + tx("Your recording plays the words around it. If you hear this word there, the app missed it.")

    /** The way to the lists. Words that were only unclear are never counted as mistakes. */
    fun review(mistakes: Int, checks: Int) = if (mistakes > 0) tx("Mistakes to review ({0})", mistakes) else tx("Words to check ({0})", checks)

    /** [own]: the student's voice at it can be heard. */
    fun mistake(reason: String?, own: Boolean = false) = when (reason) {
        Reason.FORGOTTEN -> tx("You paused here, and the word was played.")
        Reason.PEEKED -> tx("You looked at this word before reciting it.")
        Reason.MISSED -> tx("This word was not heard. It may have been skipped.") +
            if (own) aroundIt() else ""
        Reason.DIFFERENT -> tx("Something else was heard in place of this word.")
        else -> tx("Part of this word sounded different from what was expected.")
    }

    /** Said with the way on from an ayah or a surah that had a mistake in it every time. */
    fun tries(options: ReciteOptions, n: Int) =
        if (options.repeat == ReciteRepeat.AYAH) tx("You have recited this ayah {0} times. Try again, or go on to the next.", n)
        else tx("You have recited this surah {0} times. Try again, or go on to the next.", n)

    /** Never says that mistakes were corrected while any word is still wrong or in doubt. */
    fun summary(marks: List<Mark?>, help: ReciteController.Help): String {
        fun has(r: WordResult) = marks.any { it?.result == r }
        val doubt = has(WordResult.NOT_SURE) || marks.drop(help.since).any { it == null }
        return when {
            has(WordResult.MISTAKE) || (help.corrected && doubt) -> tx("Some words may need another look.")
            help.corrected -> tx("Mistakes were found and corrected.")
            doubt -> tx("No mistakes were found, but some words were not clear.")
            marks.last()?.result == WordResult.NOT_REACHED -> tx("No mistakes were found in what you recited. You stopped before the end.")
            has(WordResult.NOT_REACHED) -> tx("Some words may need another look.")
            help.reminded -> tx("No mistakes were found. You were reminded of a word.")
            else -> tx("Every word was heard as expected.")
        }
    }
}
