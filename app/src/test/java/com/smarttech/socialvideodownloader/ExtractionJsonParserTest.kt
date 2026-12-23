package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.domain.model.ExtractionWarning
import com.smarttech.socialvideodownloader.domain.model.FormatCategory
import com.smarttech.socialvideodownloader.python.ExtractionJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionJsonParserTest {

    @Test
    fun `parses valid response and categorizes formats accurately`() {
        val json = """
            {
              "success": true,
              "title": "Sample Video",
              "thumbnail": "https://example.com/thumb.jpg",
              "duration": 205,
              "uploader": "Example Channel",
              "extractor": "Example",
              "warnings": ["JS_RUNTIME_UNAVAILABLE"],
              "engine": {
                "python_version": "3.11.9",
                "yt_dlp_available": true,
                "yt_dlp_version": "2026.12.12",
                "ejs_available": true,
                "certifi_available": true,
                "js_runtime_available": false
              },
              "formats": [
                {
                  "format_id": "22",
                  "ext": "mp4",
                  "height": 720,
                  "width": 1280,
                  "filesize": 25000000,
                  "is_approx_filesize": false,
                  "vcodec": "avc1.64001F",
                  "acodec": "mp4a.40.2",
                  "format_note": "720p"
                },
                {
                  "format_id": "137",
                  "ext": "mp4",
                  "height": 1080,
                  "width": 1920,
                  "filesize": 45000000,
                  "is_approx_filesize": true,
                  "vcodec": "avc1.640028",
                  "acodec": "none",
                  "format_note": "1080p",
                  "fps": 30.0
                },
                {
                  "format_id": "140",
                  "ext": "m4a",
                  "height": null,
                  "width": null,
                  "filesize": null,
                  "vcodec": "none",
                  "acodec": "mp4a.40.2",
                  "abr": 128.0
                }
              ]
            }
        """.trimIndent()

        val result = ExtractionJsonParser.parseExtractionResponse(json)
        assertTrue(result is ExtractionResult.Success)
        val info = (result as ExtractionResult.Success).videoInfo

        assertEquals("Sample Video", info.title)
        assertEquals("https://example.com/thumb.jpg", info.thumbnailUrl)
        assertEquals(205L, info.durationSeconds)
        assertEquals("Example Channel", info.uploader)
        assertEquals("Example", info.extractor)
        assertEquals(listOf(ExtractionWarning.JS_RUNTIME_UNAVAILABLE), info.warnings)

        assertEquals(1, info.videoWithAudioFormats.size)
        assertEquals("22", info.videoWithAudioFormats.first().formatId)
        assertEquals(FormatCategory.VIDEO_AND_AUDIO, info.videoWithAudioFormats.first().category)

        assertEquals(1, info.videoOnlyFormats.size)
        val videoOnly = info.videoOnlyFormats.first()
        assertEquals("137", videoOnly.formatId)
        assertEquals(FormatCategory.VIDEO_ONLY, videoOnly.category)
        assertTrue(videoOnly.requiresAudioMerge)
        assertTrue(videoOnly.isApproxFilesize)
        assertNull(videoOnly.acodec)

        assertEquals(1, info.audioOnlyFormats.size)
        val audioOnly = info.audioOnlyFormats.first()
        assertEquals("140", audioOnly.formatId)
        assertEquals(FormatCategory.AUDIO_ONLY, audioOnly.category)
        assertNull(audioOnly.filesizeBytes) // never invents missing size
        assertNull(audioOnly.height)        // never invents missing resolution
    }

    @Test
    fun `rejects empty format list as UNSUPPORTED_FORMAT`() {
        val json = """
            {
              "success": true,
              "title": "No Playable Formats",
              "extractor": "Example",
              "formats": []
            }
        """.trimIndent()

        val result = ExtractionJsonParser.parseExtractionResponse(json)
        assertTrue(result is ExtractionResult.Error)
        assertEquals(ExtractionErrorCode.UNSUPPORTED_FORMAT, (result as ExtractionResult.Error).code)
    }

    @Test
    fun `rejects missing title and formats as MISSING_METADATA`() {
        val json = """
            {
              "success": true,
              "title": "",
              "formats": []
            }
        """.trimIndent()

        val result = ExtractionJsonParser.parseExtractionResponse(json)
        assertTrue(result is ExtractionResult.Error)
        assertEquals(ExtractionErrorCode.MISSING_METADATA, (result as ExtractionResult.Error).code)
    }

    @Test
    fun `maps structured error codes properly`() {
        val timeoutJson = """
            {"success": false, "error_code": "EXTRACTION_TIMEOUT", "error": "Timed out", "retryable": true}
        """.trimIndent()
        val parsed = ExtractionJsonParser.parseExtractionResponse(timeoutJson) as ExtractionResult.Error
        assertEquals(ExtractionErrorCode.EXTRACTION_TIMEOUT, parsed.code)
        assertTrue(parsed.retryable)

        val jsJson = """
            {"success": false, "error_code": "JS_RUNTIME_UNAVAILABLE", "error": "No JS runtime"}
        """.trimIndent()
        val parsedJs = ExtractionJsonParser.parseExtractionResponse(jsJson) as ExtractionResult.Error
        assertEquals(ExtractionErrorCode.JS_RUNTIME_UNAVAILABLE, parsedJs.code)
    }

    @Test
    fun `handles malformed and blank json safely`() {
        val malformed = ExtractionJsonParser.parseExtractionResponse("{not-valid-json")
        assertTrue(malformed is ExtractionResult.Error)
        assertEquals(ExtractionErrorCode.JSON_PARSE_ERROR, (malformed as ExtractionResult.Error).code)

        val blank = ExtractionJsonParser.parseExtractionResponse("   ")
        assertTrue(blank is ExtractionResult.Error)
        assertEquals(ExtractionErrorCode.JSON_PARSE_ERROR, (blank as ExtractionResult.Error).code)
    }

    @Test
    fun `drops unsafe non-http thumbnail urls`() {
        val json = """
            {
              "success": true,
              "title": "Test",
              "thumbnail": "file:///etc/passwd",
              "extractor": "Test",
              "formats": [
                {"format_id": "1", "ext": "mp4", "vcodec": "avc1", "acodec": "mp4a"}
              ]
            }
        """.trimIndent()
        val info = (ExtractionJsonParser.parseExtractionResponse(json) as ExtractionResult.Success).videoInfo
        assertNull(info.thumbnailUrl)
    }

    @Test
    fun `parses engine status json`() {
        val json = """
            {
              "python_version": "3.11.2",
              "yt_dlp_available": true,
              "yt_dlp_version": "2026.12.12",
              "ejs_available": true,
              "certifi_available": true,
              "js_runtime_available": false,
              "js_runtime": null
            }
        """.trimIndent()
        val status = ExtractionJsonParser.parseEngineStatus(json)
        assertEquals("3.11.2", status.pythonVersion)
        assertTrue(status.ytDlpAvailable)
        assertEquals("2026.12.12", status.ytDlpVersion)
        assertTrue(status.ejsAvailable)
        assertTrue(status.certifiAvailable)
        assertEquals(false, status.jsRuntimeAvailable)
    }
}
