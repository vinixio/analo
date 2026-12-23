package app.analo.domain.epg

import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.Authorization
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.Profile

/** One scheduled program of a live channel. Times are epoch milliseconds, [start] inclusive, [end] exclusive. */
data class Program(
    val channelId: ContentId,
    val title: String,
    val start: Long,
    val end: Long,
    val description: String? = null,
) {
    fun isOnAir(nowMs: Long): Boolean = nowMs in start until end
}

/** What is on now and what comes next. Either may be missing; both missing means "no guide data". */
data class NowNext(val now: Program?, val next: Program?) {
    val isEmpty: Boolean get() = now == null && next == null

    companion object { val None = NowNext(null, null) }
}

/** Pure schedule rules. No clock of its own: callers inject the current time. */
object EpgRules {
    const val DEFAULT_PAST_MS = 2L * 60 * 60 * 1000
    const val DEFAULT_FUTURE_MS = 36L * 60 * 60 * 1000
    const val DEFAULT_MAX_PER_CHANNEL = 48

    /**
     * Cleans the programs of ONE channel: drops blank titles and non-positive durations, orders by start, resolves
     * overlaps (a later start truncates the previous program; a duplicate start keeps the first), then bounds retention
     * to [pastMs] before and [futureMs] after [nowMs], and to at most [maxPrograms] entries.
     */
    fun normalize(
        programs: List<Program>,
        nowMs: Long,
        pastMs: Long = DEFAULT_PAST_MS,
        futureMs: Long = DEFAULT_FUTURE_MS,
        maxPrograms: Int = DEFAULT_MAX_PER_CHANNEL,
    ): List<Program> {
        val sorted = programs
            .filter { it.title.isNotBlank() && it.end > it.start }
            .sortedWith(compareBy({ it.start }, { it.end }))
        val resolved = ArrayList<Program>(sorted.size)
        for (p in sorted) {
            val last = resolved.lastOrNull()
            if (last != null && p.start == last.start) continue
            if (last != null && p.start < last.end) resolved[resolved.lastIndex] = last.copy(end = p.start)
            resolved.add(p)
        }
        return resolved
            .filter { it.end > nowMs - pastMs && it.start < nowMs + futureMs }
            .take(maxPrograms.coerceAtLeast(0))
    }

    /** Now/next for a normalized, ordered list. When nothing is on air, [NowNext.next] is the first future program. */
    fun nowNext(programs: List<Program>, nowMs: Long): NowNext {
        val now = programs.firstOrNull { it.isOnAir(nowMs) }
        val next = programs.firstOrNull { it.start >= (now?.end ?: (nowMs + 1)) }
        return NowNext(now, next)
    }
}

/** Programs per channel, already normalized. Contains no locators or credentials. */
data class EpgGuide(val byChannel: Map<ContentId, List<Program>> = emptyMap()) {
    fun nowNext(channel: ContentId, nowMs: Long): NowNext =
        byChannel[channel]?.let { EpgRules.nowNext(it, nowMs) } ?: NowNext.None

    /** Default-deny: only channels the profile may access remain; everything else is dropped, not blanked. */
    fun authorizedFor(profile: Profile, policy: ParentalPolicy): EpgGuide =
        EpgGuide(byChannel.filterKeys { Authorization.canAccess(profile, policy, it) })

    operator fun plus(other: EpgGuide) = EpgGuide(byChannel + other.byChannel)

    companion object { val Empty = EpgGuide() }
}

/** Time-window rules of the guide grid (pure, so they are testable without UI). */
object GuideWindow {
    /** The window start that keeps [program] visible: unchanged when it already fits, otherwise the nearest edge. */
    fun reveal(program: Program, windowStart: Long, span: Long): Long = when {
        program.start < windowStart -> program.start
        program.end > windowStart + span -> minOf(program.start, program.end - span)
        else -> windowStart
    }
}
