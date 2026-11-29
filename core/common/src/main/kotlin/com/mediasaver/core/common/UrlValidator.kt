package com.mediasaver.core.common

import com.mediasaver.core.model.PlatformId
import com.mediasaver.core.model.error.AppError
import java.net.URI

/**
 * Validated result containing the normalized URL and its recognized platform.
 */
data class ValidatedUrl(
    val normalizedUrl: String,
    val platform: PlatformId,
    val isHttps: Boolean
)

/**
 * Strict URL sanitization and validation utility conforming to the Zero-Trust security rules.
 *
 * Enforces:
 * - Rejecting blank or whitespace-only inputs
 * - Maximum length cap of 2048 characters to prevent buffer and regex exhaustion
 * - Scheme restrictions (http/https only, with HTTPS recommended and upgraded where possible)
 * - Basic URI syntax validation
 * - Platform resolution check
 */
object UrlValidator {

    const val MAX_URL_LENGTH = 2048
    private const val MAX_CLIPBOARD_SCAN_LENGTH = 8192
    private val HTTP_URL_REGEX = Regex("(?i)https?://[^\\s<>\"'\\]\\[{}]+")
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ':', '!', '?', ')', '»', '”', '’', '"', '\'')

    /**
     * Validates an input string against URL safety rules.
     *
     * @param rawUrl The unvalidated input string from user paste or Share Sheet
     * @param enforceHttps If true, http schemes will be rejected unless upgraded to https (default: false)
     * @return [Result] containing [ValidatedUrl] on success, or [AppError] on failure
     */
    fun validate(rawUrl: String?, enforceHttps: Boolean = false): Result<ValidatedUrl> {
        if (rawUrl.isNullOrBlank()) {
            return Result.failure(AppError.InvalidUrl("", "URL cannot be blank or empty."))
        }

        val trimmed = rawUrl.trim()

        if (trimmed.length > MAX_URL_LENGTH) {
            return Result.failure(
                AppError.InvalidUrl(
                    trimmed.take(64) + "...",
                    "URL exceeds maximum allowed length of $MAX_URL_LENGTH characters."
                )
            )
        }

        // Check for CRLF injection, null bytes, or dangerous control characters
        if (trimmed.contains('\r') || trimmed.contains('\n') || trimmed.contains('\u0000')) {
            return Result.failure(AppError.InvalidUrl(trimmed.take(64), "URL contains prohibited control characters."))
        }

        // Immediate check for dangerous schemes (e.g. javascript:, file:, content:, intent:)
        val schemeSeparatorIndex = trimmed.indexOf(':')
        if (schemeSeparatorIndex > 0) {
            val potentialScheme = trimmed.substring(0, schemeSeparatorIndex).trim().lowercase()
            if (SecurityUtils.isDangerousScheme(potentialScheme)) {
                return Result.failure(
                    AppError.InvalidUrl(trimmed.take(64), "Scheme '$potentialScheme:' is strictly prohibited.")
                )
            }
        }

        // Check for obvious path traversal injection sequences in URL
        if (trimmed.contains("/../") || trimmed.contains("\\..\\") || trimmed.contains("/..\\") || trimmed.contains("\\../")) {
            return Result.failure(AppError.InvalidUrl(trimmed.take(64), "URL contains invalid directory traversal patterns."))
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(AppError.InvalidUrl(trimmed.take(64), "Malformed URL format."))

        val scheme = uri.scheme?.lowercase()
        if (scheme == null || (scheme != "http" && scheme != "https")) {
            return Result.failure(
                AppError.InvalidUrl(trimmed.take(64), "Only HTTP and HTTPS schemes are supported.")
            )
        }

        if (enforceHttps && scheme != "https") {
            return Result.failure(
                AppError.InvalidUrl(trimmed.take(64), "Insecure HTTP connections are disallowed under current security policy.")
            )
        }

        val host = uri.host
        if (host.isNullOrBlank()) {
            return Result.failure(AppError.InvalidUrl(trimmed.take(64), "URL must contain a valid domain host."))
        }

        // Prevent embedded credentials (userinfo injection)
        if (!uri.rawUserInfo.isNullOrBlank()) {
            return Result.failure(AppError.InvalidUrl(trimmed.take(64), "Credentials in URL are strictly prohibited."))
        }

        // SSRF protection: block local/private IP addresses and localhost
        if (SecurityUtils.isLocalOrPrivateIp(host)) {
            return Result.failure(
                AppError.InvalidUrl(trimmed.take(64), "Access to private or local network hosts is blocked for security.")
            )
        }

        // Upgrade http to https recommendation: if http, upgrade to https
        val normalizedUrl = if (scheme == "http") {
            "https" + trimmed.substring(schemeSeparatorIndex)
        } else {
            trimmed
        }

        val platform = PlatformDetector.detect(normalizedUrl)

        return Result.success(
            ValidatedUrl(
                normalizedUrl = normalizedUrl,
                platform = platform,
                isHttps = true
            )
        )
    }

    /**
     * Quick check if the URL is non-empty, within size bounds, and syntactically valid.
     */
    fun isValid(url: String?): Boolean = validate(url).isSuccess

    /**
     * Scans raw text (such as a clipboard entry or share caption) and returns the first validated
     * external platform URL, or null when no supported URL is found.
     */
    fun extractSupportedUrl(text: String?): ValidatedUrl? {
        if (text.isNullOrBlank()) return null
        val bounded = text.take(MAX_CLIPBOARD_SCAN_LENGTH)

        HTTP_URL_REGEX.findAll(bounded).forEach { match ->
            val candidate = match.value.trimEnd(*TRAILING_PUNCTUATION)
            val validated = validate(candidate).getOrNull()
            if (validated != null &&
                validated.platform != PlatformId.UNKNOWN &&
                validated.platform != PlatformId.WHATSAPP
            ) {
                return validated
            }
        }

        val trimmed = bounded.trim()
        if (trimmed.none { it.isWhitespace() } && '.' in trimmed && "://" !in trimmed) {
            val schemePrefix = trimmed.substringBefore(':', missingDelimiterValue = "").trim().lowercase()
            if (schemePrefix.isEmpty() || (!SecurityUtils.isDangerousScheme(schemePrefix) && ':' !in trimmed)) {
                val bareCandidate = "https://${trimmed.trimEnd(*TRAILING_PUNCTUATION)}"
                val validated = validate(bareCandidate).getOrNull()
                if (validated != null &&
                    validated.platform != PlatformId.UNKNOWN &&
                    validated.platform != PlatformId.WHATSAPP
                ) {
                    return validated
                }
            }
        }

        return null
    }
}
