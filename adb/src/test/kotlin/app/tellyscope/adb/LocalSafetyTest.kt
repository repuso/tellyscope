// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.adb

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.Sink
import okio.Source
import kotlin.test.*

class LocalSafetyTest {
    private class Session : AdbSession {
        val commands = mutableListOf<String>()
        override suspend fun shell(command: String): ShellResult { commands += command; return ShellResult("", 0) }
        override suspend fun push(bytes: ByteArray, remotePath: String) { commands += "push" }
        override suspend fun reboot() { commands += "reboot" }
        override suspend fun exec(command: String): AdbPipe = error("exec should not reach transport")
        override fun install(source: Source, size: Long, vararg options: String) { commands += "install" }
        override fun installMultiple(apks: List<File>, vararg options: String) { commands += "installMultiple" }
        override fun push(source: Source, remotePath: String, mode: Int, lastModifiedMs: Long) { commands += "push" }
        override fun pull(sink: Sink, remotePath: String) { commands += "pull" }
        override fun list(remoteDir: String) = emptyList<RemoteEntry>()
        override fun close() {}
    }

    @Test fun readOnlyFailsClosedAtTransport() = runTest {
        val raw = Session()
        val s = LocalSafety().wrap(raw)
        s.shell(Commands.FAST)
        s.shell(Commands.MEDIUM)
        s.shell("getprop ro.serialno; getprop ro.build.version.sdk")
        val n = raw.commands.size
        for (command in listOf("pm disable-user --user 0 com.foo", "getprop ro.serialno; reboot",
            "getprop ro.serialno\nreboot", "dumpsys package com.foo; rm -f /data/local/tmp/x",
            "settings put global private_dns_mode off", "echo $(id)", "input keyevent 3",
            "getprop ro.serialno > /data/local/tmp/x")) {
            assertFailsWith<IOException> { s.shell(command) }
        }
        assertFailsWith<IOException> { s.push(byteArrayOf(1), "/data/local/tmp/x") }
        assertFailsWith<IOException> { s.push(Buffer(), "/data/local/tmp/x", 0, 0L) }
        assertFailsWith<IOException> { s.install(Buffer(), 0) }
        assertFailsWith<IOException> { s.installMultiple(emptyList()) }
        assertFailsWith<IOException> { s.reboot() }
        assertFailsWith<IOException> { s.exec("sh") }
        assertFailsWith<IOException> { s.openShell() }
        assertEquals(n, raw.commands.size)
    }

    @Test fun switchingModesRevokesOldSessionsAndShellNeedsSeparateOptIn() = runTest {
        val policy = LocalSafety()
        val raw = Session()
        val read = policy.wrap(raw)
        assertFailsWith<IOException> { policy.requireAdvanced() }
        assertTrue(policy.set(false, false))
        assertFailsWith<IOException> { read.shell("getprop") }
        val write = policy.wrap(raw)
        write.shell("input keyevent 3")
        assertFailsWith<IOException> { write.openShell() }
        assertTrue(policy.set(false, true))
        policy.requireAdvanced()
        assertFailsWith<IOException> { write.shell("getprop") }
        val advanced = policy.wrap(raw)
        assertTrue(policy.set(true, true))
        assertFailsWith<IOException> { advanced.shell("getprop") }
        assertFailsWith<IOException> { policy.requireAdvanced() }
    }
}
