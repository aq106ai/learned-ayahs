package com.quran.learnedplayer.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Pin
import com.quran.learnedplayer.data.PinsStore
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card that comes up once an ayah is pinned, and the pin's dialog, on a small phone. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h568dp")
class PinsTest {
    @get:Rule val compose = createComposeRule()

    private fun id(surah: Int, ayah: Int) = AyahMapping.surahAyahToGlobal(surah, ayah)
    private fun shown() = PinsStore.pins.value.map { it.ayah to it.name }
    private fun tap(tag: String) = compose.onNodeWithTag(tag).performClick()
    private var notice by mutableStateOf<PinNotice?>(null)
    private var editing by mutableStateOf<Pin?>(null)

    @Before
    fun fresh() {
        PinsStore.init(ApplicationProvider.getApplicationContext<Context>())
        PinsStore.clear()
    }

    private fun open(now: Int) = compose.setContent {
        val pins by PinsStore.pins.collectAsState()
        Box(Modifier.width(320.dp)) {
            notice?.let { PinCard(it, pins, onNotice = { next -> notice = next }, onName = { pin -> editing = pin }) }
        }
        editing?.let { EditPinDialog(it, now, onDismiss = { editing = null }, onRemoved = { gone -> notice = gone }) }
    }

    @Test
    fun a_new_pin_can_be_taken_back_or_give_way_to_another() {
        val morning = PinsStore.add(id(2, 255), "Morning")
        open(id(67, 12))
        notice = pinAyah(id(67, 12))
        compose.onNodeWithText("Pinned: Al-Mulk · Ayah 12").assertIsDisplayed()
        tap(TAG_PIN_UNDO)
        assertEquals(listOf(id(2, 255) to "Morning"), shown())

        notice = pinAyah(id(67, 12))
        compose.waitForIdle()
        compose.onNodeWithTag(pinMoveTag(morning.id)).performScrollTo().performClick()
        assertEquals(listOf(id(67, 12) to "Morning"), shown())
        compose.onNodeWithText("Morning is here now.").assertIsDisplayed()
        tap(TAG_PIN_UNDO)
        assertEquals(listOf(id(2, 255) to "Morning"), shown())
        compose.onNodeWithTag(TAG_PIN_CARD).assertDoesNotExist()
    }

    @Test
    fun a_pin_is_named_and_moved_and_removed() {
        open(id(112, 1))
        editing = PinsStore.add(id(67, 12))
        compose.onNodeWithTag(TAG_PIN_NAME).performTextInput("Morning")
        compose.onNodeWithTag(TAG_PIN_AYAH).performTextClearance()
        compose.onNodeWithTag(TAG_PIN_AYAH).performTextInput("31")
        tap(TAG_PIN_SAVE)
        compose.onNodeWithText("This surah has 30 ayahs.").assertExists()
        assertEquals(listOf(id(67, 12) to ""), shown())
        compose.onNodeWithTag(TAG_PIN_HERE).performScrollTo().performClick()
        tap(TAG_PIN_SAVE)
        compose.waitForIdle()
        assertEquals(listOf(id(112, 1) to "Morning"), shown())
        compose.onNodeWithTag(TAG_PIN_NAME).assertDoesNotExist()

        editing = PinsStore.pins.value.single()
        compose.waitForIdle()
        compose.onNodeWithTag(TAG_PIN_REMOVE).performScrollTo().performClick()
        assertEquals(emptyList<Pair<Int, String>>(), shown())
        tap(TAG_PIN_UNDO)
        assertEquals(listOf(id(112, 1) to "Morning"), shown())
    }
}
