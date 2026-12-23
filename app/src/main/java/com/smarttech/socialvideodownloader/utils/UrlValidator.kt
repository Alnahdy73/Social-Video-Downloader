package com.smarttech.socialvideodownloader.utils

import java.net.InetAddress
import java.net.URI

sealed class UrlValidationResult {
    data class Valid(val normalizedUrl: String, val isHttps: Boolean) : UrlValidationResult()
    data class Invalid(val reason: UrlValidationError) : UrlValidationResult()
}

enum class UrlValidationError {
    EMPTY,
    TOO_LONG,
    CONTAINS_INVALID_CHARS,
    INVALID_SCHEME,
    MALFORMED,
    PRIVATE_OR_LOCAL_HOST
}

/**
 * Strict, pure-JVM URL validator and privacy sanitizer.
 * Rejects non-HTTP(S) schemes, whitespace/control characters, and local/private hosts.
 */
object UrlValidator {
    const val MAX_URL_LENGTH = 2048
    const val MAX_SHARED_TEXT_LENGTH = 4096
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val CONTROL_OR_SPACE_REGEX = Regex("[\\u0000-\\u001F\\u007F\\s]")
    private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
    private val URL_CANDIDATE_REGEX = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private const val TRAILING_PUNCTUATION = ".,;!?)>]}\"'،؛؟"

    /**
     * Extracts the first valid public HTTP(S) URL from arbitrary shared text (e.g. from TikTok,
     * YouTube, or Instagram share captions), rejecting private/local hosts and malformed links.
     */
    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val bounded = if (rawText.length > MAX_SHARED_TEXT_LENGTH) {
            rawText.substring(0, MAX_SHARED_TEXT_LENGTH)
        } else {
            rawText
        }
        for (match in URL_CANDIDATE_REGEX.findAll(bounded)) {
            val cleaned = match.value.trimEnd { it in TRAILING_PUNCTUATION }
            val result = validate(cleaned)
            if (result is UrlValidationResult.Valid) {
                return result.normalizedUrl
            }
        }
        return null
    }

    fun validate(rawInput: String?): UrlValidationResult {
        if (rawInput == null) return UrlValidationResult.Invalid(UrlValidationError.EMPTY)
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return UrlValidationResult.Invalid(UrlValidationError.EMPTY)
        if (trimmed.length > MAX_URL_LENGTH) {
            return UrlValidationResult.Invalid(UrlValidationError.TOO_LONG)
        }
        if (CONTROL_OR_SPACE_REGEX.containsMatchIn(trimmed)) {
            return UrlValidationResult.Invalid(UrlValidationError.CONTAINS_INVALID_CHARS)
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return UrlValidationResult.Invalid(UrlValidationError.MALFORMED)
        }

        val scheme = uri.scheme?.lowercase()
            ?: return UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME)
        if (scheme !in ALLOWED_SCHEMES) {
            return UrlValidationResult.Invalid(UrlValidationError.INVALID_SCHEME)
        }

        if (!uri.rawUserInfo.isNullOrEmpty()) {
            return UrlValidationResult.Invalid(UrlValidationError.CONTAINS_INVALID_CHARS)
        }

        val rawHost = uri.host?.lowercase()?.trimEnd('.')
            ?: return UrlValidationResult.Invalid(UrlValidationError.MALFORMED)

        if (rawHost.isBlank() || !rawHost.contains('.')) {
            return UrlValidationResult.Invalid(UrlValidationError.MALFORMED)
        }

        if (isPrivateOrLocalHost(rawHost)) {
            return UrlValidationResult.Invalid(UrlValidationError.PRIVATE_OR_LOCAL_HOST)
        }

        return UrlValidationResult.Valid(
            normalizedUrl = trimmed,
            isHttps = scheme == "https"
        )
    }

    /**
     * Returns only scheme + host for safe logging or diagnostics (never leaks query tokens).
     */
    fun sanitizeForLog(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "<empty>"
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            if (scheme.isBlank() || host.isBlank()) "<invalid>" else "$scheme://$host"
        } catch (_: Exception) {
            "<invalid>"
        }
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        val cleanHost = host.removePrefix("[").removeSuffix("]").trimEnd('.')
        if (cleanHost == "localhost" ||
            cleanHost == "localhost.localdomain" ||
            cleanHost.endsWith(".localhost") ||
            cleanHost.endsWith(".local")
        ) {
            return true
        }

        if (IPV4_REGEX.matches(cleanHost)) {
            return isPrivateOrLocalIpv4(cleanHost)
        }

        // Check IPv6 literal (including IPv4-mapped IPv6 like ::ffff:127.0.0.1) without DNS lookups
        if (cleanHost.contains(':')) {
            return try {
                val addr = InetAddress.getByName(cleanHost)
                val bytes = addr.address
                if (bytes.size == 4) {
                    val mappedIpv4 = bytes.joinToString(".") { (it.toInt() and 0xFF).toString() }
                    return isPrivateOrLocalIpv4(mappedIpv4)
                }
                if (bytes.size == 16 && isIpv4MappedIpv6(bytes)) {
                    val mappedIpv4 = bytes.sliceArray(12..15)
                        .joinToString(".") { (it.toInt() and 0xFF).toString() }
                    return isPrivateOrLocalIpv4(mappedIpv4)
                }
                addr.isAnyLocalAddress ||
                    addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isMulticastAddress ||
                    (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC) // Unique local fc00::/7
            } catch (_: Exception) {
                true
            }
        }

        return false
    }

    private fun isIpv4MappedIpv6(bytes: ByteArray): Boolean {
        for (i in 0..9) {
            if (bytes[i] != 0.toByte()) return false
        }
        return bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
    }

    private fun isPrivateOrLocalIpv4(ip: String): Boolean {
        val octets = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return true
        val a = octets[0]
        val b = octets[1]
        return a == 0 ||
            a == 10 ||
            a == 127 ||
            (a == 100 && b in 64..127) || // Carrier-grade NAT 100.64.0.0/10
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            a >= 224
    }
}
