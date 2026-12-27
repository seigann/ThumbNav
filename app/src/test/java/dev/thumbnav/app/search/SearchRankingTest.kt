package dev.thumbnav.app.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankingTest {
    @Test
    fun matchesChinesePinyinInitialsAndCaseInsensitiveEnglish() {
        val readings = mapOf("微" to "wēi", "信" to "xìn", "哔" to "bì", "哩" to "lī")
        val wechat = SearchTerms.from("微信") { readings.getValue(it) }
        val video = SearchTerms.from("哔哩哔哩") { readings.getValue(it) }
        val mail = SearchTerms.from("K-9 Mail") { error("No Han characters") }
        assertEquals(0, wechat.score("微信"))
        assertEquals(2, wechat.score("WX"))
        assertEquals(3, wechat.score("wei xin"))
        assertEquals(2, video.score("blbl"))
        assertEquals(0, mail.score("k-9 MA"))
        assertNull(video.score("wx"))
    }

    @Test
    fun separatesSamePackagePageChangesFromNewForegroundVisitsAcrossQueries() {
        val now = HistoryWindowMs + 6_000
        val a = "example.a"
        val b = "example.b"
        val apps = setOf(a, b)
        val first = UsageHistory().accumulate(now, apps, sequenceOf(
            ForegroundChange(now - 200, a),
            ForegroundChange(now - 100, a),
            ForegroundChange(now, b),
        ))
        assertEquals(1, first.totals().getValue(a).count)
        assertFalse(b in first.totals())
        val next = first.accumulate(now + 500, apps, sequenceOf(
            ForegroundChange(now - 100, a),
            ForegroundChange(now, a),
            ForegroundChange(now + 10, b),
            ForegroundChange(now + 20, a),
            ForegroundChange(now + 30, "example.home"),
            ForegroundChange(now + 40, a),
        ))
        assertEquals(3, next.totals().getValue(a).count)
        assertEquals(1, next.totals().getValue(b).count)
        assertEquals(now, first.readFrom(now + 500))
        assertFalse("example.home" in next.totals())
    }

    @Test
    fun expiresCountsAtTheRollingMinuteBoundaryAndDropsUnlaunchablePackages() {
        val app = "example.app"
        val uninstalled = "example.old"
        val start = HistoryWindowMs
        val history = UsageHistory().accumulate(start, setOf(app, uninstalled), sequenceOf(
            ForegroundChange(59_999, app),
            ForegroundChange(60_000, uninstalled),
            ForegroundChange(60_001, app),
        ))
        val after = history.accumulate(start + 60_000, setOf(app), emptySequence())
        assertEquals(1, after.totals().getValue(app).count)
        assertFalse(uninstalled in after.totals())
        assertTrue(after.accumulate(start + 120_000, setOf(app), emptySequence()).totals().isEmpty())
    }

    @Test
    fun pinsOverflowWithoutHidingAndRecentExcludesExistingRows() {
        val apps = listOf("a", "b", "c", "d", "e")
        val totals = mapOf("a" to UsageTotal(2, 4), "b" to UsageTotal(2, 1),
            "c" to UsageTotal(5, 5), "d" to UsageTotal(1, 3))
        assertEquals(AppRows(listOf("e", "c"), listOf("a", "d")), rankApps(apps, setOf("e"), totals, 2))
        assertEquals(AppRows(listOf("a", "b", "c"), listOf("d")),
            rankApps(apps, setOf("a", "b", "c"), totals, 2))
        assertEquals(AppRows(listOf("e"), emptyList()), rankApps(apps, setOf("e"), emptyMap(), 2))
        assertEquals(listOf("c", "a"), rankApps(apps, emptySet(), totals, 2).frequent)
    }
}
