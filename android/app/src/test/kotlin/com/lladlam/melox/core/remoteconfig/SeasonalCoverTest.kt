package com.lladlam.melox.core.remoteconfig

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeasonalCoverTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private fun row(start: String, end: String) = JSONObject().put("start", start).put("end", end)
        .put("file", "winter-v1.webp").put("sha256", hash)
    private fun rule(start: String, end: String) = SeasonalCover.parse(JSONArray().put(row(start, end))).single()

    @Test fun annualDay() {
        val christmas = rule("12-25", "12-25")
        assertFalse(christmas.matches(LocalDate.parse("2026-12-24")))
        assertTrue(christmas.matches(LocalDate.parse("2026-12-25")))
        assertFalse(christmas.matches(LocalDate.parse("2026-12-26")))
        assertTrue(christmas.matches(LocalDate.parse("2027-12-25")))
    }

    @Test fun wrapsAtNewYear() {
        val cover = rule("12-31", "01-02")
        for (date in listOf("2026-12-31", "2027-01-01", "2027-01-02")) assertTrue(cover.matches(LocalDate.parse(date)))
        assertFalse(cover.matches(LocalDate.parse("2027-01-03")))
    }

    @Test fun specificYearDoesNotRepeat() {
        val cover = rule("2026-12-31", "2027-01-01")
        assertTrue(cover.matches(LocalDate.parse("2027-01-01")))
        assertFalse(cover.matches(LocalDate.parse("2028-01-01")))
    }

    @Test fun rejectsMalformedEntriesWithoutDroppingValidSibling() {
        val rows = JSONArray().put(row("02-30", "03-01")).put(row("01-01", "2027-01-01"))
            .put(row("01-01", "01-02").put("file", "../escape.webp"))
            .put(row("01-01", "01-02").put("sha256", "abc"))
            .put(row("2027-01-01", "2026-12-31")).put(row("01-01", "01-01"))
        assertEquals(1, SeasonalCover.parse(rows).size)
        assertTrue(SeasonalCover.parse(null).isEmpty())
    }

    @Test fun corruptCacheRejected() {
        assertTrue(SeasonalCovers.valid("abc".toByteArray(), hash))
        assertFalse(SeasonalCovers.valid("abd".toByteArray(), hash))
        assertFalse(SeasonalCovers.valid(ByteArray(0), hash))
    }
}
