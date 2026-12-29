package com.quran.learnedplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Pin
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import kotlinx.coroutines.delay

const val TAG_PIN = "pin"
const val TAG_PIN_AYAH_MENU = "pin_ayah_menu"
const val TAG_PIN_CARD = "pin_card"
const val TAG_PIN_UNDO = "pin_undo"
const val TAG_PIN_NAME_IT = "pin_name_it"
const val TAG_PIN_NAME = "pin_name"
const val TAG_PIN_SURAH = "pin_surah"
const val TAG_PIN_AYAH = "pin_ayah"
const val TAG_PIN_HERE = "pin_here"
const val TAG_PIN_REMOVE = "pin_remove"
const val TAG_PIN_SAVE = "pin_save"
fun pinMoveTag(id: String) = "pin_move_$id"

private const val CARD_MS = 10_000L

/** Pins to choose from on the card; all of them are in the list. */
private const val OFFERED = 12

/** What the card says, and what its Undo does. [pinned]: the new pin it offers to name, or to give way to another. */
class PinNotice(val text: String, val pinned: Pin? = null, val undo: () -> Unit)

/** An ayah is pinned, and the card says so. */
fun pinAyah(globalId: Int): PinNotice {
    val pin = PinsStore.add(globalId)
    return PinNotice(tx("Pinned: {0}", pin.place), pin) { PinsStore.remove(pin.id) }
}

private fun moveInstead(new: Pin, id: String): PinNotice? {
    val was = PinsStore.find(id) ?: return null
    PinsStore.moveInstead(new, was)
    return PinNotice(if (was.name.isEmpty()) tx("Pinned: {0}", new.place) else tx("{0} is here now.", was.name)) { PinsStore.put(was) }
}

/**
 * Beside the title of a pinned ayah, and of no other: a button that is always there was one more thing for someone
 * new to wonder about. An ayah is pinned from the menu.
 */
@Composable
fun PinButton(onClick: () -> Unit) {
    val on = tx("Pinned")
    IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = on }.testTag(TAG_PIN)) {
        Icon(
            Icons.Filled.PushPin,
            contentDescription = tx("Edit pin"),
            tint = AccentGreen,
        )
    }
}

/**
 * Comes up over the foot of the ayah once it is pinned: to name the pin, to take it back, or to have one of the
 * others here in its place. It goes by itself, but not while it is being used, and is about the ayah that was
 * pinned, though the player may have gone on. Web: `pinCard` in `static/js/views/pins.js`.
 */
@Composable
fun PinCard(notice: PinNotice, pins: List<Pin>, onNotice: (PinNotice?) -> Unit, onName: (Pin) -> Unit, modifier: Modifier = Modifier) {
    val leave by rememberUpdatedState(onNotice)
    var focused by remember { mutableStateOf(false) }
    val row = rememberScrollState()
    // Longer for someone who has asked Android for more time.
    val shownFor = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(CARD_MS, containsText = true, containsControls = true) ?: CARD_MS
    LaunchedEffect(notice) {
        row.scrollTo(0)
        delay(shownFor)
        while (focused || row.isScrollInProgress) delay(1_000)
        leave(null)
    }
    val undo = @Composable {
        TextButton(onClick = { onNotice(null); notice.undo() }, modifier = Modifier.testTag(TAG_PIN_UNDO)) { Text(tx("Undo"), color = AccentGreen) }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Panel,
        border = BorderStroke(1.dp, Border),
        shadowElevation = 8.dp,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 560.dp).fillMaxWidth()
            .onFocusChanged { focused = it.hasFocus }.testTag(TAG_PIN_CARD),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PushPin, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                Text(
                    notice.text,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (notice.pinned == null) undo()
                IconButton(onClick = { onNotice(null) }) { Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted) }
            }
            notice.pinned?.let { new ->
                // Those with a name first: a name is for a pin that stays and moves along.
                val others = pins.filter { it.ayah != new.ayah }.sortedBy { it.name.isEmpty() }.take(OFFERED)
                val buttons = @Composable {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onNotice(null); onName(new) }, modifier = Modifier.testTag(TAG_PIN_NAME_IT)) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                            Text(tx("Name this pin"))
                        }
                        undo()
                    }
                }
                // One row that scrolls: with many pins it must not cover the ayah.
                val instead = @Composable { width: Modifier ->
                    Row(
                        width.horizontalScroll(row),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tx("Or move a pin here:"), color = TextMuted, style = MaterialTheme.typography.bodySmall)
                        others.forEach { pin ->
                            val label = tx("Move {0} here", pin.label)
                            OutlinedButton(
                                onClick = { onNotice(moveInstead(new, pin.id)) },
                                modifier = Modifier.semantics { contentDescription = label }.testTag(pinMoveTag(pin.id)),
                            ) { Text(pin.label, maxLines = 1) }
                        }
                    }
                }
                BoxWithConstraints(Modifier.padding(horizontal = 14.dp)) {
                    when {
                        others.isEmpty() -> buttons()
                        // Beside the buttons on a phone on its side, which has little height, and under them otherwise.
                        maxWidth >= 480.dp -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            buttons()
                            instead(Modifier.weight(1f))
                        }
                        else -> Column { buttons(); instead(Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

/** A pin's name and its ayah, both to be changed. [now]: the ayah on screen, if there is one. */
@Composable
fun EditPinDialog(pin: Pin, now: Int?, onDismiss: () -> Unit, onRemoved: (PinNotice) -> Unit) {
    val start = AyahMapping.globalToSurahAyah(pin.ayah)
    var name by rememberSaveable(pin.id) { mutableStateOf(pin.name) }
    var surah by rememberSaveable(pin.id) { mutableStateOf(start.first) }
    var ayah by rememberSaveable(pin.id) { mutableStateOf("${start.second}") }
    var refused by rememberSaveable(pin.id) { mutableStateOf(false) }
    val total = QuranConstants.VERSE_COUNTS[surah - 1]
    val chosen = ayah.toIntOrNull()?.takeIf { it in 1..total }?.let { AyahMapping.surahAyahToGlobal(surah, it) }
    fun place(to: Pair<Int, Int>) {
        surah = to.first
        ayah = "${to.second}"
        refused = false
    }
    fun save() {
        if (chosen == null) {
            refused = true
        } else {
            // Unless it was removed meanwhile.
            if (PinsStore.find(pin.id) != null) PinsStore.put(pin.copy(name = name, ayah = chosen))
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(tx("Edit pin")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.codePointCount(0, it.length) <= Pin.MAX_NAME) name = it.replace('\n', ' ') },
                    label = { Text(tx("Name")) },
                    // Without a name it shows its ayah.
                    placeholder = { if (chosen != null) Text(Pin.placeOf(chosen), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().testTag(TAG_PIN_NAME),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SurahChoice(surah, Modifier.weight(1f)) { place(it to 1) }
                    OutlinedTextField(
                        value = ayah,
                        onValueChange = { typed -> ayah = typed.filter(Char::isDigit).take(3); refused = false },
                        label = { Text(tx("Ayah")) },
                        singleLine = true,
                        isError = refused,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                        modifier = Modifier.width(88.dp).testTag(TAG_PIN_AYAH),
                    )
                }
                if (refused) {
                    val problem = tx("This surah has {0} ayahs.", total)
                    Text(
                        problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive; error(problem) },
                    )
                }
                if (now != null && now != chosen) {
                    OutlinedButton(onClick = { place(AyahMapping.globalToSurahAyah(now)) }, modifier = Modifier.testTag(TAG_PIN_HERE)) {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                        Text(tx("Move to the ayah on screen"))
                    }
                }
                TextButton(
                    onClick = {
                        val was = PinsStore.find(pin.id)
                        PinsStore.remove(pin.id)
                        onDismiss()
                        if (was != null) onRemoved(PinNotice(tx("Pin removed.")) { PinsStore.put(was) })
                    },
                    modifier = Modifier.testTag(TAG_PIN_REMOVE),
                ) { Text(tx("Remove pin"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { save() }, modifier = Modifier.testTag(TAG_PIN_SAVE)) { Text(tx("Save"), color = AccentGreen) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tx("Cancel"), color = TextMuted) } },
    )
}

@Composable
private fun SurahChoice(surah: Int, modifier: Modifier, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = tx("Surah")
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)
                .semantics { contentDescription = "$label: ${SurahNames.label(surah)}" }.testTag(TAG_PIN_SURAH),
        ) {
            Text(SurahNames.label(surah), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextMuted)
        }
        // It opens at the surah chosen, with a few before it.
        val at = with(LocalDensity.current) { (48.dp * (surah - 3)).roundToPx() }.coerceAtLeast(0)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, scrollState = remember(open) { ScrollState(at) }) {
            (1..114).forEach { n ->
                DropdownMenuItem(
                    text = { Text(SurahNames.label(n), color = if (n == surah) AccentGreen else TextPrimary, fontWeight = if (n == surah) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { open = false; if (n != surah) onPick(n) },
                )
            }
        }
    }
}
