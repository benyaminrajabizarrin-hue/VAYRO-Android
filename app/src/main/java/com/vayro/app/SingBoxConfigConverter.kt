package com.vayro.app

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Converts supported share links to sing-box outbound objects.
 * This intentionally fails closed for unsupported transports/security modes.
 */
object SingBoxConfigConverter {
    fun convertShareLink(rawLink: String): JSONObject {
        val raw = rawLink.trim()
        require(raw.isNotEmpty()) { "Empty server link" }
        val scheme = raw.substringBefore("://", "").lowercase()
        return when (scheme) {
            "vless" -> convertVless(raw)
            "vmess" -> convertVmess(raw)
            "trojan" -> convertTrojan(raw)
            "ss", "shadowsocks" -> convertShadowsocks(raw)
            else -> throw IllegalArgumentException("Unsupported protocol: $scheme")
        }
    }

    fun buildTunConfig(rawLink: String): String {
        val outbound = convertShareLink(rawLink)
        val config = JSONObject()
            .put("log", JSONObject().put("level", "warn"))
            .put("dns", JSONObject().put("servers", JSONArray().put(JSONObject()
                .put("tag", "remote-dns").put("address", "https://1.1.1.1/dns-query")
                .put("detour", "direct"))).put("final", "remote-dns"))
            .put("inbounds", JSONArray().put(JSONObject()
                .put("type", "tun").put("tag", "tun-in")
                .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
                .put("auto_route", true).put("stack", "system")))
            .put("outbounds", JSONArray().put(outbound)
                .put(JSONObject().put("type", "direct").put("tag", "direct")))
            .put("route", JSONObject().put("final", "proxy"))
        return config.toString()
    }

    private fun convertVless(raw: String): JSONObject {
        val uri = URI(raw)
        val uuid = decode(uri.rawUserInfo.orEmpty())
        require(uuid.isNotBlank()) { "VLESS UUID is missing" }
        val query = query(uri.rawQuery)
        val tls = tlsOptions(query, requiredHost(uri))
        val outbound = JSONObject()
            .put("type", "vless").put("tag", "proxy")
            .put("server", requiredHost(uri)).put("server_port", requiredPort(uri))
            .put("uuid", uuid)
        val flow = query["flow"].orEmpty()
        if (flow.isNotBlank()) outbound.put("flow", flow)
        addTransport(outbound, query)
        if (tls != null) outbound.put("tls", tls)
        return outbound
    }

    private fun convertTrojan(raw: String): JSONObject {
        val uri = URI(raw)
        val password = decode(uri.rawUserInfo.orEmpty())
        require(password.isNotBlank()) { "Trojan password is missing" }
        val query = query(uri.rawQuery)
        val outbound = JSONObject()
            .put("type", "trojan").put("tag", "proxy")
            .put("server", requiredHost(uri)).put("server_port", requiredPort(uri))
            .put("password", password)
        addTransport(outbound, query)
        outbound.put("tls", tlsOptions(query, requiredHost(uri)) ?: JSONObject().put("enabled", true)
            .put("server_name", query["sni"] ?: uri.host))
        return outbound
    }

    private fun convertVmess(raw: String): JSONObject {
        val encoded = raw.substringAfter("://").substringBefore('#').substringBefore('?')
        val decoded = decodeBase64(encoded)
        val vmess = JSONObject(decoded)
        val host = vmess.optString("add")
        val port = vmess.optInt("port")
        val uuid = vmess.optString("id")
        require(host.isNotBlank() && port in 1..65535 && uuid.isNotBlank()) { "Invalid VMess fields" }
        val outbound = JSONObject().put("type", "vmess").put("tag", "proxy")
            .put("server", host).put("server_port", port).put("uuid", uuid)
            .put("alter_id", vmess.optInt("aid", 0))
            .put("security", vmess.optString("scy").ifBlank { "auto" })
        val net = vmess.optString("net", "tcp")
        if (net == "ws") {
            outbound.put("transport", JSONObject().put("type", "ws")
                .put("path", vmess.optString("path", "/"))
                .put("headers", JSONObject().put("Host", vmess.optString("host", host))))
        } else if (net == "grpc") {
            outbound.put("transport", JSONObject().put("type", "grpc")
                .put("service_name", vmess.optString("path")))
        } else {
            require(net == "tcp") { "VMess transport '$net' is not supported yet" }
        }
        val tlsEnabled = vmess.optString("tls").equals("tls", true)
        if (tlsEnabled) {
            outbound.put("tls", JSONObject().put("enabled", true)
                .put("server_name", vmess.optString("sni").ifBlank { vmess.optString("host", host) }))
        }
        return outbound
    }

    private fun convertShadowsocks(raw: String): JSONObject {
        val uri = URI(raw)
        var method: String
        var password: String
        var host: String
        var port: Int
        val userInfo = uri.rawUserInfo
        if (userInfo != null) {
            val decoded = decode(userInfo).let { if (it.contains(":")) it else decodeBase64(it) }
            val pair = decoded.split(":", limit = 2)
            require(pair.size == 2) { "Invalid Shadowsocks credentials" }
            method = pair[0]; password = pair[1]
            host = requiredHost(uri); port = requiredPort(uri)
        } else {
            val authority = raw.substringAfter("://").substringBefore('#').substringBefore('?')
            val decoded = decodeBase64(authority.substringBefore('@'))
            val pair = decoded.split(":", limit = 2)
            require(pair.size == 2) { "Invalid Shadowsocks credentials" }
            method = pair[0]; password = pair[1]
            val serverPart = authority.substringAfter('@', "")
            require(serverPart.isNotBlank()) { "Shadowsocks server is missing" }
            val parsed = URI("ss://$serverPart")
            host = requiredHost(parsed); port = requiredPort(parsed)
        }
        require(method.isNotBlank() && password.isNotBlank()) { "Shadowsocks method/password missing" }
        return JSONObject().put("type", "shadowsocks").put("tag", "proxy")
            .put("server", host).put("server_port", port)
            .put("method", method).put("password", password)
    }

    private fun addTransport(outbound: JSONObject, query: Map<String, String>) {
        when (query["type"] ?: query["network"] ?: "tcp") {
            "tcp", "raw", "" -> Unit
            "ws" -> {
                val transport = JSONObject().put("type", "ws").put("path", query["path"] ?: "/")
                query["host"]?.takeIf { it.isNotBlank() }?.let {
                    transport.put("headers", JSONObject().put("Host", it))
                }
                outbound.put("transport", transport)
            }
            "grpc" -> outbound.put("transport", JSONObject().put("type", "grpc")
                .put("service_name", query["serviceName"] ?: query["service_name"] ?: ""))
            else -> throw IllegalArgumentException("Unsupported transport")
        }
    }

    private fun tlsOptions(query: Map<String, String>, defaultServerName: String): JSONObject? {
        val security = query["security"] ?: query["tls"] ?: return null
        if (security == "none" || security == "false") return null
        require(security == "tls" || security == "reality") { "Unsupported TLS mode" }
        val serverName = query["sni"] ?: query["servername"] ?: defaultServerName
        val tls = JSONObject().put("enabled", true)
            .put("server_name", serverName)
        query["alpn"]?.takeIf { it.isNotBlank() }?.let { value ->
            tls.put("alpn", JSONArray(value.split(',').map(String::trim).filter(String::isNotEmpty)))
        }
        if (query["fp"].orEmpty().isNotBlank()) tls.put("utls", JSONObject()
            .put("enabled", true).put("fingerprint", query["fp"]))
        if (security == "reality") {
            val publicKey = query["pbk"] ?: throw IllegalArgumentException("Reality public key missing")
            tls.put("reality", JSONObject().put("enabled", true).put("public_key", publicKey)
                .put("short_id", query["sid"] ?: ""))
        }
        return tls
    }

    private fun query(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split("&").mapNotNull {
            val parts = it.split("=", limit = 2)
            if (parts.isEmpty()) null else decode(parts[0]) to decode(parts.getOrElse(1) { "" })
        }.toMap()
    }

    private fun requiredHost(uri: URI): String = uri.host?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Server hostname is missing")

    private fun requiredPort(uri: URI): Int = uri.port.takeIf { it in 1..65535 }
        ?: throw IllegalArgumentException("Server port is invalid")

    private fun decode(value: String): String = URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())

    private fun decodeBase64(value: String): String {
        val normalized = value.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return String(Base64.decode(padded, Base64.DEFAULT), StandardCharsets.UTF_8)
    }
}
