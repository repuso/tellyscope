// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.adb

import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import okio.BufferedSink
import okio.BufferedSource
import okio.Sink
import okio.Source

/** Process-local, safe by default; changing modes revokes the existing session generation. */
class LocalSafety {
    internal data class Mode(val readOnly: Boolean, val advanced: Boolean, val epoch: Long)
    private val current = AtomicReference(Mode(true, false, 0))
    val readOnly: Boolean get() = current.get().readOnly

    fun set(readOnly: Boolean, advanced: Boolean): Boolean {
        while (true) {
            val old = current.get()
            val next = Mode(readOnly, advanced && !readOnly, old.epoch + 1)
            if (old.readOnly == next.readOnly && old.advanced == next.advanced) return false
            if (current.compareAndSet(old, next)) return true
        }
    }

    fun requireAdvanced() {
        val mode = current.get()
        if (mode.readOnly || !mode.advanced) throw IOException("Enable advanced ADB shell in Settings first")
    }

    fun wrap(session: AdbSession): AdbSession = GuardedSession(session, current.get())

    private inner class GuardedSession(private val raw: AdbSession, private val issued: Mode) : AdbSession {
        private fun live() {
            if (current.get().epoch != issued.epoch) throw IOException("ADB safety mode changed; reconnect")
        }
        private fun writable() {
            live()
            if (issued.readOnly) throw IOException("Read-only mode: no changes to the TV")
        }
        private fun advanced() {
            writable()
            if (!issued.advanced) throw IOException("Enable advanced ADB shell in Settings first")
        }

        override suspend fun shell(command: String): ShellResult {
            live()
            if (issued.readOnly && !ReadOnlyCommands.allows(command)) throw IOException("Read-only mode: command not approved")
            return raw.shell(command)
        }
        override suspend fun push(bytes: ByteArray, remotePath: String) {
            writable()
            raw.push(bytes, remotePath)
        }
        override suspend fun reboot() {
            writable()
            raw.reboot()
        }
        override fun install(source: Source, size: Long, vararg options: String) {
            writable()
            raw.install(source, size, *options)
        }
        override fun installMultiple(apks: List<File>, vararg options: String) {
            writable()
            raw.installMultiple(apks, *options)
        }
        override fun push(source: Source, remotePath: String, mode: Int, lastModifiedMs: Long) {
            writable()
            raw.push(source, remotePath, mode, lastModifiedMs)
        }
        override fun pull(sink: Sink, remotePath: String) {
            live()
            raw.pull(sink, remotePath)
        }
        override fun list(remoteDir: String): List<RemoteEntry> {
            live()
            return raw.list(remoteDir)
        }
        override suspend fun exec(command: String): AdbPipe {
            writable()
            val pipe = raw.exec(command)
            return object : AdbPipe {
                override val stdin: BufferedSink get() { writable(); return pipe.stdin }
                override val stdout: BufferedSource get() { live(); return pipe.stdout }
                override fun close() = pipe.close()
            }
        }
        override suspend fun openShell(): ShellChannel? {
            advanced()
            val channel = raw.openShell() ?: return null
            return object : ShellChannel {
                override fun read(): ShellPacket { advanced(); return channel.read() }
                override fun write(bytes: ByteArray) { advanced(); channel.write(bytes) }
                override fun close() = channel.close()
            }
        }
        override fun close() = raw.close()
    }
}

/** Exact audited monitoring commands, with a few strictly typed read-only parameter shapes.
 * Never accept a command merely because it starts with a read-only verb.
 */
internal object ReadOnlyCommands {
    private val exact = setOf(
        Commands.FAST, Commands.SLOW, Commands.LIGHT, Commands.MEDIUM, Commands.ADDRESS,
        Commands.SOCKETS, Commands.TRAFFIC, Commands.PACKAGES, Commands.USER_PACKAGES,
        Commands.SYSTEM_PACKAGES, Commands.ENABLED_STATES, Commands.HOME_ACTIVITY,
        Commands.HOME_ACTIVITIES, Commands.LAUNCHABLE, Commands.TV_LAUNCHABLE + " 2>/dev/null",
        Commands.A11Y_SERVICES, Commands.A11Y_ON, Commands.RESUMED,
        "echo", "ps", "getprop", "pm list packages", "pm list packages -d",
        "pm list packages --show-versioncode", "settings get secure android_id",
        "dumpsys adb", "cat /proc/net/tcp6 /proc/net/tcp 2>/dev/null",
        "dumpsys window | grep -E 'mCurrentFocus|mFocusedWindow|UsbDebugging'",
        "dumpsys audio 2>/dev/null | grep -e mFixedVolumeDevices -e '^- STREAM_MUSIC:' -A12",
        "dumpsys audio 2>/dev/null | grep -A12 '^- STREAM_MUSIC:'",
        "dumpsys input | sed -n '/Event Hub State/,/Input Reader State/p'",
        "dumpsys bluetooth_manager | sed -n '/Bonded devices:/,/^\\s*\$/p'",
        "sm list-volumes public", "dumpsys hdmi_control", "dumpsys audio",
        "df -k /data",
    ) + Tweak.entries.map { t -> t.keys.joinToString("; ") { "settings get global $it" } }

    private val prop = Regex("getprop (?:ro\\.[A-Za-z0-9._-]{1,100}|persist\\.adb\\.wifi\\.guid|service\\.adb\\.tls\\.port)")
    private val pkg = Regex("dumpsys package [A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")
    private val installed = Regex("pm path [A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+ 2>/dev/null")
    private val volume = Regex("df -k /storage/[A-Za-z0-9-]{1,64}")
    private val mount = Regex("dumpsys mount \\| grep -F 'fsUuid=[A-Za-z0-9-]{1,64}'")

    fun allows(command: String): Boolean {
        if (command in exact || prop.matches(command) || pkg.matches(command) ||
            installed.matches(command) || volume.matches(command) || mount.matches(command)) return true
        // Model identification uses a bounded sequence of fixed getprop shapes only.
        val parts = command.split("; ")
        return parts.size in 2..12 && parts.all(prop::matches)
    }
}
