package nz.morningnews.data

/** The wake-up time, stored as minutes after midnight and shown as "6:30 am". */
object WakeTime {

    data class Parts(val hour12: Int, val minute: Int, val pm: Boolean)

    fun parts(minutes: Int): Parts {
        val h24 = Math.floorMod(minutes, 24 * 60) / 60
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return Parts(h12, minutes % 60, h24 >= 12)
    }

    fun format(minutes: Int): String {
        val p = parts(minutes)
        return "%d:%02d %s".format(p.hour12, p.minute, if (p.pm) "pm" else "am")
    }

    /**
     * What a time box keeps after typing: drops the oldest digits until the
     * number is at most 2 digits and no more than [max]. So typing 6 into "7"
     * gives "6", and typing 1 then 5 into "00" gives "01", then "15".
     */
    fun keepTyped(digits: String, max: Int): String {
        var s = digits
        while (s.length > 2 || (s.isNotEmpty() && s.toInt() > max)) s = s.drop(1)
        return s
    }

    /**
     * The box's new text when [before] became [after] by typing: new digits
     * always go on the end (wherever the cursor was), then [keepTyped] applies.
     * Deleting is left alone.
     */
    fun typedInto(before: String, after: String, max: Int): String {
        if (after.length <= before.length) return after
        var p = 0
        while (p < before.length && before[p] == after[p]) p++
        var s = 0
        while (s < before.length - p && before[before.length - 1 - s] == after[after.length - 1 - s]) s++
        return keepTyped(before + after.substring(p, after.length - s), max)
    }

    /** Minutes after midnight from what was typed, or null if it isn't a real time. */
    fun fromInput(hour: String, minute: String, pm: Boolean): Int? {
        val h = hour.trim().toIntOrNull() ?: return null
        val m = minute.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
        if (h !in 1..12 || m !in 0..59) return null
        val h24 = (h % 12) + if (pm) 12 else 0
        return h24 * 60 + m
    }
}
