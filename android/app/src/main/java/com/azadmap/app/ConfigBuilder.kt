package com.azadmap.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Base64

/**
 * Converts common proxy share links (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC)
 * or a full sing-box JSON config into a complete sing-box configuration with a TUN inbound.
 * No third-party servers are bundled — the user supplies their own node or activates WARP.
 */
object ConfigBuilder {
    private const val TAG = "proxy"

    fun build(rawInput: String, antiFilter: Boolean = true, bypassIran: Boolean = false): String {
        val input = rawInput.trim()
        require(input.isNotEmpty()) { "پیکربندی خالی است" }

        val root = if (input.startsWith("{")) {
            JSONObject(input)
        } else {
            val outbound = parseShareLink(input, antiFilter)
            JSONObject().put("outbounds", JSONArray().put(outbound))
        }

        if (!root.has("log")) {
            root.put("log", JSONObject().put("level", "info").put("timestamp", true))
        }

        val inbounds = root.optJSONArray("inbounds") ?: JSONArray()
        if (!root.has("inbounds") || inbounds.length() == 0) {
            inbounds.put(
                JSONObject()
                    .put("type", "tun")
                    .put("tag", "tun-in")
                    .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
                    .put("mtu", 9000)
                    .put("auto_route", true)
                    .put("strict_route", false)
                    .put("stack", "gvisor")
                    .put("platform", JSONObject().put("http_proxy", JSONObject().put("enabled", false))),
            )
            root.put("inbounds", inbounds)
        }

        if (!root.has("dns")) {
            root.put(
                "dns",
                JSONObject()
                    .put(
                        "servers",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("tag", "remote-dns")
                                    .put("type", "https")
                                    .put("server", "1.1.1.1")
                                    .put("server_port", 443)
                                    .put("url", "https://cloudflare-dns.com/dns-query")
                                    .put("detour", TAG),
                            ),
                    )
                    .put("final", "remote-dns"),
            )
        }

        val outbounds = root.getJSONArray("outbounds")
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.getJSONObject(i)
            if (!ob.has("tag")) ob.put("tag", if (i == 0) TAG else "outbound-$i")
            if (antiFilter && ob.has("tls")) {
                val tls = ob.getJSONObject("tls")
                if (!tls.has("utls")) {
                    tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", "chrome"))
                }
                if (!tls.has("fragment")) {
                    tls.put("fragment", "segment")
                }
            }
            if (ob.optString("type") == "wireguard" && ob.has("private_key")) {
                // WireGuard requires a matching reserved bytes field on some networks.
                if (!ob.has("reserved")) {
                    ob.put("reserved", JSONArray().put(0).put(0).put(0))
                }
            }
        }
        val firstTag = outbounds.getJSONObject(0).optString("tag", TAG)
        if (!hasOutbound(outbounds, "direct")) {
            outbounds.put(JSONObject().put("type", "direct").put("tag", "direct"))
        }
        if (!hasOutbound(outbounds, "block")) {
            outbounds.put(JSONObject().put("type", "block").put("tag", "block"))
        }

        val route = root.optJSONObject("route") ?: JSONObject()
        if (!route.has("rules")) {
            val rules = JSONArray()
            if (bypassIran) {
                rules.put(
                    JSONObject()
                        .put("geoip", JSONArray().put("ir"))
                        .put("outbound", "direct"),
                )
                rules.put(
                    JSONObject()
                        .put("geosite", JSONArray().put("ir"))
                        .put("outbound", "direct"),
                )
            }
            rules.put(JSONObject().put("ip_is_private", true).put("outbound", "direct"))
            route.put("rules", rules)
        }
        if (!route.has("final")) route.put("final", firstTag)
        if (!route.has("auto_detect_interface")) route.put("auto_detect_interface", true)
        root.put("route", route)

        return root.toString(2)
    }

    private fun hasOutbound(arr: JSONArray, tag: String): Boolean {
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).optString("tag") == tag) return true
        }
        return false
    }

    private fun parseShareLink(link: String, antiFilter: Boolean): JSONObject = when {
        link.startsWith("vless://") -> parseVless(link, antiFilter)
        link.startsWith("trojan://") -> parseTrojan(link, antiFilter)
        link.startsWith("vmess://") -> parseVmess(link, antiFilter)
        link.startsWith("ss://") -> parseShadowsocks(link)
        link.startsWith("hy2://") || link.startsWith("hysteria2://") -> parseHysteria2(link)
        link.startsWith("tuic://") -> parseTuic(link)
        else -> throw IllegalArgumentException(
            "پیکربندی پشتیبانی‌نمی‌شود. یک لینک vless/trojan/vmess/ss/hy2/tuic یا JSON کامل sing-box وارد کنید.",
        )
    }

    private fun parseParams(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        return query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx < 0) return@mapNotNull null
            val k = URLDecoder.decode(part.substring(0, idx), "UTF-8")
            val v = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            k.lowercase() to v
        }.toMap()
    }

    private fun applyTransport(ob: JSONObject, params: Map<String, String>) {
        val type = params["type"] ?: "tcp"
        if (type == "tcp" || type == "raw") return
        val transport = JSONObject().put("type", type)
        when (type) {
            "ws", "httpupgrade" -> {
                params["host"]?.let { transport.put("host", it) }
                params["path"]?.let { transport.put("path", it) }
            }
            "grpc" -> params["serviceName"]?.let { transport.put("service_name", it) }
            "http" -> {
                params["host"]?.let { transport.put("host", JSONArray().put(it)) }
                params["path"]?.let { transport.put("path", it) }
            }
            "quic" -> params["quicSecurity"]?.let { transport.put("quic", JSONObject().put("encryption", it)) }
        }
        ob.put("transport", transport)
    }

    private fun applyTls(ob: JSONObject, params: Map<String, String>, antiFilter: Boolean): Boolean {
        val security = (params["security"] ?: "none").lowercase()
        if (security == "none" || security == "real") return false
        val tls = JSONObject().put("enabled", true)
        params["sni"]?.let { tls.put("server_name", it) }
        params["alpn"]?.let { tls.put("alpn", it.split(",").map { s -> s.trim() }) }
        if (params["allowInsecure"] == "1" || params["insecure"] == "1") {
            tls.put("insecure", true)
        }
        if (antiFilter) {
            tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", params["fp"] ?: "chrome"))
            tls.put("fragment", "segment")
        }
        if (security == "reality") {
            val reality = JSONObject().put("enabled", true)
            params["pbk"]?.let { reality.put("public_key", it) }
            params["sid"]?.let { reality.put("short_id", it) }
            tls.put("reality", reality)
        }
        ob.put("tls", tls)
        return security == "reality"
    }

    private fun parseVless(link: String, antiFilter: Boolean): JSONObject {
        val rest = link.removePrefix("vless://")
        val (authority, rawQuery) = splitAuthority(rest)
        val (uuid, server, port) = splitAuthorityUser(authority)
        val params = parseParams(rawQuery)
        val ob = JSONObject()
            .put("type", "vless")
            .put("tag", TAG)
            .put("server", server)
            .put("server_port", port.toIntOrNull() ?: 443)
            .put("uuid", uuid)
        params["encryption"]?.takeIf { it != "none" }?.let { ob.put("flow", it) }
        val isReality = applyTls(ob, params, antiFilter)
        if (isReality && (params["flow"] ?: "xtls-rprx-vision").isNotEmpty()) {
            ob.put("flow", params["flow"] ?: "xtls-rprx-vision")
        }
        applyTransport(ob, params)
        return ob
    }

    private fun parseTrojan(link: String, antiFilter: Boolean): JSONObject {
        val rest = link.removePrefix("trojan://")
        val (authority, rawQuery) = splitAuthority(rest)
        val (password, server, port) = splitAuthorityUser(authority)
        val params = parseParams(rawQuery)
        val ob = JSONObject()
            .put("type", "trojan")
            .put("tag", TAG)
            .put("server", server)
            .put("server_port", port.toIntOrNull() ?: 443)
            .put("password", password)
        applyTls(ob, params + mapOf("security" to "tls"), antiFilter)
        applyTransport(ob, params)
        return ob
    }

    private fun parseVmess(link: String, antiFilter: Boolean): JSONObject {
        val encoded = link.removePrefix("vmess://").substringBefore('#')
        val padded = encoded.replace('-', '+').replace('_', '/').let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        val json = JSONObject(String(Base64.getDecoder().decode(padded), Charsets.UTF_8))
        val ob = JSONObject()
            .put("type", "vmess")
            .put("tag", TAG)
            .put("server", json.optString("add"))
            .put("server_port", json.optString("port").toIntOrNull() ?: 443)
            .put("uuid", json.optString("id"))
            .put("alter_id", json.optInt("aid", 0))
            .put("security", json.optString("scy", "auto"))
        val params = mutableMapOf<String, String>()
        if (json.optString("tls") == "tls") {
            params["security"] = "tls"
            json.optString("sni").takeIf { it.isNotEmpty() }?.let { params["sni"] = it }
        }
        applyTls(ob, params, antiFilter)
        val net = json.optString("net", "tcp")
        if (net != "tcp") {
            val tr = JSONObject().put("type", net)
            when (net) {
                "ws" -> {
                    tr.put("path", json.optString("path", "/"))
                    json.optString("host").takeIf { it.isNotEmpty() }?.let { tr.put("host", it) }
                }
                "grpc" -> tr.put("service_name", json.optString("path", ""))
                "h2" -> {
                    tr.put("path", json.optString("path", "/"))
                    json.optString("host").takeIf { it.isNotEmpty() }?.let { tr.put("host", JSONArray().put(it)) }
                }
            }
            ob.put("transport", tr)
        }
        return ob
    }

    private fun parseShadowsocks(link: String): JSONObject {
        val rest = link.removePrefix("ss://").substringBefore('#')
        val (userInfo, authority) = if (rest.contains('@')) {
            val idx = rest.lastIndexOf('@')
            rest.substring(0, idx) to rest.substring(idx + 1)
        } else {
            val decoded = String(base64UrlDecode(rest), Charsets.UTF_8)
            val idx = decoded.lastIndexOf('@')
            decoded.substring(0, idx) to decoded.substring(idx + 1)
        }
        val decodedUser = String(base64UrlDecode(userInfo), Charsets.UTF_8)
        val colon = decodedUser.indexOf(':')
        val method = if (colon >= 0) decodedUser.substring(0, colon) else "aes-256-gcm"
        val password = if (colon >= 0) decodedUser.substring(colon + 1) else ""
        val (server, port) = splitHostPort(authority)
        return JSONObject()
            .put("type", "shadowsocks")
            .put("tag", TAG)
            .put("server", server)
            .put("server_port", port.toIntOrNull() ?: 8388)
            .put("method", method)
            .put("password", password)
    }

    private fun parseHysteria2(link: String): JSONObject {
        val isV2 = link.startsWith("hy2://")
        val rest = link.substringAfter("://")
        val (authority, rawQuery) = splitAuthority(rest)
        val (password, server, port) = splitAuthorityUser(authority)
        val params = parseParams(rawQuery)
        val ob = JSONObject()
            .put("type", "hysteria2")
            .put("tag", TAG)
            .put("server", server)
            .put("server_port", port.toIntOrNull() ?: 443)
            .put("password", password)
        val tls = JSONObject().put("enabled", true)
        params["sni"]?.let { tls.put("server_name", it) }
        params["insecure"]?.let { tls.put("insecure", it == "1") }
        if (!isV2) params["obfs"]?.let { ob.put("obfs", JSONObject().put("type", "salamander").put("password", it)) }
        ob.put("tls", tls)
        return ob
    }

    private fun parseTuic(link: String): JSONObject {
        val rest = link.removePrefix("tuic://")
        val (authority, rawQuery) = splitAuthority(rest)
        val (userInfo, server, port) = splitAuthorityUser(authority)
        val colon = userInfo.indexOf(':')
        val params = parseParams(rawQuery)
        val ob = JSONObject()
            .put("type", "tuic")
            .put("tag", TAG)
            .put("server", server)
            .put("server_port", port.toIntOrNull() ?: 443)
            .put("uuid", if (colon >= 0) userInfo.substring(0, colon) else userInfo)
            .put("password", if (colon >= 0) userInfo.substring(colon + 1) else "")
            .put("congestion_control", params["congestion_control"] ?: "bbr")
        val tls = JSONObject().put("enabled", true)
        params["sni"]?.let { tls.put("server_name", it) }
        params["alpn"]?.let { tls.put("alpn", it.split(",").map { s -> s.trim() }) }
        params["insecure"]?.let { tls.put("insecure", it == "1") }
        ob.put("tls", tls)
        return ob
    }

    private fun splitAuthority(rest: String): Pair<String, String> {
        val noFragment = rest.substringBefore('#')
        val q = noFragment.indexOf('?')
        return if (q >= 0) noFragment.substring(0, q) to noFragment.substring(q + 1) else noFragment to ""
    }

    private fun splitAuthorityUser(authority: String): Triple<String, String, String> {
        val at = authority.lastIndexOf('@')
        val user = if (at >= 0) authority.substring(0, at) else ""
        val hostPort = if (at >= 0) authority.substring(at + 1) else authority
        val (server, port) = splitHostPort(hostPort)
        return Triple(URLDecoder.decode(user, "UTF-8"), server, port)
    }

    private fun splitHostPort(hostPort: String): Pair<String, String> {
        val raw = hostPort.trim().removePrefix("[").replace("]", "")
        val idx = raw.lastIndexOf(':')
        return if (idx >= 0) raw.substring(0, idx) to raw.substring(idx + 1) else raw to "443"
    }

    private fun base64UrlDecode(input: String): ByteArray {
        val padded = input.replace('-', '+').replace('_', '/').let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        return Base64.getDecoder().decode(padded)
    }
}
