// SPDX-License-Identifier: GPL-3.0-only
package app.tellyscope.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val LOCAL_DATA_BASE = "asset://catalogs/data/"
internal const val LOCAL_LISTS_BASE = "asset://catalogs/devices/"

internal fun catalogAssetPath(address: String): String {
    val base = listOf(LOCAL_DATA_BASE, LOCAL_LISTS_BASE).firstOrNull { address.startsWith(it) }
        ?: throw IllegalArgumentException("Only bundled catalog addresses are allowed")
    val relative = address.removePrefix(base)
    require(relative.split('/').all { it.matches(Regex("[A-Za-z0-9._-]+")) && it != "." && it != ".." }) {
        "Invalid bundled catalog path"
    }
    return base.removePrefix("asset://") + relative
}

internal fun bundledCatalogFetch(context: Context): suspend (String) -> ByteArray = { address ->
    withContext(Dispatchers.IO) {
        context.assets.open(catalogAssetPath(address)).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= 2 * 1024 * 1024) { "Catalog asset exceeds limit" }
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
    }
}
