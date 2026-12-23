package com.smarttech.socialvideodownloader

import com.smarttech.socialvideodownloader.domain.model.DownloadErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionErrorCode
import com.smarttech.socialvideodownloader.domain.model.ExtractionResult
import com.smarttech.socialvideodownloader.downloader.engine.RetryPolicy
import com.smarttech.socialvideodownloader.python.ExtractionJsonParser
import com.smarttech.socialvideodownloader.utils.ContentBlockReason
import com.smarttech.socialvideodownloader.utils.ContentSafetyFilter
import com.smarttech.socialvideodownloader.utils.ContentSafetyResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSafetyFilterTest {

    @Test
    fun `blocks videos with age limit 18 or above and allows lower age ratings`() {
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.AGE_LIMIT_18_PLUS),
            ContentSafetyFilter.inspectMetadata(ageLimit = 18, extractor = "YouTube", title = "Clip")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.AGE_LIMIT_18_PLUS),
            ContentSafetyFilter.inspectMetadata(ageLimit = 21, extractor = "TikTok", title = "Clip")
        )
        assertEquals(
            ContentSafetyResult.Allowed,
            ContentSafetyFilter.inspectMetadata(ageLimit = 13, extractor = "YouTube", title = "Clip")
        )
    }

    @Test
    fun `blocks known adult extractors and allows standard social platforms`() {
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_EXTRACTOR),
            ContentSafetyFilter.inspectMetadata(extractor = "PornHub", title = "Sample")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_EXTRACTOR),
            ContentSafetyFilter.inspectMetadata(extractor = "XVideos", title = "Sample")
        )
        assertEquals(
            ContentSafetyResult.Allowed,
            ContentSafetyFilter.inspectMetadata(extractor = "TikTok", title = "Cooking recipe")
        )
        assertEquals(
            ContentSafetyResult.Allowed,
            ContentSafetyFilter.inspectMetadata(extractor = "Instagram", title = "Travel vlog")
        )
    }

    @Test
    fun `blocks explicit English and Arabic categories and tags`() {
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY),
            ContentSafetyFilter.inspectMetadata(tags = listOf("travel", "#NSFW", "vlog"))
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY),
            ContentSafetyFilter.inspectMetadata(categories = listOf("Adult"))
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY),
            ContentSafetyFilter.inspectMetadata(tags = listOf("#سكس_عربي"))
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY),
            ContentSafetyFilter.inspectMetadata(categories = listOf("إباحي"))
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY),
            ContentSafetyFilter.inspectMetadata(tags = listOf("18+"))
        )
    }

    @Test
    fun `blocks explicit English and Arabic titles and descriptions including diacritics`() {
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA),
            ContentSafetyFilter.inspectMetadata(title = "Hot XXX porn video full")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA),
            ContentSafetyFilter.inspectMetadata(description = "Watch leaked sex tape now")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA),
            ContentSafetyFilter.inspectMetadata(title = "مَقْطَع سِكْس حصري")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA),
            ContentSafetyFilter.inspectMetadata(description = "محتوى إباحي للبالغين فقط")
        )
        assertEquals(
            ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA),
            ContentSafetyFilter.inspectMetadata(title = "فيديو للكبار فقط 18+")
        )
    }

    @Test
    fun `avoids false positives on innocent English and Arabic words`() {
        val safeSamples = listOf(
            "Essex County documentary class",
            "Data analysis lesson #1",
            "How to pass the exam",
            "تاريخ الجنس البشري وثائقي",
            "شرح تجديد الجنسية والجوازات",
            "رحلة إلى المكسيك وعكس اتجاه السير",
            "أفضل وصفات الطبخ اليومية"
        )
        safeSamples.forEach { text ->
            assertEquals(
                "Expected allowed for: $text",
                ContentSafetyResult.Allowed,
                ContentSafetyFilter.inspectMetadata(
                    ageLimit = 0,
                    extractor = "YouTube",
                    title = text,
                    description = text
                )
            )
        }
    }

    @Test
    fun `parser maps RESTRICTED_ADULT_CONTENT and enforces defense in depth on success payload`() {
        val blockedErrorJson = """
            {"success":false,"error_code":"RESTRICTED_ADULT_CONTENT","error":"Blocked","retryable":false}
        """.trimIndent()
        val parsedErr = ExtractionJsonParser.parseExtractionResponse(blockedErrorJson)
        assertTrue(parsedErr is ExtractionResult.Error)
        assertEquals(ExtractionErrorCode.RESTRICTED_ADULT_CONTENT, (parsedErr as ExtractionResult.Error).code)
        assertFalse(parsedErr.retryable)

        val leakedAdultSuccessJson = """
            {
              "success": true,
              "title": "Normal Title",
              "extractor": "YouTube",
              "age_limit": 18,
              "categories": ["Entertainment"],
              "tags": ["clip"],
              "formats": [{"format_id":"22","ext":"mp4","height":720,"vcodec":"avc1","acodec":"mp4a"}]
            }
        """.trimIndent()
        val parsedBlocked = ExtractionJsonParser.parseExtractionResponse(leakedAdultSuccessJson)
        assertTrue(parsedBlocked is ExtractionResult.Error)
        assertEquals(
            ExtractionErrorCode.RESTRICTED_ADULT_CONTENT,
            (parsedBlocked as ExtractionResult.Error).code
        )
    }

    @Test
    fun `retry policy never retries RESTRICTED_ADULT_CONTENT`() {
        val policy = RetryPolicy()
        assertFalse(policy.isRetryable(DownloadErrorCode.RESTRICTED_ADULT_CONTENT))
        assertFalse(policy.shouldRetry(DownloadErrorCode.RESTRICTED_ADULT_CONTENT, 0))
    }
}
