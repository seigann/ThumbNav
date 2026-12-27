package dev.thumbnav.app.search

import java.text.Normalizer
import java.util.Locale

private const val MinuteMs = 60_000L
internal const val HistoryWindowMs = 7L * 24 * 60 * MinuteMs

internal data class SearchTerms(val label: String, val pinyin: String, val initials: String) {
    fun score(query: String): Int? {
        val term = normalized(query)
        return when {
            label.startsWith(term) -> 0
            label.contains(term) -> 1
            initials.startsWith(term) -> 2
            pinyin.startsWith(term) -> 3
            initials.contains(term) || pinyin.contains(term) -> 4
            else -> null
        }
    }

    companion object {
        fun from(label: String, romanizeHan: (String) -> String): SearchTerms {
            val pinyin = StringBuilder()
            val initials = StringBuilder()
            var inWord = false
            label.codePoints().forEach { code ->
                val char = String(Character.toChars(code))
                if (Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN) {
                    val roman = normalized(romanizeHan(char))
                    pinyin.append(roman)
                    roman.firstOrNull()?.let(initials::append)
                    inWord = false
                } else if (Character.isLetterOrDigit(code)) {
                    val part = normalized(char)
                    pinyin.append(part)
                    if (!inWord) part.firstOrNull()?.let(initials::append)
                    inWord = true
                } else {
                    inWord = false
                }
            }
            return SearchTerms(normalized(label), pinyin.toString(), initials.toString())
        }
    }
}

private val combiningMarks = Regex("\\p{M}+")
private fun normalized(text: String): String =
    combiningMarks.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "")
        .lowercase(Locale.ROOT).filterNot(Char::isWhitespace)

internal data class UsageBucket(val minute: Long, val packageName: String)
internal data class UsageTotal(val count: Int, val order: Long)

/** The previous package and exclusive cursor describe the current boundary, not an event log. */
internal data class UsageHistory(
    val asOf: Long = 0,
    val foreground: String? = null,
    val order: Long = 0,
    val buckets: Map<UsageBucket, UsageTotal> = emptyMap(),
) {
    fun readFrom(now: Long): Long = maxOf(now - HistoryWindowMs, asOf.takeIf { it <= now } ?: 0, 0)

    fun accumulate(now: Long, launchable: Set<String>, events: Sequence<ForegroundChange>): UsageHistory {
        val cutoff = now - HistoryWindowMs
        val readFrom = readFrom(now)
        val continued = asOf in cutoff..now
        val updated = if (asOf <= now) buckets.filterKeys {
            it.minute >= cutoff / MinuteMs && it.packageName in launchable
        }.toMutableMap() else mutableMapOf()
        var active = foreground.takeIf { continued && it in launchable }
        var nextOrder = if (asOf <= now) order else 0
        for ((at, resumed) in events) {
            if (at < readFrom || at >= now) continue
            val eligible = resumed?.takeIf { it in launchable }
            if (eligible != null && eligible != active) {
                val key = UsageBucket(at / MinuteMs, eligible)
                updated[key] = UsageTotal((updated[key]?.count ?: 0) + 1, ++nextOrder)
            }
            active = eligible
        }
        return UsageHistory(now, active, nextOrder, updated)
    }

    fun totals(): Map<String, UsageTotal> = buildMap {
        for ((bucket, stat) in buckets) {
            val previous = get(bucket.packageName)
            put(bucket.packageName, UsageTotal((previous?.count ?: 0) + stat.count,
                maxOf(previous?.order ?: 0, stat.order)))
        }
    }
}

internal data class ForegroundChange(val at: Long, val resumed: String?)
internal data class AppRows(val frequent: List<String>, val recent: List<String>)

internal fun rankApps(
    alphabetical: List<String>,
    pinned: Set<String>,
    totals: Map<String, UsageTotal>,
    rowSize: Int,
): AppRows {
    val fixed = alphabetical.filter { it in pinned }
    val frequent = fixed + alphabetical.asSequence()
        .filter { it !in pinned && it in totals }
        .sortedByDescending { totals.getValue(it).count }
        .take((rowSize - fixed.size).coerceAtLeast(0))
        .toList()
    val recent = alphabetical.asSequence()
        .filter { it !in frequent && it in totals }
        .sortedByDescending { totals.getValue(it).order }
        .take(rowSize)
        .toList()
    return AppRows(frequent, recent)
}
