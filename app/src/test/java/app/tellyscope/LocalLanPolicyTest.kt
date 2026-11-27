// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope

import app.tellyscope.data.LocalLanPolicy
import org.junit.Assert.*
import org.junit.Test

class LocalLanPolicyTest {
    @Test fun onlyNumericLocalUnicast() {
        listOf("8.8.8.8", "example.com", "localhost", "127.0.0.1", "192.168.01.2",
            "192.168.1.999", "2130706433", "100.64.0.2", "0.0.0.0", "224.1.2.3",
            "2001:4860::1", "::ffff:192.168.1.1", "fe80::1%wlan0").forEach {
            assertNull(it, LocalLanPolicy.numericLocalAddress(it))
        }
        listOf("10.0.0.2", "172.16.0.2", "172.31.0.2", "192.168.1.2", "169.254.1.2", "fd12::2").forEach {
            assertNotNull(it, LocalLanPolicy.numericLocalAddress(it))
        }
    }

    @Test fun requiresActualPrefixAndRejectsSelfAndBroadcast() {
        fun a(s: String) = requireNotNull(LocalLanPolicy.numericLocalAddress(s))
        val self = a("192.168.1.10")
        assertTrue(LocalLanPolicy.inPrefix(a("192.168.1.42"), self, 24))
        listOf("192.168.2.42", "192.168.1.0", "192.168.1.255", "192.168.1.10").forEach {
            assertFalse(it, LocalLanPolicy.inPrefix(a(it), self, 24))
        }
        assertFalse(LocalLanPolicy.inPrefix(a("192.168.2.42"), self, 0))
        assertTrue(LocalLanPolicy.inPrefix(a("fd12::2"), a("fd12::1"), 64))
        assertFalse(LocalLanPolicy.inPrefix(a("fd13::2"), a("fd12::1"), 64))
    }
}
