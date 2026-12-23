package com.smarttech.socialvideodownloader.utils

import com.smarttech.socialvideodownloader.domain.model.VideoInfo
import java.util.Locale

enum class ContentBlockReason {
    AGE_LIMIT_18_PLUS,
    ADULT_EXTRACTOR,
    ADULT_TAG_OR_CATEGORY,
    EXPLICIT_TEXT_METADATA
}

sealed class ContentSafetyResult {
    data object Allowed : ContentSafetyResult()
    data class Blocked(val reason: ContentBlockReason) : ContentSafetyResult()
}

/**
 * Pure Kotlin/JVM metadata safety inspector matching downloader_engine.py rules.
 * Evaluates yt-dlp metadata fields (age_limit, extractor, categories, tags, title, description)
 * using English & Arabic normalization and strict word boundaries to minimize false positives.
 */
object ContentSafetyFilter {
    const val ADULT_AGE_LIMIT_THRESHOLD = 18

    private val ADULT_EXTRACTOR_TOKENS = listOf(
        "pornhub",
        "xvideos",
        "xnxx",
        "xhamster",
        "redtube",
        "youporn",
        "tube8",
        "spankbang",
        "stripchat",
        "chaturbate",
        "onlyfans",
        "fansly",
        "brazzers",
        "eporner",
        "hqporner",
        "txxx",
        "beeg",
        "motherless",
        "tnaflix",
        "drtuber",
        "porntrex",
        "pornone",
        "rule34",
        "e621",
        "hentaihaven",
        "nhentai",
        "hanime",
        "cam4",
        "bongacams",
        "myfreecams",
        "livejasmin",
        "manyvids",
        "clips4sale",
        "fapello",
        "coomer",
        "kemono",
        "adultswim_xxx"
    )

    private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val SEPARATORS_REGEX = Regex("[_\\-#/.,;:!?()\\[\\]{}\"'«»|*+~`^=<>]+")
    private val MULTISPACE_REGEX = Regex("\\s+")

    private val ADULT_EXTRACTOR_WORD_REGEX = Regex(
        "(?<![a-z])(?:porn|hentai|nsfw|xxx)(?![a-z])",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_EN_TERMS_REGEX = Regex(
        "(?<![a-z0-9])(?:" +
            "porn|porno|pornography|pornographic|xxx|nsfw|hentai|rule34|" +
            "pornhub|xvideos|xnxx|xhamster|redtube|youporn|spankbang|onlyfans|" +
            "chaturbate|stripchat|brazzers|bangbros|naughtyamerica|" +
            "camgirl|camshow|blowjob|handjob|footjob|deepthroat|creampie|" +
            "cumshot|gangbang|bukkake|threesome|foursome|milf|dildo|vibrator|" +
            "masturbat(?:e|ion|ing)|orgasm|ejaculat(?:e|ion)|softcore|hardcore\\s+porn|" +
            "sex\\s+tape|sextape|sex\\s+video|sex\\s+clip|full\\s+sex|hot\\s+sex|" +
            "anal\\s+sex|oral\\s+sex|group\\s+sex|sex\\s+scene|porn\\s+video|" +
            "nude\\s+video|naked\\s+girls?|erotic\\s+video|explicit\\s+sex|" +
            "pussy|boobs|boobies|tits|titties" +
            ")(?![a-z0-9])",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_TAG_EN_REGEX = Regex(
        "(?<![a-z0-9])(?:" +
            "adult|erotica|erotic|sex|sexy|nude|nudes|naked|lewd|fetish|bdsm|18plus|r18" +
            ")(?![a-z0-9])",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_18_PLUS_REGEX = Regex(
        "(?:^|[\\s\\[(\\-_#])\\+?\\s*18\\s*\\+(?:$|[\\s\\])\\-_#])"
    )

    private val EXPLICIT_AR_TERMS_REGEX = Regex(
        "(?:^|\\s)(?:ال|و|ب|ل)?(?:" +
            "سكس|سيكس|سكسي|سكسيه|اباحي|اباحيه|اباحيات|بورن|بورنو|هنتاي|" +
            "نيك|ينيك|منيك|شرموطه|شرموط|قحبه|دعاره|تعري|" +
            "مقاطع\\s+جنسيه|مقطع\\s+جنسي|فيديو\\s+جنسي|فيديوهات\\s+جنسيه|" +
            "افلام\\s+جنسيه|فيلم\\s+جنسي|افلام\\s+سكس|مقطع\\s+سكس|فيديو\\s+سكس|" +
            "ممارسه\\s+الجنس|علاقه\\s+جنسيه|جنس\\s+صريح|محتوي\\s+جنسي|" +
            "محتوي\\s+اباحي|محتوي\\s+للبالغين|للكبار\\s+فقط|اغراء\\s+جنسي|" +
            "مشاهد\\s+جنسيه|مشهد\\s+جنسي|مقاطع\\s+فاضحه|فيديو\\s+فاضح|" +
            "مص\\s+زب|طيز" +
            ")(?:\\s|$)"
    )

    private val EXPLICIT_TAG_AR_REGEX = Regex(
        "(?:^|\\s)(?:ال|و)?(?:" +
            "جنسي|جنسيه|جنس|للبالغين|عري|عاري|عاريه|فاضح|فاضحه|مثيره" +
            ")(?:\\s|$)"
    )

    fun inspect(videoInfo: VideoInfo): ContentSafetyResult = inspectMetadata(
        ageLimit = videoInfo.ageLimit,
        extractor = videoInfo.extractor,
        categories = videoInfo.categories,
        tags = videoInfo.tags,
        title = videoInfo.title,
        description = videoInfo.description
    )

    fun inspectMetadata(
        ageLimit: Int? = null,
        extractor: String? = null,
        categories: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        title: String? = null,
        description: String? = null
    ): ContentSafetyResult {
        if (ageLimit != null && ageLimit >= ADULT_AGE_LIMIT_THRESHOLD) {
            return ContentSafetyResult.Blocked(ContentBlockReason.AGE_LIMIT_18_PLUS)
        }

        val extLower = extractor?.trim()?.lowercase(Locale.US).orEmpty()
        if (extLower.isNotEmpty()) {
            if (ADULT_EXTRACTOR_TOKENS.any { it in extLower } ||
                ADULT_EXTRACTOR_WORD_REGEX.containsMatchIn(extLower)
            ) {
                return ContentSafetyResult.Blocked(ContentBlockReason.ADULT_EXTRACTOR)
            }
        }

        for (meta in categories + tags) {
            if (meta.isBlank()) continue
            if (EXPLICIT_18_PLUS_REGEX.containsMatchIn(meta)) {
                return ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY)
            }
            val normalized = normalizeText(meta)
            if (normalized.isNotEmpty() && (
                    EXPLICIT_EN_TERMS_REGEX.containsMatchIn(normalized) ||
                        EXPLICIT_TAG_EN_REGEX.containsMatchIn(normalized) ||
                        EXPLICIT_AR_TERMS_REGEX.containsMatchIn(normalized) ||
                        EXPLICIT_TAG_AR_REGEX.containsMatchIn(normalized)
                    )
            ) {
                return ContentSafetyResult.Blocked(ContentBlockReason.ADULT_TAG_OR_CATEGORY)
            }
        }

        for (text in listOfNotNull(title, description)) {
            if (text.isBlank()) continue
            if (EXPLICIT_18_PLUS_REGEX.containsMatchIn(text)) {
                return ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA)
            }
            val normalized = normalizeText(text)
            if (normalized.isNotEmpty() && (
                    EXPLICIT_EN_TERMS_REGEX.containsMatchIn(normalized) ||
                        EXPLICIT_AR_TERMS_REGEX.containsMatchIn(normalized)
                    )
            ) {
                return ContentSafetyResult.Blocked(ContentBlockReason.EXPLICIT_TEXT_METADATA)
            }
        }

        return ContentSafetyResult.Allowed
    }

    internal fun normalizeText(text: String): String {
        val noDiacritics = ARABIC_DIACRITICS_REGEX.replace(text, "").lowercase(Locale.US)
        val unified = noDiacritics
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')
        val spaced = SEPARATORS_REGEX.replace(unified, " ")
        return MULTISPACE_REGEX.replace(spaced, " ").trim()
    }
}
