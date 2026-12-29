package io.github.aedev.flow.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class FormatUtilsDateTest {
    @Test
    fun `formatPremiereDate matches legacy SimpleDateFormat output`() {
        val timestamps = listOf(1_775_034_000_000L, 1_700_000_000_000L, 1_735_689_600_000L)
        for (ts in timestamps) {
            val legacy =
                SimpleDateFormat("M/d/yy, h:mm a", Locale.US).apply {
                    timeZone = TimeZone.getDefault()
                }
            assertEquals(legacy.format(Date(ts)), formatPremiereDate(ts))
        }
    }

    @Test
    fun `premiereDateText round-trips through parsePremiereTimestamp`() {
        val expectedMinute = (1_775_034_000_000L / 60_000L) * 60_000L
        val text = premiereDateText(expectedMinute)
        assertEquals(expectedMinute, parsePremiereTimestamp(text))
    }

    @Test
    fun `parsePremiereTimestamp supports ISO offsets, compact offsets, local datetimes, and dates`() {
        assertEquals(1_775_034_000_000L, parsePremiereTimestamp("2026-04-01T09:00:00Z"))
        assertEquals(1_775_034_000_000L, parsePremiereTimestamp("2026-04-01T11:00:00+02:00"))
        assertEquals(1_775_034_000_000L, parsePremiereTimestamp("2026-04-01T09:00:00.000Z"))
        assertEquals(1_775_034_000_000L, parsePremiereTimestamp("2026-04-01T11:00:00+0200"))
        assertNotNull(parsePremiereTimestamp("2026-04-01T09:00:00"))
        assertNotNull(parsePremiereTimestamp("2026-04-01"))
        assertNotNull(formatPremiereDate("2026-04-01T09:00:00Z"))

        assertNull(parsePremiereTimestamp(""))
        assertNull(parsePremiereTimestamp("   "))
        assertNull(parsePremiereTimestamp("not-a-date"))
        assertNull(formatPremiereDate(""))
        assertNull(formatPremiereDate("not-a-date"))
    }
}
