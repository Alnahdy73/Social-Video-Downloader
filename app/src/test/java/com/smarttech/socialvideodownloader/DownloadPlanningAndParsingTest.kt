package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.DownloadFormatMode
import com.smarttech.socialvideodownloader.domain.model.DownloadStatus
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.domain.model.VideoFormat
import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import com.smarttech.socialvideodownloader.downloader.engine.DownloadFormatPlanner
import com.smarttech.socialvideodownloader.downloader.engine.DownloadJsonParser
import com.smarttech.socialvideodownloader.downloader.engine.PythonDownloadOutcome
import com.smarttech.socialvideodownloader.downloader.ffmpeg.FFmpegStreamMuxer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanningAndParsingTest {

    @Test
    fun `builds format expressions and dedupe keys properly`() {
        val vProg = VideoFormat(formatId = "22", ext = "mp4", height = 720, vcodec = "avc1", acodec = "mp4a")
        val vOnly = VideoFormat(formatId = "137", ext = "mp4", height = 1080, vcodec = "avc1")
        val audio = VideoFormat(formatId = "140", ext = "m4a", acodec = "mp4a", abrKbps = 128.0)

        assertEquals("22", DownloadFormatPlanner.buildFormatExpression(DownloadFormatMode.PROGRESSIVE, vProg, "mp4"))
        assertEquals("137", DownloadFormatPlanner.buildFormatExpression(DownloadFormatMode.VIDEO_AUDIO_PAIR, vOnly, "mp4"))
        assertEquals("140", DownloadFormatPlanner.buildFormatExpression(DownloadFormatMode.AUDIO_ONLY, audio, "m4a"))

        assertEquals(MediaDestination.MUSIC, DownloadFormatPlanner.defaultDestinationFor(DownloadFormatMode.AUDIO_ONLY))
        assertEquals(MediaDestination.MOVIES, DownloadFormatPlanner.defaultDestinationFor(DownloadFormatMode.PROGRESSIVE))

        val k1 = DownloadFormatPlanner.buildDedupeKey("https://example.com/v", DownloadFormatMode.PROGRESSIVE, "22", null, "mp4")
        val k2 = DownloadFormatPlanner.buildDedupeKey("https://example.com/v", DownloadFormatMode.VIDEO_AUDIO_PAIR, "137", "140", "mp4")
        assertNotEquals(k1, k2)
    }

    @Test
    fun `suggests container-compatible audio stream for adaptive pairing`() {
        val m4a = VideoFormat(formatId = "140", ext = "m4a", acodec = "mp4a.40.2", abrKbps = 128.0)
        val opus = VideoFormat(formatId = "251", ext = "webm", acodec = "opus", abrKbps = 160.0)
        val info = VideoInfo(
            title = "Adaptive",
            thumbnailUrl = null,
            durationSeconds = 120,
            uploader = null,
            extractor = "Example",
            formats = listOf(m4a, opus)
        )

        assertEquals("140", DownloadFormatPlanner.suggestBestAudioFormat(info, "mp4")?.formatId)
        assertEquals("251", DownloadFormatPlanner.suggestBestAudioFormat(info, "webm")?.formatId)
    }

    @Test
    fun `checks MP4 stream copy compatibility and builds FFmpeg args`() {
        assertTrue(DownloadFormatPlanner.isMp4StreamCopyCompatible("avc1.640028", "mp4a.40.2"))
        assertFalse(DownloadFormatPlanner.isMp4StreamCopyCompatible("vp09.00", "opus"))

        val copyArgs = FFmpegStreamMuxer.buildMuxArgs("v.mp4", "a.m4a", "out.mp4", "mp4", transcodeAudioToAac = false)
        assertTrue(copyArgs.contains("-c"))
        assertTrue(copyArgs.contains("copy"))
        assertTrue(copyArgs.contains("+faststart"))

        val fallbackArgs = FFmpegStreamMuxer.buildMuxArgs("v.mp4", "a.webm", "out.mp4", "mp4", transcodeAudioToAac = true)
        assertTrue(fallbackArgs.contains("aac"))
        assertTrue(fallbackArgs.contains("192k"))
    }

    @Test
    fun `parses throttled progress update json and clamps percent`() {
        val json = """
            {
              "task_id": "t-1",
              "stage": "DOWNLOADING",
              "stream_role": "video",
              "percent": 112.5,
              "downloaded_bytes": 5242880,
              "total_bytes": 10485760,
              "speed_bps": 1048576.0,
              "eta_seconds": 5
            }
        """.trimIndent()

        val update = DownloadJsonParser.parseProgress(json)!!
        assertEquals("t-1", update.taskId)
        assertEquals(DownloadStatus.DOWNLOADING, update.stage)
        assertEquals("video", update.streamRole)
        assertEquals(100f, update.percent, 0.01f)
        assertEquals(5242880L, update.downloadedBytes)
        assertEquals(10485760L, update.totalBytes)
        assertEquals(5L, update.etaSeconds)
    }

    @Test
    fun `parses completed, paused, cancelled, and failed Python outcomes`() {
        val downloadedPair = DownloadJsonParser.parseOutcome(
            """{"success":true,"status":"DOWNLOADED","video_path":"/tmp/v.mp4","audio_path":"/tmp/a.m4a","downloaded_bytes":1000,"total_bytes":1000}"""
        )
        assertTrue(downloadedPair is PythonDownloadOutcome.Downloaded)
        val dp = downloadedPair as PythonDownloadOutcome.Downloaded
        assertEquals("/tmp/v.mp4", dp.videoPath)
        assertEquals("/tmp/a.m4a", dp.audioPath)

        val paused = DownloadJsonParser.parseOutcome(
            """{"success":false,"status":"PAUSED","downloaded_bytes":400,"total_bytes":1000,"can_resume":true}"""
        )
        assertTrue(paused is PythonDownloadOutcome.Paused)
        assertTrue((paused as PythonDownloadOutcome.Paused).canResume)

        val cancelled = DownloadJsonParser.parseOutcome(
            """{"success":false,"status":"CANCELLED","downloaded_bytes":0}"""
        )
        assertTrue(cancelled is PythonDownloadOutcome.Cancelled)

        val failed = DownloadJsonParser.parseOutcome(
            """{"success":false,"status":"FAILED","error_code":"INSUFFICIENT_STORAGE","error":"Disk full","can_resume":false}"""
        )
        assertTrue(failed is PythonDownloadOutcome.Failed)
        val ff = failed as PythonDownloadOutcome.Failed
        assertEquals(DownloadErrorCode.INSUFFICIENT_STORAGE, ff.code)
        assertFalse(ff.canResume)

        val malformed = DownloadJsonParser.parseOutcome("{bad")
        assertTrue(malformed is PythonDownloadOutcome.Failed)
        assertNull((malformed as PythonDownloadOutcome.Failed).totalBytes)
    }
}
