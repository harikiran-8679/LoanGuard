package com.yukthi.loanguard

import com.yukthi.loanguard.core.LinkAnalyzer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Day 8 A2: one structural URL parser for host and userinfo. Synthetic links. */
class Day8UrlTest {
    private fun codes(t: String) = LinkAnalyzer.analyze(t).findings.map { it.code }

    @Test
    fun atSignOutsideTheAuthorityIsNotUserinfo() {
        assertFalse("USERINFO_LINK" in codes("Form: https://example.com?email=user@example.com"))
        assertFalse("USERINFO_LINK" in codes("See https://example.com#a@b"))
        assertFalse("USERINFO_LINK" in codes("See https://example.com/?email=user@example.com"))
    }

    @Test
    fun realUserinfoIsCaught() {
        assertTrue("USERINFO_LINK" in codes("Login https://user@evil.com/login"))
        assertTrue("USERINFO_LINK" in codes("Login https://paypal.com@evil.com/"))
        assertTrue("USERINFO_LINK" in codes("Login https://example.com:80@evil.com"))
    }

    @Test
    fun hostIsTakenFromTheAuthority() {
        // IP behind userinfo, port, upper case, trailing dot, IPv6 literal.
        assertTrue("IP_HOST" in codes("Open https://bank.com@203.0.113.9:8080/x"))
        assertTrue("IP_HOST" in codes("Open HTTP://203.0.113.9./login"))
        assertTrue("ODD_TLD" in codes("Open https://QUICK-CASH.TOP./apply"))
        assertTrue("ODD_TLD" in codes("Open https://quick-cash.top?x=1"))
        assertTrue("SHORT_LINK" in codes("Open https://BIT.LY/abc123"))
        assertTrue("SHORT_LINK" in codes("Open bit.ly/abc123"))
        assertFalse("USERINFO_LINK" in codes("Open http://[2001:db8::1]:8080/path"))
        assertTrue("APK_LINK" in codes("Get https://files.example.com/app.apk?v=2"))
        assertTrue("PUNYCODE_HOST" in codes("Login at https://xn--sbi-xyz.com/kyc"))
        assertTrue("LOOKALIKE_HOST" in codes("Verify at https://sbi-kyc-update.com:443/now"))
        assertTrue("PLAIN_HTTP" in codes("Open http://example.com/form"))
    }

    @Test
    fun oddInputsNeverThrowOrHang() {
        val seeds = listOf(
            "", "@", "http://", "://", "https://@", "https://@@@/", "http://[", "http://]", "http://[::1", "https://a@[b]:x@c",
            "https://%41%42.com/", "https://\u0000\u0001.com", "https://😀.com/😀", "www.", "www.@", "bit.ly/", "https://:@:/",
            "http://" + "a".repeat(5000) + ".com", "https://" + "@".repeat(3000), "http://x" + ".".repeat(2000),
            "https://[" + ":".repeat(1000), "https://a.com?" + "@".repeat(1000), "https://a.com#" + "?@/".repeat(500),
        )
        val inputs = ArrayList<String>()
        for (s in seeds) for (w in listOf("", "Open ", "loan ", "\n")) inputs.add(w + s + " now")
        var i = 0
        while (inputs.size < 240) { inputs.add("https://" + (0 until (i % 9) + 1).joinToString("") { listOf("@", ":", "[", "]", "/", "?", "#", "%", "a", ".")[(it * 7 + i) % 10] }); i++ }
        val pool = Executors.newSingleThreadExecutor()
        try {
            for (s in inputs) pool.submit<Any> { LinkAnalyzer.analyze(s) }.get(10, TimeUnit.SECONDS)
        } finally { pool.shutdownNow() }
        assertTrue(inputs.size >= 200)
    }
}
