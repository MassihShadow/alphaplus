package com.alphaplus.vpn.parser

import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a full Xray client config that serves a local SOCKS inbound on
 * 127.0.0.1:10808 (udp enabled) and an HTTP inbound on 127.0.0.1:10809.
 * All routing decisions are explicit; no geoip/geosite files are required.
 */
object XrayConfigBuilder {

    const val SOCKS_PORT = 10808
    const val HTTP_PORT = 10809

    private val PRIVATE_CIDRS = listOf(
        "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8",
        "169.254.0.0/16", "172.16.0.0/12", "192.0.2.0/24", "192.168.0.0/16",
        "198.18.0.0/15", "224.0.0.0/3", "fe80::/64", "fc00::/7", "::1/128"
    )

    fun build(profile: Profile, adDomains: List<String>, dnsServer: String): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))

        val dns = JSONObject()
        dns.put("servers", JSONArray().put(dnsServer))
        root.put("dns", dns)

        val inbounds = JSONArray()
        val socks = JSONObject()
        socks.put("tag", "socks-in")
        socks.put("port", SOCKS_PORT)
        socks.put("listen", "127.0.0.1")
        socks.put("protocol", "socks")
        socks.put("settings", JSONObject().put("udp", true).put("auth", "noauth"))
        socks.put("sniffing", JSONObject().put("enabled", true).put("destOverride", JSONArray().put("http").put("tls")))
        inbounds.put(socks)
        val http = JSONObject()
        http.put("tag", "http-in")
        http.put("port", HTTP_PORT)
        http.put("listen", "127.0.0.1")
        http.put("protocol", "http")
        http.put("settings", JSONObject())
        inbounds.put(http)
        root.put("inbounds", inbounds)

        val outbounds = JSONArray()
        outbounds.put(buildOutbound(profile))
        outbounds.put(
            JSONObject()
                .put("tag", "direct")
                .put("protocol", "freedom")
                .put("settings", JSONObject())
        )
        outbounds.put(
            JSONObject()
                .put("tag", "block")
                .put("protocol", "blackhole")
                .put("settings", JSONObject())
        )
        root.put("outbounds", outbounds)

        val routing = JSONObject()
        val rules = JSONArray()
        if (adDomains.isNotEmpty()) {
            val doms = JSONArray()
            for (d in adDomains) doms.put("domain:" + d.trim().lowercase())
            rules.put(JSONObject().put("type", "field").put("domain", doms).put("outboundTag", "block"))
        }
        val ips = JSONArray()
        for (cidr in PRIVATE_CIDRS) ips.put(cidr)
        rules.put(JSONObject().put("type", "field").put("ip", ips).put("outboundTag", "direct"))
        routing.put("rules", rules)
        root.put("routing", routing)

        return root.toString()
    }

    private fun buildOutbound(profile: Profile): JSONObject {
        val meta = try { JSONObject(profile.meta) } catch (_: Exception) { JSONObject() }
        val ob = JSONObject()
        when (profile.protocol) {
            Protocol.VLESS -> {
                ob.put("tag", "proxy"); ob.put("protocol", "vless")
                val user = JSONObject()
                    .put("id", meta.optString("id"))
                    .put("encryption", meta.optString("encryption").ifBlank { "none" })
                    .put("level", 0)
                meta.optString("flow").takeIf { it.isNotBlank() }?.let { user.put("flow", it) }
                ob.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().put("address", profile.host).put("port", profile.port)
                        .put("users", JSONArray().put(user)))))
                ob.put("streamSettings", buildStream(meta))
            }
            Protocol.VMESS -> {
                ob.put("tag", "proxy"); ob.put("protocol", "vmess")
                val security = meta.optString("security").ifBlank { "auto" }
                val user = JSONObject()
                    .put("id", meta.optString("id"))
                    .put("alterId", meta.optInt("aid", 0))
                    .put("security", if (security == "none" || security == "tls" || security == "reality") "auto" else security)
                    .put("level", 0)
                ob.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().put("address", profile.host).put("port", profile.port)
                        .put("users", JSONArray().put(user)))))
                ob.put("streamSettings", buildStream(meta, meta.optString("security_tls")))
            }
            Protocol.TROJAN -> {
                ob.put("tag", "proxy"); ob.put("protocol", "trojan")
                ob.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().put("address", profile.host).put("port", profile.port)
                        .put("password", meta.optString("secret")))))
                ob.put("streamSettings", buildStream(meta))
            }
            Protocol.SHADOWSOCKS -> {
                ob.put("tag", "proxy"); ob.put("protocol", "shadowsocks")
                ob.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().put("address", profile.host).put("port", profile.port)
                        .put("method", meta.optString("method")).put("password", meta.optString("secret")))))
            }
            Protocol.SOCKS -> {
                ob.put("tag", "proxy"); ob.put("protocol", "socks")
                val srv = JSONObject().put("address", profile.host).put("port", profile.port)
                if (meta.optString("user").isNotBlank()) {
                    srv.put("users", JSONArray().put(
                        JSONObject().put("user", meta.optString("user")).put("pass", meta.optString("secret"))))
                }
                ob.put("settings", JSONObject().put("servers", JSONArray().put(srv)))
            }
            Protocol.HTTP -> {
                ob.put("tag", "proxy"); ob.put("protocol", "http")
                val srv = JSONObject().put("address", profile.host).put("port", profile.port)
                if (meta.optString("user").isNotBlank()) {
                    srv.put("users", JSONArray().put(
                        JSONObject().put("user", meta.optString("user")).put("pass", meta.optString("secret"))))
                }
                ob.put("settings", JSONObject().put("servers", JSONArray().put(srv)))
            }
            Protocol.WIREGUARD -> {
                ob.put("tag", "proxy"); ob.put("protocol", "wireguard")
                val peer = JSONObject()
                    .put("publicKey", meta.optString("wgPublicKey"))
                    .put("endpoint", "${profile.host}:${profile.port}")
                    .put("allowedIps", JSONArray().put("0.0.0.0/0").put("::/0"))
                meta.optString("wgPresharedKey").takeIf { it.isNotBlank() }?.let { peer.put("preSharedKey", it) }
                meta.optString("wgAllowedIps").takeIf { it.isNotBlank() }?.let {
                    val arr = JSONArray()
                    for (s in it.split(',')) arr.put(s.trim())
                    if (arr.length() > 0) peer.put("allowedIps", arr)
                }
                val settings = JSONObject()
                    .put("secretKey", meta.optString("wgPrivateKey"))
                    .put("peers", JSONArray().put(peer))
                meta.optString("wgAddress").takeIf { it.isNotBlank() }?.let {
                    val arr = JSONArray()
                    for (s in it.split(',')) arr.put(s.trim())
                    if (arr.length() > 0) settings.put("address", arr)
                }
                meta.optString("wgReserved").takeIf { it.isNotBlank() }?.let {
                    val arr = JSONArray()
                    for (s in it.split(',')) arr.put(s.trim().toIntOrNull() ?: 0)
                    if (arr.length() == 3) { settings.put("reserved", arr); peer.put("reserved", arr) }
                }
                meta.optString("wgMtu").takeIf { it.isNotBlank() }?.let { settings.put("mtu", it.toIntOrNull() ?: 1420) }
                ob.put("settings", settings)
            }
            else -> {
                ob.put("tag", "proxy"); ob.put("protocol", "freedom"); ob.put("settings", JSONObject())
            }
        }
        return ob
    }

    private fun buildStream(meta: JSONObject, securityOverride: String? = null): JSONObject {
        val ss = JSONObject()
        val net = (meta.optString("net").ifBlank { "tcp" }).lowercase()
        val security = (securityOverride ?: meta.optString("security")).ifBlank { "none" }
        ss.put("network", net)
        ss.put("security", security)

        when (security) {
            "tls" -> {
                val tls = JSONObject()
                meta.optString("sni").takeIf { it.isNotBlank() }?.let { tls.put("serverName", it) }
                meta.optString("fp").takeIf { it.isNotBlank() }?.let { tls.put("fingerprint", it) }
                meta.optString("alpn").takeIf { it.isNotBlank() }?.let {
                    val arr = JSONArray()
                    for (s in it.split(',')) if (s.isNotBlank()) arr.put(s.trim())
                    if (arr.length() > 0) tls.put("alpn", arr)
                }
                meta.optString("allowInsecure").takeIf { it.isNotBlank() }?.let {
                    tls.put("allowInsecure", it == "1" || it.equals("true", true))
                }
                ss.put("tlsSettings", tls)
            }
            "reality" -> {
                val rl = JSONObject()
                meta.optString("sni").takeIf { it.isNotBlank() }?.let { rl.put("serverName", it) }
                meta.optString("fp").takeIf { it.isNotBlank() }?.let { rl.put("fingerprint", it) }
                meta.optString("pbk").takeIf { it.isNotBlank() }?.let { rl.put("publicKey", it) }
                meta.optString("sid").takeIf { it.isNotBlank() }?.let { rl.put("shortId", it) }
                meta.optString("spx").takeIf { it.isNotBlank() }?.let { rl.put("spiderX", it) }
                ss.put("realitySettings", rl)
            }
        }

        when (net) {
            "ws" -> {
                val ws = JSONObject()
                meta.optString("path").takeIf { it.isNotBlank() }?.let { ws.put("path", it) }
                val host = meta.optString("wsHost").ifBlank { meta.optString("sni") }
                if (host.isNotBlank()) {
                    ws.put("headers", JSONObject().put("Host", host))
                }
                ss.put("wsSettings", ws)
            }
            "grpc" -> {
                val grpc = JSONObject()
                meta.optString("serviceName").takeIf { it.isNotBlank() }?.let { grpc.put("serviceName", it) }
                grpc.put("multiMode", false)
                ss.put("grpcSettings", grpc)
            }
            "http", "h2" -> {
                val h2 = JSONObject()
                meta.optString("path").takeIf { it.isNotBlank() }?.let { h2.put("path", it) }
                val host = meta.optString("wsHost").ifBlank { meta.optString("sni") }
                if (host.isNotBlank()) h2.put("host", JSONArray().put(host))
                ss.put("httpSettings", h2)
            }
            "tcp" -> {
                val ht = meta.optString("headerType")
                if (ht == "http") {
                    val req = JSONObject()
                    meta.optString("path").takeIf { it.isNotBlank() }?.let { req.put("path", JSONArray().put(it)) }
                    val host = meta.optString("wsHost").ifBlank { meta.optString("sni") }
                    if (host.isNotBlank()) req.put("headers", JSONObject().put("Host", JSONArray().put(host)))
                    ss.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http").put("request", req)))
                } else {
                    ss.put("tcpSettings", JSONObject())
                }
            }
            else -> {
                // kcp, quic and other networks fall back to plain tcp
                ss.put("network", "tcp")
                ss.put("tcpSettings", JSONObject())
            }
        }
        return ss
    }
}
