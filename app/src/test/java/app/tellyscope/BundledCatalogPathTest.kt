// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope

import app.tellyscope.data.catalogAssetPath
import app.tellyscope.data.LOCAL_DATA_BASE
import app.tellyscope.data.LOCAL_LISTS_BASE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BundledCatalogPathTest {
    @Test fun resolvesOnlyBundledPaths() {
        assertEquals("catalogs/data/index.json", catalogAssetPath(LOCAL_DATA_BASE + "index.json"))
        assertEquals("catalogs/devices/devices/tcl.json", catalogAssetPath(LOCAL_LISTS_BASE + "devices/tcl.json"))
    }
    @Test fun rejectsNetworkAndTraversal() {
        listOf("https://example.com/index.json", "file:///sdcard/index.json", LOCAL_DATA_BASE,
            LOCAL_DATA_BASE + "../index.json", LOCAL_DATA_BASE + "%2e%2e/index.json",
            LOCAL_DATA_BASE + "/index.json", LOCAL_DATA_BASE + "a\\b", LOCAL_DATA_BASE + "a?b").forEach {
            assertThrows(IllegalArgumentException::class.java) { catalogAssetPath(it) }
        }
    }
}
