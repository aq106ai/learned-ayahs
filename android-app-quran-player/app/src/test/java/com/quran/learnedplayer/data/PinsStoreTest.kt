package com.quran.learnedplayer.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinsStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE)
    private fun restart() = PinsStore.init(context)
    private fun shown() = PinsStore.pins.value.map { it.ayah to it.name }

    @Before
    fun fresh() {
        prefs.edit().clear().commit()
        restart()
    }

    @Test
    fun bookmarks_from_before_become_pins_once() {
        prefs.edit().putString("bookmark_global_ids", "262,7,0,x,6237,7").commit()
        restart()
        // The ids that the web app gives them too.
        assertEquals(listOf(Pin("b7", 7), Pin("b262", 262)), PinsStore.pins.value)
        PinsStore.remove("b7")
        assertFalse(prefs.contains("bookmark_global_ids"))
        restart()
        assertEquals(listOf(Pin("b262", 262)), PinsStore.pins.value)
        PinsStore.clear()
        restart()
        assertEquals(emptyList<Pin>(), PinsStore.pins.value)
    }

    @Test
    fun names_and_moves_outlive_a_restart() {
        val morning = PinsStore.add(262, "  Morning\n lesson ")
        PinsStore.add(262, "صبح کا سبق")
        PinsStore.put(morning.copy(ayah = 300))
        val was = PinsStore.pins.value
        restart()
        assertEquals(was, PinsStore.pins.value)
        assertEquals(listOf(262 to "صبح کا سبق", 300 to "Morning lesson"), shown())
        assertEquals("Al-Fatihah · Ayah 5", Pin("p1", 5).label)
    }

    @Test
    fun a_pin_gives_way_to_the_one_moved_to_its_ayah() {
        val morning = PinsStore.add(5, "Morning")
        val new = PinsStore.add(9)
        PinsStore.moveInstead(new, morning)
        assertEquals(listOf(morning.copy(ayah = 9)), PinsStore.pins.value)
        PinsStore.put(morning) // Undo
        assertEquals(listOf(morning), PinsStore.pins.value)
    }

    @Test
    fun a_file_adds_only_what_is_not_there() {
        PinsStore.add(7, "Morning")
        val file = listOf(7 to "Morning", 7 to "", 7 to "Evening", 9 to "", 0 to "x")
        PinsStore.addAll(file)
        PinsStore.addAll(file)
        assertEquals(listOf(7 to "Morning", 7 to "Evening", 9 to ""), shown())
    }

    @Test
    fun a_long_name_is_cut_between_characters() {
        assertEquals("😀".repeat(Pin.MAX_NAME), Pin.cleanName("😀".repeat(60)))
        assertEquals("", Pin.cleanName(" \n "))
        prefs.edit().putString("pins", """{"p1": {"ayah": 6237, "made": 1}, "X": {"ayah": 5}, "p2": 5, "p3": {"ayah": 5, "name": "A", "made": 1}}""").commit()
        restart()
        assertEquals(listOf(Pin("p3", 5, "A", 1)), PinsStore.pins.value)
        prefs.edit().putString("pins", "not json").commit()
        restart()
        assertTrue(PinsStore.pins.value.isEmpty())
    }
}
