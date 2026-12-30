package com.mediasaver.core.common

import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.BackupMediaKey
import com.mediasaver.core.model.BackupPlaylist
import com.mediasaver.core.model.LibraryBackupPayload
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.ThemeMode
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin strict JSON encoder/decoder for offline library backups.
 * Enforces size, depth, node count, and schema version limits with zero Android dependencies.
 */
object LibraryBackupCodec {

    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
    private const val MAX_DEPTH = 16
    private const val MAX_NODES = 100_000
    private const val MAX_PLAYLISTS = 500
    private const val MAX_ITEMS_PER_LIST = 5_000
    private const val MAX_NAME_LENGTH = 60

    fun encode(payload: LibraryBackupPayload): String = buildString(1024) {
        val s = payload.settings
        append("{\n")
        append("  \"schemaVersion\": ").append(payload.schemaVersion).append(",\n")
        append("  \"exportedAtEpochMs\": ").append(payload.exportedAtEpochMs).append(",\n")
        append("  \"settings\": {\n")
        append("    \"preferredQuality\": ").append(quote(s.preferredQuality)).append(",\n")
        append("    \"maxConcurrentDownloads\": ").append(s.maxConcurrentDownloads.coerceIn(1, 5)).append(",\n")
        append("    \"wifiOnlyDownload\": ").append(s.wifiOnlyDownload).append(",\n")
        append("    \"maxDownloadSizeMb\": ").append(s.maxDownloadSizeMb.coerceIn(50, 2048)).append(",\n")
        append("    \"saveDownloadHistory\": ").append(s.saveDownloadHistory).append(",\n")
        append("    \"autoDeleteTempFiles\": ").append(s.autoDeleteTempFiles).append(",\n")
        append("    \"themeMode\": ").append(quote(s.themeMode.name)).append(",\n")
        append("    \"languageCode\": ").append(quote(s.languageCode)).append(",\n")
        append("    \"nightScheduleEnabled\": ").append(s.nightScheduleEnabled).append(",\n")
        append("    \"nightStartHour\": ").append(s.nightStartHour.mod(24)).append(",\n")
        append("    \"nightEndHour\": ").append(s.nightEndHour.mod(24)).append(",\n")
        append("    \"appLockEnabled\": ").append(s.appLockEnabled).append("\n")
        append("  },\n")
        append("  \"favoriteKeys\": ")
        appendMediaKeyList(payload.favoriteKeys)
        append(",\n")
        append("  \"playlists\": [")
        payload.playlists.forEachIndexed { idx, playlist ->
            if (idx > 0) append(",")
            append("\n    {\n")
            append("      \"name\": ").append(quote(playlist.name.trim().take(MAX_NAME_LENGTH))).append(",\n")
            append("      \"items\": ")
            appendMediaKeyList(playlist.items)
            append("\n    }")
        }
        if (payload.playlists.isNotEmpty()) append("\n  ")
        append("]\n")
        append("}")
    }

    fun decode(rawJson: String): Result<LibraryBackupPayload> = runCatching {
        val byteLen = rawJson.toByteArray(StandardCharsets.UTF_8).size
        require(byteLen in 2..MAX_BACKUP_BYTES) { "Backup file size is invalid." }

        val root = StrictJsonReader(rawJson).parseRoot() as? Map<*, *>
            ?: throw IllegalArgumentException("Backup root must be a JSON object.")

        val version = (root["schemaVersion"] as? Number)?.toInt()
            ?: throw IllegalArgumentException("Missing backup schemaVersion.")
        require(version == LibraryBackupPayload.CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schema version: $version"
        }

        val exportedAt = (root["exportedAtEpochMs"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
        val settingsObj = root["settings"] as? Map<*, *>
            ?: throw IllegalArgumentException("Missing settings section in backup.")

        val settings = AppSettings(
            preferredQuality = (settingsObj["preferredQuality"] as? String)
                ?.takeIf { it in ALLOWED_QUALITIES } ?: "720p",
            maxConcurrentDownloads = (settingsObj["maxConcurrentDownloads"] as? Number)
                ?.toInt()?.coerceIn(1, 5) ?: 3,
            wifiOnlyDownload = settingsObj["wifiOnlyDownload"] as? Boolean ?: false,
            maxDownloadSizeMb = (settingsObj["maxDownloadSizeMb"] as? Number)
                ?.toInt()?.coerceIn(50, 2048) ?: 2048,
            saveDownloadHistory = settingsObj["saveDownloadHistory"] as? Boolean ?: true,
            autoDeleteTempFiles = settingsObj["autoDeleteTempFiles"] as? Boolean ?: true,
            themeMode = (settingsObj["themeMode"] as? String)
                ?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            languageCode = (settingsObj["languageCode"] as? String)
                ?.trim()?.lowercase()?.takeIf { it in ALLOWED_LANGUAGES } ?: "",
            nightScheduleEnabled = settingsObj["nightScheduleEnabled"] as? Boolean ?: false,
            nightStartHour = ((settingsObj["nightStartHour"] as? Number)?.toInt() ?: 0).mod(24),
            nightEndHour = ((settingsObj["nightEndHour"] as? Number)?.toInt() ?: 6).mod(24),
            appLockEnabled = settingsObj["appLockEnabled"] as? Boolean ?: false
        )

        val favoriteKeys = decodeMediaKeyList(root["favoriteKeys"])
        val rawPlaylists = root["playlists"] as? List<*> ?: emptyList<Any?>()
        val playlists = rawPlaylists.take(MAX_PLAYLISTS).mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val name = (obj["name"] as? String)?.trim()?.take(MAX_NAME_LENGTH)
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            BackupPlaylist(
                name = name,
                items = decodeMediaKeyList(obj["items"])
            )
        }

        LibraryBackupPayload(
            schemaVersion = version,
            exportedAtEpochMs = exportedAt,
            settings = settings,
            favoriteKeys = favoriteKeys,
            playlists = playlists
        )
    }

    private fun StringBuilder.appendMediaKeyList(keys: List<BackupMediaKey>) {
        append("[")
        keys.forEachIndexed { idx, key ->
            if (idx > 0) append(", ")
            append("{\"url\": ").append(quote(key.url))
                .append(", \"platform\": ").append(quote(key.platform.name))
                .append(", \"mediaId\": ").append(quote(key.mediaId))
                .append("}")
        }
        append("]")
    }

    private fun decodeMediaKeyList(raw: Any?): List<BackupMediaKey> {
        val list = raw as? List<*> ?: return emptyList()
        return list.take(MAX_ITEMS_PER_LIST).mapNotNull { element ->
            val obj = element as? Map<*, *> ?: return@mapNotNull null
            val url = (obj["url"] as? String)?.trim()?.takeIf(::isSafeBackupUrl) ?: return@mapNotNull null
            val platform = (obj["platform"] as? String)?.let(PlatformId::fromString) ?: return@mapNotNull null
            val mediaId = (obj["mediaId"] as? String)?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= 256 } ?: return@mapNotNull null
            BackupMediaKey(url = url, platform = platform, mediaId = mediaId)
        }
    }

    private fun isSafeBackupUrl(url: String): Boolean {
        if (url.isEmpty() || url.length > UrlValidator.MAX_URL_LENGTH) return false
        if (url.any { it < ' ' }) return false
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("content://")
    }

    private fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch < ' ') {
                        append(String.format("\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    private val ALLOWED_QUALITIES = setOf("1080p", "720p", "480p", "360p")
    private val ALLOWED_LANGUAGES = setOf("", "en", "sw")

    private class StrictJsonReader(private val input: String) {
        private var pos = 0
        private var nodes = 0

        fun parseRoot(): Any? {
            val value = parseValue(0)
            skipWhitespace()
            if (pos != input.length) fail("Trailing characters in backup JSON.")
            return value
        }

        private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

        private fun skipWhitespace() {
            while (pos < input.length && input[pos] in " \t\r\n") pos++
        }

        private fun consume(expected: Char): Boolean {
            if (input.getOrNull(pos) != expected) return false
            pos++
            return true
        }

        private fun parseValue(depth: Int): Any? {
            if (++nodes > MAX_NODES) fail("Backup JSON exceeds max node limit.")
            if (depth > MAX_DEPTH) fail("Backup JSON nesting exceeds max depth.")
            skipWhitespace()
            return when (input.getOrNull(pos)) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (consume('}')) return map
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                if (!consume(':')) fail("Expected ':' in JSON object.")
                if (map.containsKey(key)) fail("Duplicate JSON key: $key")
                map[key] = parseValue(depth)
                skipWhitespace()
                if (consume('}')) return map
                if (!consume(',')) fail("Expected ',' or '}' in JSON object.")
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (consume(']')) return list
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                if (consume(']')) return list
                if (!consume(',')) fail("Expected ',' or ']' in JSON array.")
            }
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!input.startsWith(word, pos)) fail("Invalid JSON literal.")
            pos += word.length
            return value
        }

        private fun parseString(): String {
            if (!consume('"')) fail("Expected JSON string.")
            return buildString {
                while (pos < input.length) {
                    val ch = input[pos++]
                    when {
                        ch == '"' -> return@buildString
                        ch < ' ' -> fail("Control character inside JSON string.")
                        ch != '\\' -> append(ch)
                        else -> when (val esc = input.getOrNull(pos++)) {
                            '"', '\\', '/' -> append(esc)
                            'b' -> append('\b')
                            'f' -> append('\u000C')
                            'n' -> append('\n')
                            'r' -> append('\r')
                            't' -> append('\t')
                            'u' -> {
                                var code = 0
                                repeat(4) {
                                    val digit = input.getOrNull(pos++)?.digitToIntOrNull(16)
                                        ?: fail("Invalid unicode escape in JSON string.")
                                    code = (code shl 4) or digit
                                }
                                append(code.toChar())
                            }
                            else -> fail("Invalid escape sequence in JSON string.")
                        }
                    }
                }
                fail("Unterminated JSON string.")
            }
        }

        private fun parseNumber(): Number {
            val match = NUMBER_REGEX.matchAt(input, pos) ?: fail("Invalid JSON number.")
            pos = match.range.last + 1
            return match.value.toLongOrNull() ?: match.value.toDoubleOrNull()
                ?: fail("Number out of range in JSON.")
        }

        private companion object {
            val NUMBER_REGEX = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")
        }
    }
}
