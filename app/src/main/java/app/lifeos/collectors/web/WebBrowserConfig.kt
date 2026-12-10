package app.lifeos.collectors.web

import java.util.Locale

data class BrowserConfig(
    val packageName: String,
    val urlBarViewIds: List<String>,
    val incognitoIndicatorViewIds: List<String> = emptyList(),
    val incognitoHints: List<String> = WebUrlParser.DEFAULT_INCOGNITO_HINTS
) {
    val urlBarViewId: String
        get() = urlBarViewIds.first()
}

object WebBrowserConfig {
    const val PACKAGE_CHROME = "com.android.chrome"
    const val PACKAGE_CHROME_BETA = "com.chrome.beta"
    const val PACKAGE_CHROME_DEV = "com.chrome.dev"
    const val PACKAGE_SAMSUNG_INTERNET = "com.sec.android.app.sbrowser"
    const val PACKAGE_SAMSUNG_INTERNET_BETA = "com.sec.android.app.sbrowser.beta"
    const val PACKAGE_BRAVE = "com.brave.browser"
    const val PACKAGE_EDGE = "com.microsoft.emmx"
    const val PACKAGE_FIREFOX = "org.mozilla.firefox"
    const val PACKAGE_DUCKDUCKGO = "com.duckduckgo.mobile.android"
    const val PACKAGE_OPERA = "com.opera.browser"
    const val PACKAGE_VIVALDI = "com.vivaldi.browser"

    private fun chromiumConfig(packageName: String): BrowserConfig = BrowserConfig(
        packageName = packageName,
        urlBarViewIds = listOf(
            "$packageName:id/url_bar",
            "$packageName:id/omnibox_text_input",
            "$packageName:id/location_bar_edit_text"
        ),
        incognitoIndicatorViewIds = listOf(
            "$packageName:id/incognito_badge",
            "$packageName:id/incognito_icon"
        ),
        incognitoHints = listOf(
            "incognito",
            "you've gone incognito",
            "new incognito tab",
            "inprivate"
        )
    )

    private fun samsungInternetConfig(packageName: String): BrowserConfig = BrowserConfig(
        packageName = packageName,
        urlBarViewIds = listOf(
            "$packageName:id/location_bar_edit_text",
            "$packageName:id/url_bar",
            "$packageName:id/location_bar_url_text"
        ),
        incognitoIndicatorViewIds = listOf(
            "$packageName:id/secret_mode_icon",
            "$packageName:id/secret_mode_badge"
        ),
        incognitoHints = listOf(
            "secret mode",
            "incognito",
            "private browsing"
        )
    )

    val browsersByPackage: Map<String, BrowserConfig> = mapOf(
        PACKAGE_CHROME to chromiumConfig(PACKAGE_CHROME),
        PACKAGE_CHROME_BETA to chromiumConfig(PACKAGE_CHROME_BETA),
        PACKAGE_CHROME_DEV to chromiumConfig(PACKAGE_CHROME_DEV),
        PACKAGE_SAMSUNG_INTERNET to samsungInternetConfig(PACKAGE_SAMSUNG_INTERNET),
        PACKAGE_SAMSUNG_INTERNET_BETA to samsungInternetConfig(PACKAGE_SAMSUNG_INTERNET_BETA),
        PACKAGE_BRAVE to chromiumConfig(PACKAGE_BRAVE),
        PACKAGE_EDGE to chromiumConfig(PACKAGE_EDGE),
        PACKAGE_OPERA to chromiumConfig(PACKAGE_OPERA),
        PACKAGE_VIVALDI to chromiumConfig(PACKAGE_VIVALDI),
        PACKAGE_FIREFOX to BrowserConfig(
            packageName = PACKAGE_FIREFOX,
            urlBarViewIds = listOf(
                "$PACKAGE_FIREFOX:id/url_bar_title",
                "$PACKAGE_FIREFOX:id/mozac_browser_toolbar_url_view",
                "$PACKAGE_FIREFOX:id/url_bar"
            ),
            incognitoIndicatorViewIds = listOf(
                "$PACKAGE_FIREFOX:id/private_browsing_button"
            ),
            incognitoHints = listOf("private browsing", "private tab", "incognito")
        ),
        PACKAGE_DUCKDUCKGO to BrowserConfig(
            packageName = PACKAGE_DUCKDUCKGO,
            urlBarViewIds = listOf(
                "$PACKAGE_DUCKDUCKGO:id/omnibarTextInput",
                "$PACKAGE_DUCKDUCKGO:id/url_bar"
            ),
            incognitoHints = WebUrlParser.DEFAULT_INCOGNITO_HINTS
        )
    )

    val supportedPackages: Set<String> = browsersByPackage.keys

    fun forPackage(packageName: String?): BrowserConfig? =
        packageName?.let { browsersByPackage[it] }
}

/**
 * Pure Kotlin URL-bar domain extractor and best-effort incognito detector.
 */
object WebUrlParser {

    val DEFAULT_INCOGNITO_HINTS: List<String> = listOf(
        "incognito",
        "secret mode",
        "private browsing",
        "inprivate"
    )

    private val BLOCKED_SCHEMES = listOf(
        "chrome://",
        "chrome-native://",
        "chrome-extension://",
        "about:",
        "javascript:",
        "file://",
        "content://",
        "data:",
        "blob:",
        "intent:",
        "mailto:",
        "tel:",
        "view-source:"
    )

    private val HOSTNAME_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * Normalizes raw browser address-bar text to a lowercase domain name (without scheme,
     * `www.`, userinfo, port, path, query, or fragment). Returns `null` for internal browser
     * schemes, plain search queries, or invalid hostnames.
     */
    fun extractDomain(rawText: String?): String? {
        val trimmed = rawText?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        // Plain search queries contain whitespace; real URLs in the URL bar do not.
        if (trimmed.any { it.isWhitespace() }) return null

        val lower = trimmed.lowercase(Locale.US)
        if (BLOCKED_SCHEMES.any { lower.startsWith(it) }) return null

        val withoutScheme = when {
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.startsWith("http://") -> lower.removePrefix("http://")
            lower.contains("://") -> return null
            else -> lower
        }

        // Isolate authority before path, query, or fragment.
        val authorityEnd = withoutScheme.indexOfAny(charArrayOf('/', '?', '#'))
        val authority = if (authorityEnd >= 0) {
            withoutScheme.substring(0, authorityEnd)
        } else {
            withoutScheme
        }
        if (authority.isEmpty()) return null

        // Strip userinfo (user:pass@host) if present.
        val hostAndPort = authority.substringAfterLast('@')
        if (hostAndPort.isEmpty() || hostAndPort.startsWith('[')) return null

        // Strip optional :port.
        val colonIdx = hostAndPort.indexOf(':')
        val rawHost = if (colonIdx >= 0) {
            val portPart = hostAndPort.substring(colonIdx + 1)
            if (portPart.isEmpty() || !portPart.all { it.isDigit() }) return null
            hostAndPort.substring(0, colonIdx)
        } else {
            hostAndPort
        }.trimEnd('.')

        val normalizedHost = rawHost.removePrefix("www.")
        if (normalizedHost.isEmpty() || !normalizedHost.contains('.')) return null
        if (normalizedHost.length > 253) return null

        val labels = normalizedHost.split('.')
        if (labels.size < 2) return null
        if (labels.any { !HOSTNAME_LABEL_REGEX.matches(it) }) return null

        val tld = labels.last()
        if (tld.length < 2 || !tld.any { it.isLetter() }) return null

        return normalizedHost
    }

    fun isIncognitoText(
        text: String?,
        hints: List<String> = DEFAULT_INCOGNITO_HINTS
    ): Boolean {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return false
        val lower = value.lowercase(Locale.US)
        return hints.any { hint ->
            hint.isNotBlank() && lower.contains(hint.lowercase(Locale.US))
        }
    }
}

/**
 * Pure Kotlin debounce/throttle state machine for browser domain visits.
 * Suppresses duplicate emissions for the same `(browserPackage, domain, status)` within
 * [cooldownMs], and throttles repeated `url_unavailable` fallbacks within [cooldownMs].
 */
class WebVisitDebouncer(
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS
) {
    private var lastBrowserPackage: String? = null
    private var lastDomain: String? = null
    private var lastStatus: String? = null
    private var lastEmittedAtMs: Long = Long.MIN_VALUE
    private var lastUnavailableAtMs: Long = Long.MIN_VALUE

    @Synchronized
    fun shouldEmit(
        browserPackage: String,
        domain: String?,
        status: String,
        nowMs: Long
    ): Boolean {
        if (status == WebVisitPayload.STATUS_URL_UNAVAILABLE) {
            val sinceLastUnavailable = nowMs - lastUnavailableAtMs
            if (lastUnavailableAtMs != Long.MIN_VALUE && sinceLastUnavailable in 0 until cooldownMs) {
                return false
            }
            lastUnavailableAtMs = nowMs
            lastBrowserPackage = browserPackage
            lastDomain = null
            lastStatus = status
            lastEmittedAtMs = nowMs
            return true
        }

        val isSameVisit = browserPackage == lastBrowserPackage &&
            domain == lastDomain &&
            status == lastStatus
        val sinceLastEmit = nowMs - lastEmittedAtMs

        if (isSameVisit && lastEmittedAtMs != Long.MIN_VALUE && sinceLastEmit in 0 until cooldownMs) {
            return false
        }

        lastBrowserPackage = browserPackage
        lastDomain = domain
        lastStatus = status
        lastEmittedAtMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastBrowserPackage = null
        lastDomain = null
        lastStatus = null
        lastEmittedAtMs = Long.MIN_VALUE
        lastUnavailableAtMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 5_000L
    }
}
