package com.agupta07505.smartisland.util

import android.os.SystemClock
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One sung line. [marks] are the moments (ms) at which the singing reaches a character, when the song has them. */
data class LyricLine(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val marks: List<Mark> = emptyList()
) {
    data class Mark(val charIndex: Int, val ms: Long)

    /** How many characters have been sung at [positionMs], with fractions. */
    fun sungChars(positionMs: Long): Float {
        if (text.isEmpty() || positionMs <= startMs) return 0f
        if (marks.isEmpty()) {
            // No word times: the line is usually over before the next one starts, so do not stretch it to the end.
            val span = minOf(endMs - startMs, maxOf(MIN_SWEEP_MS, text.length * MS_PER_CHAR)).coerceAtLeast(1L)
            return ((positionMs - startMs).toFloat() / span).coerceIn(0f, 1f) * text.length
        }
        val next = marks.indexOfFirst { it.ms > positionMs }
        if (next == 0) return 0f
        val from = if (next < 0) marks.last() else marks[next - 1]
        val toChar = if (next < 0) text.length else marks[next].charIndex
        val toMs = if (next < 0) maxOf(endMs, from.ms + 1L) else marks[next].ms
        val share = ((positionMs - from.ms).toFloat() / (toMs - from.ms).coerceAtLeast(1L)).coerceIn(0f, 1f)
        return from.charIndex + (toChar - from.charIndex) * share
    }

    companion object {
        private const val MIN_SWEEP_MS = 900L
        private const val MS_PER_CHAR = 95L
    }
}

/** What Loved said last: the line being sung and where the song was at [receivedAtMs] (uptime). */
data class LyricNow(val line: LyricLine, val positionMs: Long, val receivedAtMs: Long)

/**
 * Lyrics from Loved over UDP 127.0.0.1:4216, only while the pill wants them. Each packet stands alone
 * ("NOW|position|start|end|words"), so it does not matter when the island starts listening or what gets lost.
 */
object IslandLyrics {
    const val UDP_PORT = 4216

    /** Loved sends four packets a second; this long without one means nothing is being sung (or Loved is gone). */
    const val STALE_MS = 1_200L

    private const val MAX_LINE_CHARS = 200
    private const val RETRY_MS = 2_000L
    private val WORD_TIME = Regex("<(\\d+):(\\d+(?:\\.\\d+)?)>")

    private val _now = MutableStateFlow<LyricNow?>(null)
    val now: StateFlow<LyricNow?> = _now

    private var listener: Listener? = null

    @Synchronized
    fun start() {
        if (listener != null) return
        listener = Listener().also { it.start() }
    }

    @Synchronized
    fun stop() {
        listener?.close()
        listener = null
        _now.value = null
    }

    @Synchronized
    private fun publish(from: Listener, value: LyricNow?) {
        if (listener === from) _now.value = value
    }

    internal fun parse(packet: String, receivedAtMs: Long): LyricNow? {
        val parts = packet.split("|", limit = 5)
        if (parts.size < 5 || parts[0] != "NOW") return null
        val position = parts[1].toLongOrNull() ?: return null
        val start = parts[2].toLongOrNull() ?: return null
        val end = parts[3].toLongOrNull() ?: return null
        val line = parseLine(parts[4], start, end) ?: return null
        return LyricNow(line, position, receivedAtMs)
    }

    /** [words] may carry word times: "<00:12.30>Hello <00:12.90>world". Null when there is nothing to show. */
    internal fun parseLine(words: String, startMs: Long, endMs: Long): LyricLine? {
        val text = StringBuilder()
        val marks = ArrayList<LyricLine.Mark>()
        fun append(piece: String) {
            for (c in piece) {
                val space = c.isWhitespace()
                if (space && (text.isEmpty() || text.last() == ' ')) continue
                text.append(if (space) ' ' else c)
            }
        }
        var at = 0
        for (tag in WORD_TIME.findAll(words)) {
            append(words.substring(at, tag.range.first))
            val ms = tag.groupValues[1].toLong() * 60_000L + (tag.groupValues[2].toDouble() * 1000.0 + 0.5).toLong()
            if (marks.isEmpty() || ms >= marks.last().ms) marks += LyricLine.Mark(text.length, ms)
            at = tag.range.last + 1
        }
        append(words.substring(at))
        val shown = text.toString().trimEnd().take(MAX_LINE_CHARS)
        if (shown.none { it.isLetterOrDigit() }) return null
        return LyricLine(shown, startMs, endMs, marks.map { it.copy(charIndex = it.charIndex.coerceAtMost(shown.length)) })
    }

    private class Listener : Thread("island-lyrics-udp") {
        @Volatile private var closed = false
        @Volatile private var socket: DatagramSocket? = null

        init {
            isDaemon = true
        }

        fun close() {
            closed = true
            socket?.close()
        }

        override fun run() {
            while (!closed) {
                try {
                    DatagramSocket(null).use { s ->
                        socket = s
                        // Closed in the instant before the line above: nobody else will close this socket.
                        if (closed) return
                        s.reuseAddress = true
                        s.bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), UDP_PORT))
                        val buf = ByteArray(8192)
                        val packet = DatagramPacket(buf, buf.size)
                        while (!closed) {
                            packet.length = buf.size
                            s.receive(packet)
                            val message = String(buf, 0, packet.length, Charsets.UTF_8)
                            publish(this, parse(message, SystemClock.uptimeMillis()))
                        }
                    }
                } catch (e: java.io.IOException) {
                    if (closed) return
                    AppLogRecorder.w("IslandLyrics", "UDP stopped: ${e.message}")
                    try {
                        sleep(RETRY_MS)
                    } catch (_: InterruptedException) {
                        return
                    }
                }
            }
        }
    }
}
