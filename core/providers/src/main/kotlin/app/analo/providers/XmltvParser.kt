package app.analo.providers

import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.EpgGuide
import app.analo.domain.epg.EpgRules
import app.analo.domain.epg.Program
import java.io.Reader
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Streaming reader for XMLTV guides (typically tens of MB). It never builds a document: only programmes of the
 * [wanted] channels inside the time window are kept, so memory stays proportional to what the app can show.
 * Tolerant by design: malformed entries are skipped, and a truncated file keeps what was read before the cut.
 * Nothing here logs; the source URL may carry credentials.
 */
object XmltvParser {
    class Result(val guide: EpgGuide, val programmesSeen: Int)

    const val PAST_MS = 2L * 60 * 60 * 1000
    const val FUTURE_MS = 48L * 60 * 60 * 1000
    const val MAX_PER_CHANNEL = 150
    private const val MAX_TITLE = 200
    private const val MAX_DESC = 400

    /** [wanted] maps an XMLTV channel id to the app channels that use it (several may share one). */
    fun parse(reader: Reader, wanted: Map<String, List<ContentId>>, nowMs: Long): Result {
        if (wanted.isEmpty()) return Result(EpgGuide.Empty, 0)
        val scanner = Scanner(reader)
        val collected = HashMap<String, MutableList<Raw>>()
        var seen = 0
        var current: Raw? = null
        var currentChannel: String? = null
        var target: StringBuilder? = null
        var titleDone = false
        var descDone = false
        val title = StringBuilder()
        val desc = StringBuilder()
        try {
            while (true) {
                when (val e = scanner.next() ?: break) {
                    is Event.Start -> when (e.name) {
                        "programme" -> {
                            seen++
                            current = null
                            val channel = e.attrs["channel"]
                            val start = time(e.attrs["start"], e.attrs["start_timestamp"])
                            val stop = time(e.attrs["stop"], e.attrs["stop_timestamp"])
                            if (channel != null && start != null && stop != null && stop > start && channel in wanted &&
                                stop > nowMs - PAST_MS && start < nowMs + FUTURE_MS
                            ) {
                                current = Raw(start, stop); currentChannel = channel
                                title.setLength(0); desc.setLength(0); titleDone = false; descDone = false
                            }
                        }
                        "title" -> if (current != null && !titleDone) target = title
                        "desc" -> if (current != null && !descDone) target = desc
                    }
                    is Event.Text -> target?.let { if (it.length < MAX_DESC) it.append(e.text) }
                    is Event.End -> when (e.name) {
                        "title" -> { if (target === title) titleDone = true; target = null }
                        "desc" -> { if (target === desc) descDone = true; target = null }
                        "programme" -> {
                            val c = current
                            val ch = currentChannel
                            if (c != null && ch != null) {
                                val t = title.toString().trim().take(MAX_TITLE)
                                if (t.isNotEmpty()) {
                                    c.title = t
                                    c.desc = desc.toString().trim().take(MAX_DESC).ifEmpty { null }
                                    collected.getOrPut(ch) { ArrayList() }.add(c)
                                }
                            }
                            current = null; currentChannel = null; target = null
                        }
                    }
                }
            }
        } catch (e: java.io.IOException) {
            // A cut-off download keeps the programmes read so far; the caller decides whether that is enough.
            if (collected.isEmpty()) throw e
        }
        val byChannel = HashMap<ContentId, List<Program>>()
        for ((epgId, raws) in collected) {
            for (id in wanted[epgId].orEmpty()) {
                val programs = raws.map { Program(id, it.title, it.start, it.end, it.desc) }
                val clean = EpgRules.normalize(programs, nowMs, PAST_MS, FUTURE_MS, MAX_PER_CHANNEL)
                if (clean.isNotEmpty()) byChannel[id] = clean
            }
        }
        return Result(EpgGuide(byChannel), seen)
    }

    private class Raw(val start: Long, val end: Long) { var title: String = ""; var desc: String? = null }

    /** `20261222120000 +0100`, with the offset optional (UTC). Prefers the epoch-seconds attribute when present. */
    internal fun time(text: String?, epochSeconds: String? = null): Long? {
        epochSeconds?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.let { return it * 1000 }
        val t = text?.trim() ?: return null
        val digits = t.takeWhile { it.isDigit() }
        if (digits.length < 12) return null
        return try {
            val year = digits.substring(0, 4).toInt()
            val dt = LocalDateTime.of(
                year, digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt(),
                digits.substring(8, 10).toInt(), digits.substring(10, 12).toInt(),
                if (digits.length >= 14) digits.substring(12, 14).toInt() else 0,
            )
            val rest = t.substring(digits.length).trim()
            val offset = if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
                val sign = if (rest[0] == '-') -1 else 1
                sign * (rest.substring(1, 3).toInt() * 3600 + rest.substring(3, 5).toInt() * 60)
            } else 0
            dt.toEpochSecond(ZoneOffset.ofTotalSeconds(offset)) * 1000
        } catch (e: Exception) {
            null
        }
    }

    private sealed interface Event {
        class Start(val name: String, val attrs: Map<String, String>) : Event
        class End(val name: String) : Event
        class Text(val text: String) : Event
    }

    /** Minimal pull tokenizer: elements, attributes, text, CDATA; comments, PIs and DOCTYPE are skipped. */
    private class Scanner(private val reader: Reader) {
        private val buf = CharArray(16 * 1024)
        private var pos = 0
        private var len = 0
        private val pending = ArrayDeque<Event>()

        private fun read(): Int {
            if (pos >= len) {
                len = reader.read(buf, 0, buf.size)
                pos = 0
                if (len <= 0) { len = 0; return -1 }
            }
            return buf[pos++].code
        }

        fun next(): Event? {
            pending.removeFirstOrNull()?.let { return it }
            val text = StringBuilder()
            while (true) {
                val c = read()
                if (c < 0) return if (text.isNotBlank()) Event.Text(decode(text.toString())) else null
                if (c != '<'.code) { if (text.length < MAX_TEXT) text.append(c.toChar()); continue }
                readTag()
                if (text.isNotBlank()) pending.addFirst(Event.Text(decode(text.toString())))
                text.setLength(0)
                pending.removeFirstOrNull()?.let { return it }
            }
        }

        /** Reads one construct after '<' and queues its events, if any. */
        private fun readTag() {
            val first = read()
            if (first < 0) return
            when (first.toChar()) {
                '!' -> {
                    val a = read(); val b = read()
                    if (a == '-'.code && b == '-'.code) skipUntil("-->")
                    else if (a == '['.code && b == 'C'.code) { repeat(5) { read() }; pending.add(Event.Text(readUntil("]]>"))) }
                    else skipUntil(">")
                }
                '?' -> skipUntil("?>")
                '/' -> {
                    val (name, after) = readName(read())
                    if (after != '>'.code) skipUntil(">")
                    pending.add(Event.End(name.substringAfter(':')))
                }
                else -> {
                    val (name, after) = readName(first)
                    val attrs = HashMap<String, String>(4)
                    var selfClosed = false
                    var c = after
                    while (c >= 0 && c != '>'.code) {
                        if (c == '/'.code) { selfClosed = true; c = read(); continue }
                        if (c.toChar().isWhitespace()) { c = read(); continue }
                        val key = StringBuilder()
                        while (c >= 0 && c != '='.code && c != '>'.code && c != '/'.code && !c.toChar().isWhitespace()) { key.append(c.toChar()); c = read() }
                        while (c >= 0 && c.toChar().isWhitespace()) c = read()
                        if (c == '='.code) {
                            c = read()
                            while (c >= 0 && c.toChar().isWhitespace()) c = read()
                            val quote = c
                            if (quote == '"'.code || quote == '\''.code) {
                                val v = StringBuilder()
                                c = read()
                                while (c >= 0 && c != quote) { if (v.length < 512) v.append(c.toChar()); c = read() }
                                attrs[key.toString().substringAfter(':')] = decode(v.toString())
                                c = read()
                            }
                        }
                    }
                    val clean = name.substringAfter(':')
                    pending.add(Event.Start(clean, attrs))
                    if (selfClosed) pending.add(Event.End(clean))
                }
            }
        }

        /** Returns the name and the first character after it. */
        private fun readName(firstChar: Int): Pair<String, Int> {
            val sb = StringBuilder()
            var c = firstChar
            while (c >= 0 && c != '>'.code && c != '/'.code && !c.toChar().isWhitespace()) { sb.append(c.toChar()); c = read() }
            return sb.toString() to c
        }

        private fun skipUntil(end: String) { readUntil(end) }

        private fun readUntil(end: String): String {
            val sb = StringBuilder()
            while (true) {
                val c = read()
                if (c < 0) return sb.toString()
                sb.append(c.toChar())
                if (sb.length > 2 * MAX_TEXT) sb.delete(0, MAX_TEXT) // bounded: only the tail matters for the terminator
                if (sb.endsWith(end)) { sb.setLength(sb.length - end.length); return sb.toString() }
            }
        }

        private fun decode(s: String): String {
            if (s.indexOf('&') < 0) return s
            val out = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch != '&') { out.append(ch); i++; continue }
                val semi = s.indexOf(';', i)
                if (semi < 0 || semi - i > 10) { out.append(ch); i++; continue }
                val ent = s.substring(i + 1, semi)
                val rep = when {
                    ent == "amp" -> "&"
                    ent == "lt" -> "<"
                    ent == "gt" -> ">"
                    ent == "quot" -> "\""
                    ent == "apos" -> "'"
                    ent.startsWith("#x") -> ent.drop(2).toIntOrNull(16)?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) }
                    ent.startsWith("#") -> ent.drop(1).toIntOrNull()?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) }
                    else -> null
                }
                if (rep == null) { out.append(ch); i++ } else { out.append(rep); i = semi + 1 }
            }
            return out.toString()
        }

        private companion object { const val MAX_TEXT = 4096 }
    }
}
