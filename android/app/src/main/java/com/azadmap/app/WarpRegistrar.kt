package com.azadmap.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.Base64

/**
 * Generates a Curve25519 keypair and registers a free Cloudflare WARP device,
 * then returns a sing-box WireGuard outbound configuration.
 *
 * This uses Cloudflare's public device-registration endpoint, the same technique
 * used by open-source WARP clients. The generated identity is stored only on
 * the user's device; nothing is sent to the developers of this app.
 */
object WarpRegistrar {
    private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val MASK = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.ONE)
    private val A24 = BigInteger.valueOf(121665)
    private val BASEPOINT = BigInteger.valueOf(9)

    val ENDPOINTS = listOf(
        "188.114.96.1:2408",
        "162.159.192.1:2408",
        "162.159.193.10:2408",
        "188.114.97.1:2408",
    )

    class WarpResult(val configJson: String, val identityJson: String)

    fun register(endpoint: String = ENDPOINTS.first(), reuseIdentity: String = ""): WarpResult {
        val identity = if (reuseIdentity.isNotBlank()) JSONObject(reuseIdentity) else createIdentity()
        val privateKeyB64 = identity.getString("private_key")
        val publicKeyUrlB64 = identity.getString("public_key_url")
        val privateBytes = Base64.getDecoder().decode(privateKeyB64)
        val publicBytes = x25519(privateBytes, BASEPOINT)

        val regUrl = "https://api.cloudflareclient.com/v0a3771/reg"
        val payload = JSONObject()
            .put("install_id", "")
            .put("tos", "2026-01-01T00:00:00.000Z")
            .put("key", base64UrlNoPad(publicBytes))
            .put("fcm_token", "")
            .put("type", "Android")
            .put("locale", "fa_IR")

        val conn = URL(regUrl).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("User-Agent", "AzadMap/1.0 (Android)")
        conn.doOutput = true
        conn.outputStream.use { out: OutputStream ->
            out.write(payload.toString().toByteArray(Charsets.UTF_8))
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            .bufferedReader().use { it.readText() }
        conn.disconnect()
        if (code !in 200..299) {
            throw IllegalStateException("ثبت WARP ناموفق بود (HTTP $code): ${body.take(200)}")
        }

        val result = JSONObject(body).optJSONObject("result")
            ?: throw IllegalStateException("پاسخ معتبری از Cloudflare دریافت نشد")
        val configField = result.opt("config")
        var peerPub = ""
        var assignedV4 = "172.16.0.2"
        var assignedV6 = "2606:470:110:8f::2"
        var resolvedEndpoint = endpoint

        if (configField is JSONObject) {
            val peers = configField.optJSONArray("peers")
            if (peers != null && peers.length() > 0) {
                val p0 = peers.getJSONObject(0)
                peerPub = p0.optString("public_key", "")
                p0.optString("endpoint", "").takeIf { it.isNotEmpty() }?.let { resolvedEndpoint = it }
            }
            val iface = configField.optJSONObject("interface")
            val addrs = iface?.optJSONArray("addresses")
            if (addrs != null && addrs.length() > 0) {
                val first = addrs.getString(0)
                if (first.contains(':')) assignedV6 = first else assignedV4 = first
                if (addrs.length() > 1) {
                    val second = addrs.getString(1)
                    if (second.contains(':')) assignedV6 = second else assignedV4 = second
                }
            }
        } else if (configField is String) {
            // Older API returns an INI-style WireGuard config.
            for (line in configField.lines()) {
                when {
                    line.startsWith("PublicKey =") -> peerPub = line.substringAfter("=").trim()
                    line.startsWith("Endpoint =") -> resolvedEndpoint = line.substringAfter("=").trim()
                    line.startsWith("Address =") -> {
                        val parts = line.substringAfter("=").trim().split(",").map { it.trim() }
                        parts.forEach { a ->
                            if (a.contains(':')) assignedV6 = a else assignedV4 = a
                        }
                    }
                }
            }
        }
        if (peerPub.isBlank()) {
            peerPub = result.optString("public_key", "")
        }
        require(peerPub.isNotBlank()) { "کلید عمومی WARP در پاسخ یافت نشد" }

        val hostPort = splitEndpoint(resolvedEndpoint)
        identity.put("token", result.optString("token", ""))
            .put("id", result.optString("id", ""))
            .put("peer_public_key", peerPub)
            .put("endpoint", resolvedEndpoint)

        val outbound = JSONObject()
            .put("type", "wireguard")
            .put("tag", "proxy")
            .put("server", hostPort.first)
            .put("server_port", hostPort.second)
            .put("private_key", privateKeyB64)
            .put("public_key", peerPub)
            .put("local_address", JSONArray().put(assignedV4).put(assignedV6))
            .put("mtu", 1280)
            .put("reserved", JSONArray().put(0).put(0).put(0))

        val fullConfig = ConfigBuilder.build(
            JSONObject().put("outbounds", JSONArray().put(outbound)).toString(),
            antiFilter = false,
        )
        return WarpResult(fullConfig, identity.toString())
    }

    private fun splitEndpoint(ep: String): Pair<String, Int> {
        val idx = ep.lastIndexOf(':')
        return if (idx > 0) {
            ep.substring(0, idx).removePrefix("[").removeSuffix("]") to (ep.substring(idx + 1).toIntOrNull() ?: 2408)
        } else {
            ep to 2408
        }
    }

    private fun createIdentity(): JSONObject {
        val private = ByteArray(32).also { SecureRandom().nextBytes(it) }
        // Clamp private scalar as required by RFC 7748.
        private[0] = (private[0].toInt() and 248).toByte()
        private[31] = ((private[31].toInt() and 127) or 64).toByte()
        val pub = x25519(private, BASEPOINT)
        return JSONObject()
            .put("private_key", Base64.getEncoder().encodeToString(private))
            .put("public_key_url", base64UrlNoPad(pub))
    }

    private fun base64UrlNoPad(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun leToBig(bytes: ByteArray): BigInteger {
        val copy = bytes.copyOf()
        reverse(copy)
        return BigInteger(1, copy)
    }

    private fun bigToLe(value: BigInteger): ByteArray {
        var v = value
        val out = ByteArray(32)
        for (i in 0 until 32) {
            out[i] = (v and BigInteger.valueOf(255)).toByte()
            v = v.shiftRight(8)
        }
        return out
    }

    private fun reverse(a: ByteArray) {
        var i = 0
        var j = a.size - 1
        while (i < j) {
            val t = a[i]; a[i] = a[j]; a[j] = t
            i++; j--
        }
    }

    /** RFC 7748 X25519 scalar multiplication with clamped scalar. */
    private fun x25519(scalarBytes: ByteArray, uCoordinate: BigInteger): ByteArray {
        val k = leToBig(scalarBytes)
        var x1 = uCoordinate and MASK
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = 0

        for (t in 254 downTo 0) {
            val kt = ((k.shiftRight(t)) and BigInteger.ONE).toInt()
            swap = swap xor kt
            if (swap == 1) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = kt
            val a = (x2 + z2).mod(P)
            val aa = (a * a).mod(P)
            val b = (x2 - z2).mod(P)
            val bb = (b * b).mod(P)
            val e = (aa - bb).mod(P)
            val c = (x3 + z3).mod(P)
            val d = (x3 - z3).mod(P)
            val da = (d * a).mod(P)
            val cb = (c * b).mod(P)
            x3 = ((da + cb).pow(2)).mod(P)
            z3 = (x1 * ((da - cb).pow(2))).mod(P)
            x2 = (aa * bb).mod(P)
            z2 = (e * (aa + A24 * e)).mod(P)
        }
        if (swap == 1) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }
        val inv = z2.modInverse(P)
        return bigToLe((x2 * inv).mod(P))
    }

}
