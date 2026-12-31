package com.quran.learnedplayer.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The reader's three gestures on one place: a tap, a swipe, and press and hold. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
class GestureNavigationTest {
    @get:Rule val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private var tapped = Offset.Zero

    private fun reader() = compose.setContent {
        Box(
            Modifier.fillMaxSize().testTag("reader")
                .swipeToAdvance(enabled = true, onAdvance = { done += "next" }, onGoBack = { done += "back" })
                .advanceOnTap(enabled = true, label = "Next") { done += "tap"; tapped = it }
                .onHold("Menu") { done += "hold" },
        ) {
            Box(Modifier.align(Alignment.Center).size(80.dp).testTag("word").clickable { done += "word" })
        }
    }

    @Test
    fun a_tap_a_swipe_and_a_hold_are_told_apart() {
        reader()
        val node = compose.onNodeWithTag("reader")
        node.performTouchInput { click(Offset(20f, 30f)) }
        assertEquals(listOf("tap"), done)
        assertEquals(Offset(20f, 30f), tapped)
        node.performTouchInput { swipeRight() }
        assertEquals(listOf("tap", "next"), done)
        node.performTouchInput { longClick(Offset(20f, 30f), 800) }
        assertEquals("letting go is not a tap", listOf("tap", "next", "hold"), done)
    }

    @Test
    fun moving_on_after_a_hold_is_no_swipe_and_a_slow_swipe_is_no_hold() {
        reader()
        val node = compose.onNodeWithTag("reader")
        node.performTouchInput {
            down(Offset(20f, 30f))
            advanceEventTime(800)
            moveBy(Offset(200f, 0f))
            up()
        }
        assertEquals(listOf("hold"), done)
        done.clear()
        node.performTouchInput {
            down(Offset(20f, 30f))
            moveBy(Offset(100f, 0f))
            advanceEventTime(800)
            moveBy(Offset(100f, 0f))
            up()
        }
        assertEquals(listOf("next"), done)
        done.clear()
        node.performTouchInput { // so slow that it has not begun by the time of a hold
            down(Offset(20f, 30f))
            advanceEventTime(300)
            moveBy(Offset(viewConfiguration.touchSlop * 0.7f, 0f))
            advanceEventTime(800)
            moveBy(Offset(100f, 0f))
            moveBy(Offset(100f, 0f))
            up()
        }
        assertEquals(listOf("next"), done)
    }

    @Test
    fun a_word_that_is_held_is_not_pressed() {
        reader()
        compose.onNodeWithTag("word").performTouchInput { longClick(durationMillis = 800) }
        assertEquals(listOf("hold"), done)
        compose.onNodeWithTag("word").performTouchInput { click() }
        assertEquals(listOf("hold", "word"), done)
    }
}
