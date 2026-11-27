// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.adb

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LocalProtectionTest {
    private val home = "cmd package resolve-activity" to ok("com.google.android.tvlauncher/.MainActivity\n")

    @Test fun protectsVendorWebViewNetworkAndAdb() = runTest {
        val sh = FakeShell(mapOf(home))
        for (pkg in listOf("com.tcl.android.webview", "com.mediatek.network", "com.tcl.adb.service")) {
            assertEquals(ActionResult.Refused(ProtectedReason.SYSTEM), Actions(sh, strictLocal = true).run(Action.DISABLE, pkg))
        }
        assertTrue(sh.ran.none { it.startsWith("pm disable") })
    }

    @Test fun undoAndRestoreCannotRemoveProtectedOrCurrentHome() = runTest {
        val sh = FakeShell(mapOf(home))
        val r = Reset(sh, strictLocal = true)
        for (pkg in listOf("com.google.android.tvlauncher", "com.android.settings", "com.tcl.android.webview")) {
            assertFailsWith<IllegalStateException> { r.turnOff(pkg) }
            assertFailsWith<IllegalStateException> { r.remove(pkg) }
        }
        assertTrue(sh.ran.none { it.startsWith("pm disable") || it.startsWith("pm uninstall") })
    }

    @Test fun undoFailsClosedWithoutLauncherIdentity() = runTest {
        val sh = FakeShell()
        assertFailsWith<IllegalStateException> { Reset(sh, strictLocal = true).turnOff("com.foo.app") }
        assertTrue(sh.ran.none { it.startsWith("pm disable") })
    }

    @Test fun changingHomeNeverDisablesStockLauncherInLocalMode() = runTest {
        val sh = FakeShell(mapOf(home,
            "cmd package query-activities" to ok("com.google.android.tvlauncher/.MainActivity\ncom.foo.launcher/.Main\n"),
            "cmd package set-home-activity" to ok("Success\n")))
        val result = Actions(sh, strictLocal = true).makeHome("com.foo.launcher")
        assertTrue(result is HomeResult.Failed)
        assertTrue(sh.ran.none { it.startsWith("pm disable") })
    }
}
