package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.utils.MetadataFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataFormattersTest {

    @Test
    fun `formats durations accurately and returns null for missing`() {
        assertNull(MetadataFormatters.formatDuration(null))
        assertNull(MetadataFormatters.formatDuration(-5))
        assertEquals("00:00", MetadataFormatters.formatDuration(0))
        assertEquals("03:25", MetadataFormatters.formatDuration(205))
        assertEquals("1:05:09", MetadataFormatters.formatDuration(3909))
    }

    @Test
    fun `formats file sizes honestly without fabricating missing values`() {
        assertNull(MetadataFormatters.formatFileSize(null))
        assertNull(MetadataFormatters.formatFileSize(0))
        assertEquals("512 B", MetadataFormatters.formatFileSize(512))
        assertEquals("10 KB", MetadataFormatters.formatFileSize(10_240))
        assertEquals("23.8 MB", MetadataFormatters.formatFileSize(25_000_000))
        assertEquals("1.50 GB", MetadataFormatters.formatFileSize(1_610_612_736))
    }

    @Test
    fun `formats resolution only when present`() {
        assertEquals(
            "720p (1280×720)",
            MetadataFormatters.formatResolution(
                VideoFormat(formatId = "22", ext = "mp4", width = 1280, height = 720)
            )
        )
        assertEquals(
            "1080p",
            MetadataFormatters.formatResolution(
                VideoFormat(formatId = "137", ext = "mp4", height = 1080)
            )
        )
        assertNull(
            MetadataFormatters.formatResolution(
                VideoFormat(formatId = "140", ext = "m4a")
            )
        )
    }

    @Test
    fun `maps codecs to human readable labels`() {
        assertEquals("H.264", MetadataFormatters.shortCodecName("avc1.64001F"))
        assertEquals("AAC", MetadataFormatters.shortCodecName("mp4a.40.2"))
        assertEquals("VP9", MetadataFormatters.shortCodecName("vp09.00.31.08"))
        assertEquals("AV1", MetadataFormatters.shortCodecName("av01.0.05M.08"))
        assertEquals("Opus", MetadataFormatters.shortCodecName("opus"))
        assertNull(MetadataFormatters.shortCodecName("none"))
    }
}
