package com.alphaplus.vpn.parser

import android.util.Base64
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.util.Countries
import org.json.JSONObject
import java.net.URLDecoder

object ConfigParser {

    // ---------------------------------------------------------------- helpers

    fun tryDecodeBase64(s: String): String? {
        val clean = s.trim().replace("\n", "").replace("\r", "").replace(" ", "")
        if (clean.isEmpty()) return null
        val flagSets = intArrayOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            Base64.NO_WRAP
        )
        for (flags in flagSets) {
            try {
                val out = String(Base64.decode(clean, flags), Charsets.UTF_8)
                if (out.contains("://") || out.contains("[Interface]")) return out
            } catch (_: IllegalArgumentException) {
            }
        }
        return null
    }

    private fun b64(s: String): String? = try {
        String(Base64.decode(s, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)
    } catch (_: Exception) {
        try {
            String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun urlDec(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun parseQuery(q: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (part in q.split('&')) {
            if (part.isBlank()) continue
            val i = part.indexOf('=')
            if (i > 0) map[urlDec(part.substring(0, i)).lowercase()] = urlDec(part.substring(i + 1))
            else map[urlDec(part).lowercase()] = ""
        }
        return map
    }

    /** Splits "user:pass@host:port" style authority; handles [IPv6]. */
    private fun splitAuthority(auth: String): Triple<String, String, Int>? {
        val at = auth.lastIndexOf('@')
        val userinfo = if (at >= 0) auth.substring(0, at) else ""
        val hostPort = if (at >= 0) auth.substring(at + 1) else auth
        if (hostPort.isBlank()) return null
        val host: String
        val portStr: String
        if (hostPort.startsWith("[")) {
            host = hostPort.substringAfter('[').substringBefore(']')
            portStr = hostPort.substringAfter("]:", "")
        } else {
            val c = hostPort.lastIndexOf(':')
            if (c > 0) { host = hostPort.substring(0, c); portStr = hostPort.substring(c + 1) }
            else { host = hostPort; portStr = "" }
        }
        if (host.isBlank()) return null
        val port = portStr.toIntOrNull() ?: -1
        if (port <= 0 || port > 65535) return null
        return Triple(userinfo, host, port)
    }

    private fun finish(
        remark: String,
        protocol: Protocol,
        uri: String,
        meta: JSONObject,
        host: String,
        port: Int
    ): Profile {
        return Profile(
            remark = remark.ifBlank { "${Protocol.displayName(protocol)}-$host" },
            protocol = protocol,
            uri = uri,
            meta = meta.toString(),
            host = host,
            port = port,
            country = Countries.detect(remark, host)
        )
    }

    // ---------------------------------------------------------------- public

    fun parseMany(text: String): List<Profile> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()

        // WireGuard .conf pasted as a whole
        if (t.contains("[Interface]") && t.contains("[Peer]")) {
            return parseWireGuard(t)?.let { listOf(it) } ?: emptyList()
        }

        val body = if (!t.contains("://")) tryDecodeBase64(t) ?: t else t
        val out = mutableListOf<Profile>()
        for (raw in body.split('\n', '\r')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.contains("://")) {
                parseLine(line)?.let { out.add(it) }
            } else {
                val decoded = tryDecodeBase64(line)
                if (decoded != null) {
                    for (inner in decoded.split('\n', '\r')) {
                        val l2 = inner.trim()
                        if (l2.contains("://")) parseLine(l2)?.let { out.add(it) }
                    }
                }
            }
        }
        return out
    }

    fun parseLine(raw: String): Profile? {
        val line = raw.trim()
        val scheme = line.substringBefore("://", "").lowercase()
        return when (scheme) {
            "vless" -> parseVless(line)
            "vmess" -> parseVmess(line)
            "trojan" -> parseTrojan(line)
            "ss" -> parseSS(line)
            "ssr" -> parseSSR(line)
            "hysteria2", "hy2" -> parseHysteria2(line)
            "tuic" -> parseTuic(line)
            "socks", "socks5", "socks4" -> parseSocks(line)
            "http", "https" -> parseHttpProxy(line)
            else -> null
        }
    }

    // ---------------------------------------------------------------- per protocol

    private fun parseVless(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val auth = main.substringBefore('?')
        val a = splitAuthority(auth) ?: return null
        val p = parseQuery(query)
        val meta = JSONObject()
        meta.put("id", a.first.substringBefore(':'))
        val security = p["security"] ?: if (p.containsKey("pbk")) "reality" else "none"
        meta.put("security", security)
        p["sni"]?.let { meta.put("sni", it) }
        p["host"]?.let { meta.put("sni", it) }
        p["fp"]?.let { meta.put("fp", it) }
        p["pbk"]?.let { meta.put("pbk", it) }
        p["sid"]?.let { meta.put("sid", it) }
        p["spx"]?.let { meta.put("spx", it) }
        p["flow"]?.let { meta.put("flow", it) }
        p["alpn"]?.let { meta.put("alpn", it) }
        p["encryption"]?.let { meta.put("encryption", it) }
        (p["allowinsecure"] ?: p["insecure"])?.let { meta.put("allowInsecure", it) }
        meta.put("net", p["type"] ?: p["network"] ?: "tcp")
        p["headertype"]?.let { meta.put("headerType", it) }
        p["path"]?.let { meta.put("path", it) }
        p["servicename"]?.let { meta.put("serviceName", it) }
        return finish(urlDec(frag), Protocol.VLESS, uri, meta, a.second, a.third)
    }

    private fun parseVmess(uri: String): Profile? {
        val body = uri.substringAfter("://").substringBefore('#')
        val frag = uri.substringAfter('#', "")
        val json = b64(body) ?: return null
        return try {
            val o = JSONObject(json)
            val meta = JSONObject()
            meta.put("id", o.optString("id"))
            meta.put("security", o.optString("scy").ifBlank { o.optString("security").ifBlank { "auto" } })
            val aid = o.optInt("aid", o.optInt("alterId", 0))
            meta.put("aid", aid)
            val net = o.optString("net", "tcp")
            meta.put("net", if (net == "h2") "http" else net)
            o.optString("type").takeIf { it.isNotBlank() && it != "none" }?.let { meta.put("headerType", it) }
            meta.put("sni", o.optString("sni").ifBlank { o.optString("host") })
            o.optString("fp").takeIf { it.isNotBlank() }?.let { meta.put("fp", it) }
            o.optString("alpn").takeIf { it.isNotBlank() }?.let { meta.put("alpn", it) }
            val tls = o.optString("tls", "")
            meta.put("security_tls", if (tls == "tls" || tls == "reality") tls else "none")
            if (o.optString("tls") == "reality") meta.put("security", "reality")
            o.optString("path").takeIf { it.isNotBlank() }?.let { meta.put("path", it) }
            o.optString("host").takeIf { it.isNotBlank() }?.let { meta.put("wsHost", it) }
            val host = o.optString("add")
            val port = o.optInt("port", -1)
            if (host.isBlank() || port <= 0) return null
            finish(urlDec(o.optString("ps")), Protocol.VMESS, uri, meta, host, port)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTrojan(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val auth = main.substringBefore('?')
        val a = splitAuthority(auth) ?: return null
        val p = parseQuery(query)
        val meta = JSONObject()
        meta.put("secret", urlDec(a.first))
        p["sni"]?.let { meta.put("sni", it) }
        p["peer"]?.let { meta.put("sni", it) }
        p["fp"]?.let { meta.put("fp", it) }
        p["alpn"]?.let { meta.put("alpn", it) }
        (p["allowinsecure"] ?: p["insecure"])?.let { meta.put("allowInsecure", it) }
        meta.put("security", "tls")
        meta.put("net", p["type"] ?: "tcp")
        p["headertype"]?.let { meta.put("headerType", it) }
        p["path"]?.let { meta.put("path", it) }
        p["host"]?.let { meta.put("wsHost", it) }
        p["servicename"]?.let { meta.put("serviceName", it) }
        return finish(urlDec(frag), Protocol.TROJAN, uri, meta, a.second, a.third)
    }

    private fun parseSS(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        var method = ""
        var secret = ""
        var host = ""
        var port = 0
        var plugin = ""
        try {
            if (main.contains('@')) {
                val userinfo = main.substringBeforeLast('@')
                val hostPort = main.substringAfterLast('@')
                val query = hostPort.substringAfter('?', "")
                val hp = hostPort.substringBefore('?')
                val a = splitAuthority(hp) ?: return null
                host = a.second; port = a.third
                val decoded = b64(userinfo)
                if (decoded != null && decoded.contains(':')) {
                    method = decoded.substringBefore(':')
                    secret = decoded.substringAfter(':')
                } else {
                    val plain = urlDec(userinfo)
                    method = plain.substringBefore(':')
                    secret = plain.substringAfter(':', "")
                }
                plugin = parseQuery(query)["plugin"] ?: ""
            } else {
                val decoded = b64(main) ?: return null
                val userinfo = decoded.substringBeforeLast('@')
                val hp = decoded.substringAfterLast('@')
                val a = splitAuthority(hp) ?: return null
                method = userinfo.substringBefore(':')
                secret = userinfo.substringAfter(':')
                host = a.second; port = a.third
            }
        } catch (_: Exception) {
            return null
        }
        if (method.isBlank() || secret.isBlank()) return null
        val meta = JSONObject()
        meta.put("method", method)
        meta.put("secret", secret)
        if (plugin.isNotBlank()) meta.put("plugin", plugin)
        return finish(urlDec(frag), Protocol.SHADOWSOCKS, uri, meta, host, port)
    }

    private fun parseSSR(uri: String): Profile? {
        val decoded = b64(uri.substringAfter("://")) ?: return null
        return try {
            val mainPart = decoded.substringBefore("/?")
            val paramsRaw = decoded.substringAfter("/?", "")
            val fields = mainPart.split(':')
            if (fields.size < 6) return null
            val secretB64 = fields[5]
            val secret = b64(secretB64) ?: secretB64
            val host = fields[0]
            val port = fields[1].toIntOrNull() ?: return null
            val meta = JSONObject()
            meta.put("secret", secret)
            meta.put("method", fields[3])
            meta.put("ssrProto", fields[2])
            meta.put("obfs", fields[4])
            for ((k, v) in parseQuery(paramsRaw)) {
                val dv = b64(v) ?: v
                when (k) {
                    "remarks" -> meta.put("remarks", dv)
                    "protoparam" -> meta.put("protoParam", dv)
                    "obfsparam" -> meta.put("obfsParam", dv)
                }
            }
            val remark = meta.optString("remarks")
            finish(remark, Protocol.SSR, uri, meta, host, port)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseHysteria2(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val auth = main.substringBefore('?')
        val a = splitAuthority(auth) ?: return null
        val p = parseQuery(query)
        val meta = JSONObject()
        meta.put("secret", urlDec(a.first.substringAfter(':', a.first)))
        p["sni"]?.let { meta.put("sni", it) }
        p["alpn"]?.let { meta.put("alpn", it) }
        (p["insecure"] ?: p["allowinsecure"])?.let { meta.put("allowInsecure", it) }
        p["obfs"]?.let { meta.put("obfs", it) }
        (p["obfs-password"] ?: p["obfspassword"])?.let { meta.put("obfsPassword", it) }
        meta.put("mport", p["mport"] ?: "")
        return finish(urlDec(frag), Protocol.HYSTERIA2, uri, meta, a.second, a.third)
    }

    private fun parseTuic(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val query = main.substringAfter('?', "")
        val auth = main.substringBefore('?')
        val a = splitAuthority(auth) ?: return null
        val p = parseQuery(query)
        val meta = JSONObject()
        meta.put("id", a.first.substringBefore(':'))
        meta.put("secret", a.first.substringAfter(':', ""))
        p["sni"]?.let { meta.put("sni", it) }
        p["alpn"]?.let { meta.put("alpn", it) }
        p["congestion_control"]?.let { meta.put("congestion", it) }
        p["udp_relay_mode"]?.let { meta.put("udpRelay", it) }
        p["allow_insecure"]?.let { meta.put("allowInsecure", it) }
        return finish(urlDec(frag), Protocol.TUIC, uri, meta, a.second, a.third)
    }

    private fun parseSocks(uri: String): Profile? {
        val body = uri.substringAfter("://")
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val a = splitAuthority(main.substringBefore('?')) ?: return null
        val meta = JSONObject()
        if (a.first.isNotBlank()) {
            meta.put("user", urlDec(a.first).substringBefore(':'))
            meta.put("secret", urlDec(a.first).substringAfter(':', ""))
        }
        return finish(urlDec(frag), Protocol.SOCKS, uri, meta, a.second, a.third)
    }

    private fun parseHttpProxy(uri: String): Profile? {
        // Only accept "user:pass@host:port" style proxy links, not plain web URLs.
        val body = uri.substringAfter("://")
        if (!body.substringBefore('?').contains('@')) return null
        val frag = body.substringAfter('#', "")
        val main = body.substringBefore('#')
        val a = splitAuthority(main.substringBefore('?')) ?: return null
        val meta = JSONObject()
        if (a.first.isNotBlank()) {
            meta.put("user", urlDec(a.first).substringBefore(':'))
            meta.put("secret", urlDec(a.first).substringAfter(':', ""))
        }
        return finish(urlDec(frag), Protocol.HTTP, uri, meta, a.second, a.third)
    }

    fun parseWireGuard(text: String): Profile? {
        return try {
            val iface = text.substringAfter("[Interface]", "").substringBefore("[Peer]")
            val peer = text.substringAfter("[Peer]", "")
            fun field(block: String, key: String): String {
                val re = Regex("(?im)^\\s*$key\\s*=\\s*(.+)$")
                return re.find(block)?.groupValues?.get(1)?.trim() ?: ""
            }
            val privateKey = field(iface, "PrivateKey")
            val address = field(iface, "Address")
            val dns = field(iface, "DNS")
            val mtu = field(iface, "MTU")
            val publicKey = field(peer, "PublicKey")
            val psk = field(peer, "PresharedKey")
            val endpoint = field(peer, "Endpoint")
            val allowed = field(peer, "AllowedIPs")
            val reserved = field(peer, "Reserved")
            if (privateKey.isBlank() || endpoint.isBlank()) return null
            val host = endpoint.substringBeforeLast(':')
            val port = endpoint.substringAfterLast(':').toIntOrNull() ?: return null
            val meta = JSONObject()
            meta.put("wgPrivateKey", privateKey)
            meta.put("wgAddress", address)
            if (dns.isNotBlank()) meta.put("wgDns", dns)
            if (mtu.isNotBlank()) meta.put("wgMtu", mtu)
            meta.put("wgPublicKey", publicKey)
            if (psk.isNotBlank()) meta.put("wgPresharedKey", psk)
            if (allowed.isNotBlank()) meta.put("wgAllowedIps", allowed)
            if (reserved.isNotBlank()) meta.put("wgReserved", reserved)
            finish("WG-$host", Protocol.WIREGUARD, text, meta, host, port)
        } catch (_: Exception) {
            null
        }
    }
}
