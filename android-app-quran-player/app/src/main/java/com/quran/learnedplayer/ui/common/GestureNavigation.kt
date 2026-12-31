package com.quran.learnedplayer.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import kotlin.math.abs

private val SWIPE_THRESHOLD = 56.dp

// Each gesture below has a key of its own: with the same one, Compose takes two of them for one another when the first
// is switched off, and the wrong one goes on.

/**
 * Swipe left/right to move to the next/previous item. Reading is always right-to-left here, so
 * dragging right (the way an Arabic page turns) advances and dragging left goes back. A no-op
 * when [enabled] is false, so it never competes with a child's own gestures.
 */
fun Modifier.swipeToAdvance(
    enabled: Boolean,
    onAdvance: () -> Unit,
    onGoBack: () -> Unit,
): Modifier {
    if (!enabled) return this
    return this.pointerInput("swipe") {
        val thresholdPx = SWIPE_THRESHOLD.toPx()
        var totalDrag = 0f
        detectHorizontalDragGestures(
            onDragStart = { totalDrag = 0f },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                totalDrag += dragAmount
            },
            onDragEnd = {
                if (abs(totalDrag) < thresholdPx) return@detectHorizontalDragGestures
                val draggedRight = totalDrag > 0f
                if (draggedRight) onAdvance() else onGoBack()
            },
        )
    }
}

/**
 * Tap anywhere to step forward — a tap, not the end of a drag. `clickable` fires when any press
 * is released in bounds, however far it travelled, unless something else consumed the drag; with
 * swiping turned off nothing does, so a swipe across the reader stepped it as if it were a tap.
 * Unlike `clickable` this also leaves the children's semantics unmerged, so the reader's own
 * nodes stay visible to accessibility services and tests. [onTap] is told where: the middle, for one of those services.
 */
fun Modifier.advanceOnTap(enabled: Boolean, label: String, onTap: (Offset) -> Unit): Modifier {
    if (!enabled) return this
    return composed {
        val currentOnTap by rememberUpdatedState(onTap)
        var size by remember { mutableStateOf(IntSize.Zero) }
        onSizeChanged { size = it }.semantics {
            onClick(label = label) {
                currentOnTap(size.center.toOffset())
                true
            }
        }.pointerInput("tap") {
            awaitEachGesture {
                val down = awaitFirstDown()
                val slop = viewConfiguration.touchSlop
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // Taken by a child (the pager scrolling, a word's own tap), or moved far
                    // enough to be a swipe: either way it is not a tap.
                    if (change.isConsumed) break
                    if ((change.position - down.position).getDistance() > slop) break
                    if (change.changedToUp()) {
                        change.consume()
                        currentOnTap(change.position)
                        break
                    }
                }
            }
        }
    }
}

/**
 * Press and hold anywhere, over whatever is in there: a child that has the press (a word, the pager) loses it, so
 * that letting go is no tap, and moving on is no swipe. A finger that moves first is left to them, and so is a drag so
 * slow that it is not a drag yet by then: a finger at rest moves less than half of what makes one.
 */
fun Modifier.onHold(label: String, onHold: () -> Unit): Modifier = composed {
    val currentOnHold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    semantics {
        onLongClick(label = label) {
            currentOnHold()
            true
        }
    }.pointerInput("hold") {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val rest = viewConfiguration.touchSlop / 2
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.size > 1 || change.changedToUp() || (change.position - down.position).getDistance() > rest) break
                }
            }
            if (ended != null) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            currentOnHold()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
