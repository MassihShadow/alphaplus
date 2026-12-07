package com.alphaplus.vpn.net

import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.parser.ConfigParser
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Fetchers {

    const val UA = "AlphaPlus/1.0"

    /** Live public config aggregators (verified), tried in order. */
    val FREE_SOURCES = listOf(
        "https://raw.githubusercontent.com/MatinGhanbari/v2ray-configs/main/subscriptions/base64/all_sub.txt",
        "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt",
        "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge_base64.txt",
        "https://raw.githubusercontent.com/aiboboxx/v2rayfree/main/sub"
    )

    fun fetchText(url: String, timeoutMs: Int = 15000): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", UA)
            val code = conn.responseCode
            if (code != 200) { conn.disconnect(); return null }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            text
        } catch (_: Exception) {
            null
        }
    }

    fun parseProfiles(text: String): List<Profile> {
        return ConfigParser.parseMany(text).filter { p ->
            // skip configs that would never run in this client
            if (p.protocol == Protocol.SHADOWSOCKS) {
                val meta = try { JSONObject(p.meta) } catch (_: Exception) { JSONObject() }
                meta.optString("plugin").isBlank()
            } else true
        }
    }

    /**
     * Fetches free configs from the public sources (and optionally the user's
     * personal subscription when they are all empty), filtered by protocol and
     * country, de-duplicated against [existingUris].
     */
    fun fetchFree(
        country: String,
        protocol: Protocol,
        count: Int,
        existingUris: Set<String>,
        personalSubUrl: String? = null
    ): List<Profile> {
        val pool = mutableListOf<Profile>()
        for (url in FREE_SOURCES) {
            val text = fetchText(url) ?: continue
            val parsed = parseProfiles(text)
            pool.addAll(parsed)
            if (pool.size >= 6000) break
        }
        if (pool.isEmpty() && !personalSubUrl.isNullOrBlank()) {
            val text = fetchText(personalSubUrl)
            if (text != null) pool.addAll(parseProfiles(text))
        }
        val filtered = pool.filter { p ->
            val protoOk = protocol == Protocol.UNKNOWN || p.protocol == protocol
            val countryOk = country.isBlank() || p.country == country
            protoOk && countryOk
        }
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Profile>()
        for (p in filtered) {
            if (p.uri in existingUris || p.uri in seen) continue
            seen.add(p.uri)
            out.add(p)
            if (out.size >= count) break
        }
        return out
    }

    fun fetchSubscription(url: String): List<Profile> {
        val text = fetchText(url) ?: return emptyList()
        return parseProfiles(text)
    }
}
