package com.example.lyrics

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

data class SyncedLyricsResult(
    val title: String,
    val artist: String,
    val lines: List<LyricLine>,
    val source: String,
    val isSynced: Boolean,
    val rawLrc: String
)

object LrcParser {
    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val META_TAG_REGEX = Regex("""^\[(ti|ar|al|by|offset|length|re|ve):.*]$""", RegexOption.IGNORE_CASE)

    fun parseLrc(rawContent: String): List<LyricLine> {
        if (rawContent.isBlank()) return emptyList()
        val parsed = mutableListOf<LyricLine>()

        rawContent.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || META_TAG_REGEX.matches(trimmed)) return@forEach

            val matches = TIME_TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) return@forEach

            val cleanText = TIME_TAG_REGEX.replace(trimmed, "").trim()
            if (cleanText.isBlank()) return@forEach

            matches.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues.getOrNull(3).orEmpty()
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = (minutes * 60_000L) + (seconds * 1_000L) + millis
                parsed.add(LyricLine(timestampMs = totalMs, text = cleanText))
            }
        }
        return parsed.sortedBy { it.timestampMs }
    }

    fun estimateSyncedFromPlainText(plainLyrics: String, durationMs: Long): List<LyricLine> {
        val rawLines = plainLyrics.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (rawLines.isEmpty()) return emptyList()

        val safeDuration = durationMs.coerceAtLeast((rawLines.size * 3500L))
        val introOffsetMs = (safeDuration * 0.05f).toLong().coerceIn(1500L, 8000L)
        val usableDuration = (safeDuration - introOffsetMs).coerceAtLeast(rawLines.size * 2000L)
        val step = usableDuration / rawLines.size.coerceAtLeast(1)

        return rawLines.mapIndexed { idx, line ->
            LyricLine(
                timestampMs = introOffsetMs + (idx * step),
                text = line
            )
        }
    }

    fun serializeLrc(
        lines: List<LyricLine>,
        title: String = "",
        artist: String = ""
    ): String {
        val sb = StringBuilder()
        if (title.isNotBlank()) sb.append("[ti:$title]\n")
        if (artist.isNotBlank()) sb.append("[ar:$artist]\n")
        lines.sortedBy { it.timestampMs }.forEach { line ->
            val text = line.text.trim()
            if (text.isNotEmpty()) {
                sb.append("${formatTimestampTag(line.timestampMs)}$text\n")
            }
        }
        return sb.toString()
    }

    fun formatTimestampTag(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val minutes = (safeMs / 60_000L)
        val seconds = (safeMs % 60_000L) / 1_000L
        val centis = (safeMs % 1_000L) / 10L
        return String.format("[%02d:%02d.%02d]", minutes, seconds, centis)
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs + 150L) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
