package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun `sanitizes illegal chars, path traversal, and rtl overrides`() {
        val cleaned = FilenameSanitizer.sanitizeBaseName("../evil:video*name?\"\u202E<test>|")
        assertTrue(!cleaned.contains(".."))
        assertTrue(!cleaned.contains("/"))
        assertTrue(!cleaned.contains("\\"))
        assertTrue(!cleaned.contains(":"))
        assertTrue(!cleaned.contains("\u202E"))
        assertEquals("evil video name test", cleaned)
    }

    @Test
    fun `handles empty and reserved names safely`() {
        assertEquals("video", FilenameSanitizer.sanitizeBaseName("   "))
        assertEquals("video", FilenameSanitizer.sanitizeBaseName(null))
        assertEquals("audio", FilenameSanitizer.sanitizeBaseName("...", fallbackPrefix = "audio"))
        assertEquals("video_CON", FilenameSanitizer.sanitizeBaseName("CON"))
    }

    @Test
    fun `builds safe filename with optional quality tag`() {
        assertEquals(
            "My Clip_720p.mp4",
            FilenameSanitizer.buildFileName("My Clip", "mp4", qualityTag = "720p")
        )
        assertEquals(
            "Podcast Episode.mp3",
            FilenameSanitizer.buildFileName("Podcast Episode", ".MP3")
        )
    }

    @Test
    fun `resolves filename collisions case-insensitively`() {
        val existing = setOf("demo.mp4", "DEMO (1).mp4")
        assertEquals("demo (2).mp4", FilenameSanitizer.resolveUniqueName("demo.mp4", existing))
        assertEquals("other.mp4", FilenameSanitizer.resolveUniqueName("other.mp4", existing))
    }

    @Test
    fun `maps extensions to proper MIME types`() {
        assertEquals("video/mp4", FilenameSanitizer.mimeTypeForExtension("mp4"))
        assertEquals("video/webm", FilenameSanitizer.mimeTypeForExtension(".WEBM"))
        assertEquals("audio/mp4", FilenameSanitizer.mimeTypeForExtension("m4a"))
        assertEquals("audio/mpeg", FilenameSanitizer.mimeTypeForExtension("mp3"))
    }

    @Test
    fun `formats speed and eta accurately`() {
        assertNull(FilenameSanitizer.formatSpeed(null))
        assertNull(FilenameSanitizer.formatSpeed(0.0))
        assertEquals("1.0 MB/s", FilenameSanitizer.formatSpeed(1024.0 * 1024.0))
        assertNull(FilenameSanitizer.formatEta(null))
        assertEquals("01:30", FilenameSanitizer.formatEta(90))
    }
}
