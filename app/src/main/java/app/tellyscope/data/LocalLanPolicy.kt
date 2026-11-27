// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.InetAddress

/** A numeric, non-public unicast destination in a directly attached Wi-Fi/Ethernet prefix.
 * Reject DNS names before any resolution. No default route, cellular or VPN prefix grants access.
 * The current Kadb API does not expose a public per-socket Network binding hook; this is a
 * destination admission check, not an OS-level firewall or a cryptographic peer identity.
 */
internal object LocalLanPolicy {
    fun numericLocalAddress(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.matches(Regex("0|[1-9][0-9]{0,2}")) }) {
            val n = parts.map { it.toInt() }
            if (n.any { it !in 0..255 }) return null
            val local = n[0] == 10 || (n[0] == 172 && n[1] in 16..31) ||
                (n[0] == 192 && n[1] == 168) || (n[0] == 169 && n[1] == 254)
            return if (local) n.map { it.toByte() }.toByteArray() else null
        }
        // Unscoped IPv6 ULA only; link-local IPv6 requires interface-scoped socket support.
        if (!host.contains(':') || !host.matches(Regex("[0-9A-Fa-f:]{2,39}"))) return null
        val bytes = runCatching { InetAddress.getByName(host).address }.getOrNull() ?: return null
        return bytes.takeIf { it.size == 16 && (it[0].toInt() and 0xfe) == 0xfc }
    }

    fun inPrefix(target: ByteArray, self: ByteArray, prefix: Int): Boolean {
        if (target.size != self.size || prefix !in 1..self.size * 8 || target.contentEquals(self)) return false
        val full = prefix / 8
        if ((0 until full).any { target[it] != self[it] }) return false
        val rest = prefix % 8
        if (rest != 0) {
            val mask = (0xff shl (8 - rest)) and 0xff
            if (((target[full].toInt() xor self[full].toInt()) and mask) != 0) return false
        }
        // IPv4 network and broadcast addresses aren't TV endpoints (except /31 point-to-point).
        if (target.size == 4 && prefix <= 30) {
            val hostBits = (prefix until 32).map { bit ->
                (target[bit / 8].toInt() ushr (7 - bit % 8)) and 1
            }
            if (hostBits.all { it == 0 } || hostBits.all { it == 1 }) return false
        }
        return true
    }

    @Suppress("DEPRECATION")
    fun allows(context: Context, host: String): Boolean {
        val target = numericLocalAddress(host) ?: return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return runCatching {
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@any false
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                        !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return@any false
                cm.getLinkProperties(network)?.linkAddresses.orEmpty().any {
                    inPrefix(target, it.address.address, it.prefixLength)
                }
            }
        }.getOrDefault(false)
    }
}
