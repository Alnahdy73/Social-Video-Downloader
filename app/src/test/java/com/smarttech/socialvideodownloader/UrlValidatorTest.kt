package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.utils.UrlValidationError
import com.smarttech.socialvideodownloader.utils.UrlValidationResult
import com.smarttech.socialvideodownloader.utils.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun `valid https url passes and trims whitespace`() {
        val result = UrlValidator.validate("  https://vimeo.com/76979871  ")
        assertTrue(result is UrlValidationResult.Valid)
        val valid = result as UrlValidationResult.Valid
        assertEquals("https://vimeo.com/76979871", valid.normalizedUrl)
        assertTrue(valid.isHttps)
    }

    @Test
    fun `valid http url passes with isHttps false`() {
        val result = UrlValidator.validate("http://example.com/video.mp4")
        assertTrue(result is UrlValidationResult.Valid)
        assertFalse((result as UrlValidationResult.Valid).isHttps)
    }

    @Test
    fun `blank and null urls return EMPTY error`() {
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.EMPTY),
            UrlValidator.validate("")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.EMPTY),
            UrlValidator.validate("   ")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.EMPTY),
            UrlValidator.validate(null)
        )
    }

    @Test
    fun `unsupported schemes are rejected`() {
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME),
            UrlValidator.validate("ftp://example.com/video.mp4")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME),
            UrlValidator.validate("file:///sdcard/video.mp4")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME),
            UrlValidator.validate("javascript:alert(1)")
        )
    }

    @Test
    fun `private and local hosts are rejected`() {
        listOf(
            "http://127.0.0.1/video",
            "http://192.168.1.10/video",
            "http://10.0.0.5/video",
            "http://172.16.0.2/video",
            "http://169.254.169.254/latest/meta-data",
            "http://router.local/stream"
        ).forEach { url ->
            assertEquals(
                "Expected rejection for $url",
                UrlValidationResult.Invalid(UrlValidationError.PRIVATE_OR_LOCAL_HOST),
                UrlValidator.validate(url)
            )
        }
    }

    @Test
    fun `malformed or bare hostnames are rejected`() {
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.MALFORMED),
            UrlValidator.validate("https://localhost/video")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME),
            UrlValidator.validate("not-a-url")
        )
    }

    @Test
    fun `overly long url is rejected`() {
        val longUrl = "https://example.com/" + "a".repeat(UrlValidator.MAX_URL_LENGTH + 1)
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.TOO_LONG),
            UrlValidator.validate(longUrl)
        )
    }

    @Test
    fun `internal whitespace or control characters are rejected`() {
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.CONTAINS_INVALID_CHARS),
            UrlValidator.validate("https://example.com/watch v=1")
        )
        assertEquals(
            UrlValidationResult.Invalid(UrlValidationError.CONTAINS_INVALID_CHARS),
            UrlValidator.validate("https://example.com/watch\nv=1")
        )
    }

    @Test
    fun `sanitizeForLog strips sensitive query parameters and fragments`() {
        val sanitized = UrlValidator.sanitizeForLog(
            "https://example.com/watch?v=123&token=secret_auth_token#chapter2"
        )
        assertEquals("https://example.com", sanitized)
    }

    @Test
    fun `extractFirstUrl extracts public link from TikTok YouTube and Instagram share captions`() {
        assertEquals(
            "https://vm.tiktok.com/ZM1234567/",
            UrlValidator.extractFirstUrl("شاهد هذا المقطع الرائع! https://vm.tiktok.com/ZM1234567/،")
        )
        assertEquals(
            "https://youtube.com/shorts/abcDEF123?si=xyz",
            UrlValidator.extractFirstUrl("Check this Short (https://youtube.com/shorts/abcDEF123?si=xyz).")
        )
        assertEquals(
            "https://www.instagram.com/reel/C9xYz123/",
            UrlValidator.extractFirstUrl("Amazing reel\nhttps://www.instagram.com/reel/C9xYz123/! #video")
        )
    }

    @Test
    fun `extractFirstUrl skips private hosts and returns valid public link or null`() {
        assertEquals(
            "https://vimeo.com/76979871",
            UrlValidator.extractFirstUrl("Local http://192.168.1.1/admin then https://vimeo.com/76979871")
        )
        assertNull(UrlValidator.extractFirstUrl("http://127.0.0.1:8080/video.mp4"))
        assertNull(UrlValidator.extractFirstUrl("Just plain text without any link"))
        assertNull(UrlValidator.extractFirstUrl("   "))
        assertNull(UrlValidator.extractFirstUrl(null))
    }
}
