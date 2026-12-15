package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeTimeTest {

    @Test
    fun `shows times the way people say them`() {
        assertEquals("6:30 am", WakeTime.format(6 * 60 + 30))
        assertEquals("12:05 am", WakeTime.format(5))
        assertEquals("12:00 pm", WakeTime.format(12 * 60))
        assertEquals("7:45 pm", WakeTime.format(19 * 60 + 45))
    }

    @Test
    fun `reads typed times`() {
        assertEquals(390, WakeTime.fromInput("6", "30", pm = false))
        assertEquals(0, WakeTime.fromInput("12", "00", pm = false))
        assertEquals(12 * 60, WakeTime.fromInput("12", "0", pm = true))
        assertEquals(13 * 60 + 5, WakeTime.fromInput(" 1 ", "05", pm = true))
        assertEquals(7 * 60, WakeTime.fromInput("7", "", pm = false))
    }

    @Test
    fun `refuses times that don't exist`() {
        assertNull(WakeTime.fromInput("13", "00", pm = false))
        assertNull(WakeTime.fromInput("0", "30", pm = false))
        assertNull(WakeTime.fromInput("6", "60", pm = false))
        assertNull(WakeTime.fromInput("six", "30", pm = false))
    }

    @Test
    fun `typing over a number replaces it`() {
        assertEquals("6", WakeTime.keepTyped("76", 12))
        assertEquals("12", WakeTime.keepTyped("12", 12))
        assertEquals("1", WakeTime.keepTyped("71", 12))
        assertEquals("01", WakeTime.keepTyped("001", 59))
        assertEquals("15", WakeTime.keepTyped("015", 59))
        assertEquals("07", WakeTime.keepTyped("307", 59))
        assertEquals("", WakeTime.keepTyped("", 59))
    }

    @Test
    fun `typed digits go on the end wherever the cursor is`() {
        assertEquals("01", WakeTime.typedInto("00", "010", 59)) // cursor between the zeros
        assertEquals("01", WakeTime.typedInto("00", "100", 59)) // cursor at the start
        assertEquals("15", WakeTime.typedInto("01", "501", 59))
        assertEquals("6", WakeTime.typedInto("7", "67", 12))
        assertEquals("3", WakeTime.typedInto("30", "3", 59)) // deleting is left alone
    }

    @Test
    fun `splits a time back into its parts`() {
        assertEquals(WakeTime.Parts(6, 30, false), WakeTime.parts(390))
        assertEquals(WakeTime.Parts(12, 15, true), WakeTime.parts(12 * 60 + 15))
    }
}
