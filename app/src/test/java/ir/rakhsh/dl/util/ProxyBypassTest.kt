package ir.rakhsh.dl.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyBypassTest {

    @Test
    fun `an exact host and its subdomains match`() {
        val list = "example.com"
        assertTrue(ProxyBypass.matches("example.com", list))
        assertTrue(ProxyBypass.matches("cdn.example.com", list))
        assertFalse(ProxyBypass.matches("notexample.com", list))
    }

    @Test
    fun `wildcard and dotted entries behave like the bare host`() {
        assertTrue(ProxyBypass.matches("a.example.com", "*.example.com"))
        assertTrue(ProxyBypass.matches("example.com", "*.example.com"))
        assertTrue(ProxyBypass.matches("a.example.com", ".example.com"))
    }

    @Test
    fun `case, trailing dot, comments and full urls are tolerated`() {
        val list = "# local\nHTTPS://Corp.Local:8443/path\n\nexample.org."
        assertTrue(ProxyBypass.matches("corp.local", list))
        assertTrue(ProxyBypass.matches("EXAMPLE.org.", list))
        assertFalse(ProxyBypass.matches("other.local", list))
    }

    @Test
    fun `blank list or host never matches`() {
        assertFalse(ProxyBypass.matches("example.com", ""))
        assertFalse(ProxyBypass.matches(null, "example.com"))
        assertFalse(ProxyBypass.matches("", "example.com"))
    }
}
