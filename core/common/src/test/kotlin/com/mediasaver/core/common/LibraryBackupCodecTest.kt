package com.mediasaver.core.common

import com.mediasaver.core.model.AppSettings
import com.mediasaver.core.model.BackupMediaKey
import com.mediasaver.core.model.BackupPlaylist
import com.mediasaver.core.model.LibraryBackupPayload
import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBackupCodecTest {

    @Test
    fun `encode and decode round-trips settings, favorites, and playlists while omitting SAF URIs`() {
        val original = LibraryBackupPayload(
            exportedAtEpochMs = 1_767_123_456_000L,
            settings = AppSettings(
                preferredQuality = "1080p",
                downloadDirectoryUri = "content://secret/dir",
                maxConcurrentDownloads = 4,
                wifiOnlyDownload = true,
                maxDownloadSizeMb = 500,
                whatsappStatusUri = "content://secret/wa",
                whatsappBusinessStatusUri = "content://secret/wab",
                saveDownloadHistory = true,
                autoDeleteTempFiles = true,
                themeMode = ThemeMode.AMOLED,
                languageCode = "sw",
                nightScheduleEnabled = true,
                nightStartHour = 23,
                nightEndHour = 5
            ),
            favoriteKeys = listOf(
                BackupMediaKey("https://www.youtube.com/watch?v=abc", PlatformId.YOUTUBE, "abc")
            ),
            playlists = listOf(
                BackupPlaylist(
                    name = "Mihadhara \"2026\"\nMpya",
                    items = listOf(
                        BackupMediaKey("https://www.youtube.com/watch?v=abc", PlatformId.YOUTUBE, "abc"),
                        BackupMediaKey("content://media/external/video/42", PlatformId.WHATSAPP, "wa_42")
                    )
                )
            )
        )

        val json = LibraryBackupCodec.encode(original)
        assertFalse(json.contains("content://secret/wa"))
        assertFalse(json.contains("content://secret/dir"))

        val decoded = LibraryBackupCodec.decode(json).getOrThrow()
        assertEquals(LibraryBackupPayload.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(original.exportedAtEpochMs, decoded.exportedAtEpochMs)
        assertEquals("1080p", decoded.settings.preferredQuality)
        assertEquals(4, decoded.settings.maxConcurrentDownloads)
        assertTrue(decoded.settings.wifiOnlyDownload)
        assertEquals(500, decoded.settings.maxDownloadSizeMb)
        assertEquals(ThemeMode.AMOLED, decoded.settings.themeMode)
        assertEquals("sw", decoded.settings.languageCode)
        assertTrue(decoded.settings.nightScheduleEnabled)
        assertEquals(23, decoded.settings.nightStartHour)
        assertEquals(5, decoded.settings.nightEndHour)
        assertNull(decoded.settings.whatsappStatusUri)
        assertNull(decoded.settings.downloadDirectoryUri)
        assertEquals(1, decoded.favoriteKeys.size)
        assertEquals(1, decoded.playlists.size)
        assertEquals(2, decoded.playlists.first().items.size)
        assertEquals("Mihadhara \"2026\"\nMpya", decoded.playlists.first().name)
    }

    @Test
    fun `decode rejects unsupported schema version, unsafe URLs, and malformed JSON`() {
        val wrongVersion = """{"schemaVersion":99,"settings":{}}"""
        assertTrue(LibraryBackupCodec.decode(wrongVersion).isFailure)

        assertTrue(LibraryBackupCodec.decode("{not json").isFailure)
        assertTrue(LibraryBackupCodec.decode("").isFailure)

        val unsafeEntries = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 100,
              "settings": {"preferredQuality": "720p"},
              "favoriteKeys": [
                {"url": "javascript:alert(1)", "platform": "YOUTUBE", "mediaId": "bad1"},
                {"url": "file:///etc/passwd", "platform": "YOUTUBE", "mediaId": "bad2"},
                {"url": "https://www.youtube.com/watch?v=ok", "platform": "YOUTUBE", "mediaId": "ok1"}
              ],
              "playlists": []
            }
        """.trimIndent()
        val parsed = LibraryBackupCodec.decode(unsafeEntries).getOrThrow()
        assertEquals(listOf("ok1"), parsed.favoriteKeys.map { it.mediaId })
        assertFalse(parsed.settings.appLockEnabled)
    }

    @Test
    fun `decode preserves optional appLockEnabled when present and defaults false for older backups`() {
        val withLock = LibraryBackupCodec.encode(
            LibraryBackupPayload(
                exportedAtEpochMs = 500L,
                settings = AppSettings(appLockEnabled = true),
                favoriteKeys = emptyList(),
                playlists = emptyList()
            )
        )
        assertTrue(LibraryBackupCodec.decode(withLock).getOrThrow().settings.appLockEnabled)
    }
}
