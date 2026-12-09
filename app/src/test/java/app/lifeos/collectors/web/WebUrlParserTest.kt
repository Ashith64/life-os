package app.lifeos.collectors.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebUrlParserTest {

    @Test
    fun browserConfig_resolvesChromeAndSamsungInternetViewIds() {
        val chrome = WebBrowserConfig.forPackage("com.android.chrome")
        assertNotNull(chrome)
        assertEquals("com.android.chrome:id/url_bar", chrome!!.urlBarViewId)

        val samsung = WebBrowserConfig.forPackage("com.sec.android.app.sbrowser")
        assertNotNull(samsung)
        assertEquals("com.sec.android.app.sbrowser:id/location_bar_edit_text", samsung!!.urlBarViewId)

        assertNull(WebBrowserConfig.forPackage("com.example.unknown"))
    }

    @Test
    fun extractDomain_normalizesSchemesWwwPortsPathsQueriesAndUserinfo() {
        assertEquals("example.com", WebUrlParser.extractDomain("https://www.Example.COM/path/to/page?token=secret#frag"))
        assertEquals("docs.kotlinlang.org", WebUrlParser.extractDomain("http://docs.kotlinlang.org:8080/docs/home.html"))
        assertEquals("en.wikipedia.org", WebUrlParser.extractDomain("en.wikipedia.org/wiki/Android"))
        assertEquals("sub.domain.co.uk", WebUrlParser.extractDomain("https://user:pass@www.sub.domain.co.uk/login"))
        assertEquals("github.com", WebUrlParser.extractDomain("  www.github.com/org/repo  "))
    }

    @Test
    fun extractDomain_rejectsInternalSchemesSearchQueriesAndBlankText() {
        assertNull(WebUrlParser.extractDomain(""))
        assertNull(WebUrlParser.extractDomain("   "))
        assertNull(WebUrlParser.extractDomain("chrome://settings/privacy"))
        assertNull(WebUrlParser.extractDomain("chrome-native://newtab"))
        assertNull(WebUrlParser.extractDomain("about:blank"))
        assertNull(WebUrlParser.extractDomain("javascript:alert(1)"))
        assertNull(WebUrlParser.extractDomain("file:///sdcard/Download/test.html"))
        assertNull(WebUrlParser.extractDomain("content://media/external/1"))
        assertNull(WebUrlParser.extractDomain("how to cook pasta"))
        assertNull(WebUrlParser.extractDomain("localhost"))
        assertNull(WebUrlParser.extractDomain("not a url.com"))
        assertNull(WebUrlParser.extractDomain("ftp://files.example.com/archive.zip"))
    }

    @Test
    fun isIncognitoText_detectsChromeAndSamsungSecretModeHints() {
        assertTrue(WebUrlParser.isIncognitoText("You've gone Incognito"))
        assertTrue(WebUrlParser.isIncognitoText("New Incognito tab"))
        assertTrue(WebUrlParser.isIncognitoText("Secret mode enabled"))
        assertTrue(WebUrlParser.isIncognitoText("Private Browsing"))
        assertFalse(WebUrlParser.isIncognitoText("https://developer.android.com"))
        assertFalse(WebUrlParser.isIncognitoText(null))
    }

    @Test
    fun webVisitDebouncer_deduplicatesWithinCooldownAndAllowsDomainSwitches() {
        val debouncer = WebVisitDebouncer(cooldownMs = 5_000L)
        val chrome = WebBrowserConfig.PACKAGE_CHROME

        assertTrue(debouncer.shouldEmit(chrome, "example.com", WebVisitPayload.STATUS_OK, 1_000L))
        assertFalse(debouncer.shouldEmit(chrome, "example.com", WebVisitPayload.STATUS_OK, 3_500L))
        assertTrue(debouncer.shouldEmit(chrome, "example.com", WebVisitPayload.STATUS_OK, 6_000L))
        assertTrue(debouncer.shouldEmit(chrome, "wikipedia.org", WebVisitPayload.STATUS_OK, 6_500L))

        assertTrue(debouncer.shouldEmit(chrome, null, WebVisitPayload.STATUS_URL_UNAVAILABLE, 7_000L))
        assertFalse(debouncer.shouldEmit(chrome, null, WebVisitPayload.STATUS_URL_UNAVAILABLE, 10_000L))
        assertTrue(debouncer.shouldEmit(chrome, null, WebVisitPayload.STATUS_URL_UNAVAILABLE, 12_500L))
    }
}
