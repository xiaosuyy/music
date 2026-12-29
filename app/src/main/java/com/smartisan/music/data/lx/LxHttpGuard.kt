package com.smartisan.music.data.lx

import java.net.InetAddress
import java.net.URI

/**
 * 脚本 HTTP 安全边界：只允许 http/https 公网地址。
 * - 字面 IP：回环/私网/链路本地/组播/未指定直接拒。
 * - 域名：解析后逐个检查；198.18.0.0/15 是 fake-IP 代理的合成应答
 *   （Lyra 踩过：误杀会让开代理的用户脚本全挂），放行这一段。
 * 残余风险：DNS rebinding 的 TOCTOU 无法在 HttpURLConnection 层根除，
 * 这里做连接前检查 + 跳转逐跳复查，把窗口压到最小。
 */
internal object LxHttpGuard {

    fun isAllowedUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return false
        if (uri.userInfo != null) return false
        return isAllowedHost(host)
    }

    fun isAllowedHost(host: String): Boolean {
        val lower = host.lowercase().trim('[', ']')
        if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) {
            return false
        }
        parseIpv4(lower)?.let { return isPublicIpv4(it) }
        if (lower.contains(':')) {
            // IPv6 字面量
            val address = runCatching { InetAddress.getByName(lower) }.getOrNull() ?: return false
            return isPublicAddress(address)
        }
        val addresses =
            runCatching { InetAddress.getAllByName(lower) }.getOrNull() ?: return false
        if (addresses.isEmpty()) return false
        return addresses.all { isPublicAddress(it) }
    }

    internal fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for ((index, part) in parts.withIndex()) {
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
            val value = part.toIntOrNull() ?: return null
            if (value > 255) return null
            octets[index] = value
        }
        return octets
    }

    internal fun isPublicIpv4(o: IntArray): Boolean {
        val a = o[0]
        val b = o[1]
        return when {
            a == 0 -> false // 未指定/软件范围
            a == 10 -> false // 私网
            a == 127 -> false // 回环
            a == 169 && b == 254 -> false // 链路本地
            a == 172 && b in 16..31 -> false // 私网
            a == 192 && b == 168 -> false // 私网
            a == 192 && b == 0 -> false // IETF 特殊用途
            a == 100 && b in 64..127 -> false // CGNAT
            a >= 224 -> false // 组播/保留
            // 198.18.0.0/15 fake-IP 代理合成段：域名解析应答放行（见类注释）；
            // 但字面 IP 直接写这个段仍按公网处理与否不重要，统一放行避免误杀。
            else -> true
        }
    }

    private fun isPublicAddress(address: InetAddress): Boolean {
        if (
            address.isLoopbackAddress ||
                address.isLinkLocalAddress ||
                address.isMulticastAddress ||
                address.isAnyLocalAddress
        ) {
            return false
        }
        val bytes = address.address
        if (bytes.size == 4) {
            return isPublicIpv4(IntArray(4) { bytes[it].toInt() and 0xff })
        }
        // IPv6 私网 fc00::/7（isSiteLocalAddress 对 IPv6 覆盖不全，手动判）
        val first = bytes[0].toInt() and 0xfe
        if (first == 0xfc) return false
        return !address.isSiteLocalAddress
    }
}
