package com.alphaplus.vpn.parser

import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a sing-box client config for protocols Xray cannot handle
 * (Hysteria2 / TUIC). Serves a local SOCKS inbound on 127.0.0.1:10808,
 * the same port Xray uses, so the TUN engine is core-agnostic.
 */
object SingBoxConfigBuilder {

    fun build(profile: Profile): String {
        val meta = try { JSONObject(profile.meta) } catch (_: Exception) { JSONObject() }
        val root = JSONObject()
        root.put("log", JSONObject().put("level", "warn"))

        val inbounds = JSONArray()
        val socks = JSONObject()
        socks.put("type", "socks")
        socks.put("tag", "socks-in")
        socks.put("listen", "127.0.0.1")
        socks.put("listen_port", XrayConfigBuilder.SOCKS_PORT)
        inbounds.put(socks)
        root.put("inbounds", inbounds)

        val outbounds = JSONArray()
        when (profile.protocol) {
            Protocol.HYSTERIA2 -> {
                val ob = JSONObject()
                    .put("type", "hysteria2")
                    .put("tag", "proxy")
                    .put("server", profile.host)
                    .put("server_port", profile.port)
                    .put("password", meta.optString("secret"))
                val obfs = meta.optString("obfs")
                if (obfs.isNotBlank() && obfs != "none") {
                    val o = JSONObject().put("type", "salamander")
                    meta.optString("obfsPassword").takeIf { it.isNotBlank() }?.let { o.put("password", it) }
                    ob.put("obfs", o)
                }
                ob.put("tls", tlsMeta(meta, profile.host, true))
                outbounds.put(ob)
            }
            Protocol.TUIC -> {
                val ob = JSONObject()
                    .put("type", "tuic")
                    .put("tag", "proxy")
                    .put("server", profile.host)
                    .put("server_port", profile.port)
                    .put("uuid", meta.optString("id"))
                    .put("password", meta.optString("secret"))
                meta.optString("congestion").takeIf { it.isNotBlank() }?.let { ob.put("congestion_control", it) }
                meta.optString("udpRelay").takeIf { it.isNotBlank() }?.let { ob.put("udp_relay_mode", it) }
                ob.put("tls", tlsMeta(meta, profile.host, false))
                outbounds.put(ob)
            }
            else -> {
                outbounds.put(JSONObject().put("type", "direct").put("tag", "proxy"))
            }
        }
        outbounds.put(JSONObject().put("type", "direct").put("tag", "direct"))
        root.put("outbounds", outbounds)

        val route = JSONObject().put("final", "proxy")
        root.put("route", route)

        return root.toString()
    }

    private fun tlsMeta(meta: JSONObject, host: String, h3: Boolean): JSONObject {
        val tls = JSONObject().put("enabled", true)
        val sni = meta.optString("sni").ifBlank { host }
        tls.put("server_name", sni)
        val insecure = meta.optString("allowInsecure")
        tls.put("insecure", insecure == "1" || insecure.equals("true", true))
        val alpn = JSONArray()
        if (h3) alpn.put("h3")
        meta.optString("alpn").takeIf { it.isNotBlank() }?.let {
            for (s in it.split(',')) if (s.isNotBlank()) alpn.put(s.trim())
        }
        if (alpn.length() > 0) tls.put("alpn", alpn)
        return tls
    }
}
