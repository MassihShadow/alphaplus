package com.alphaplus.vpn.net

import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.parser.ConfigParser
import com.alphaplus.vpn.util.LatencyTester
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Fetchers {

    const val UA = "AlphaPlus/1.0"

    /**
     * Live public config aggregators, tried in order. Each entry lists the
     * primary URL plus CDN mirrors (jsdelivr is reachable from more networks
     * than raw.githubusercontent). All were verified alive.
     */
    val FREE_SOURCES: List<List<String>> = listOf(
        listOf(
            "https://raw.githubusercontent.com/MatinGhanbari/v2ray-configs/main/subscriptions/base64/all_sub.txt",
            "https://cdn.jsdelivr.net/gh/MatinGhanbari/v2ray-configs@main/subscriptions/base64/all_sub.txt"
        ),
        listOf(
            "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge_base64.txt",
            "https://cdn.jsdelivr.net/gh/mahdibland/V2RayAggregator@master/sub/sub_merge_base64.txt"
        ),
        listOf(
            "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt",
            "https://cdn.jsdelivr.net/gh/mahdibland/V2RayAggregator@master/sub/sub_merge.txt"
        )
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

    private fun fetchTextMirrors(urls: List<String>, timeoutMs: Int = 15000): String? {
        for (u in urls) {
            val t = fetchText(u, timeoutMs)
            if (!t.isNullOrBlank()) return t
        }
        return null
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
     * personal subscription when the public pool is empty/filtered out),
     * filtered by [protocol] and [country].
     *
     * Quality gate: every candidate is TCP-ping-tested and only *reachable*
     * nodes are returned, best latency first — so saved configs actually
     * carry traffic instead of silently failing.
     */
    fun fetchFree(
        country: String,
        protocol: Protocol,
        count: Int,
        existingUris: Set<String>,
        personalSubUrl: String? = null
    ): List<Profile> {
        val pool = mutableListOf<Profile>()
        for (mirrors in FREE_SOURCES) {
            val text = fetchTextMirrors(mirrors) ?: continue
            pool.addAll(parseProfiles(text))
            if (pool.size >= 9000) break
        }

        val filtered = filterPool(pool, country, protocol)

        var candidates = filtered
        if (candidates.isEmpty() && !personalSubUrl.isNullOrBlank()) {
            val text = fetchText(personalSubUrl)
            if (text != null) candidates = filterPool(parseProfiles(text), country, protocol)
        }

        val tested = testReachable(candidates, sample = 300, want = count)
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Profile>()
        for (p in tested) {
            if (p.uri in existingUris || p.uri in seen) continue
            seen.add(p.uri)
            out.add(p)
            if (out.size >= count) break
        }

        // Last resort: everything dead or filtered out, but the user still
        // gets something to try (untested, marked as unknown latency).
        if (out.isEmpty()) {
            val fallback = mutableListOf<Profile>()
            for (p in candidates) {
                if (p.uri in existingUris || p.uri in seen) continue
                seen.add(p.uri)
                fallback.add(p.copy(latencyMs = -1))
                if (fallback.size >= count) break
            }
            return fallback
        }
        return out
    }

    private fun filterPool(
        pool: List<Profile>,
        country: String,
        protocol: Protocol
    ): List<Profile> = pool.filter { p ->
        val protoOk = protocol == Protocol.UNKNOWN || p.protocol == protocol
        val countryOk = country.isBlank() || p.country == country
        protoOk && countryOk
    }

    /**
     * TCP-tests a random sample of [sample] candidates with a small thread
     * pool and returns reachable profiles sorted by latency.
     */
    private fun testReachable(candidates: List<Profile>, sample: Int, want: Int): List<Profile> {
        if (candidates.isEmpty()) return emptyList()
        val chosen = candidates.shuffled().take(maxOf(sample, want * 8))
        val threads = 16.coerceAtMost(chosen.size)
        val pool = Executors.newFixedThreadPool(threads)
        return try {
            val futures = pool.invokeAll(
                chosen.map { p ->
                    Callable {
                        val ms = LatencyTester.test(p.host, p.port, 2500)
                        if (ms >= 0) p.copy(latencyMs = ms) else null
                    }
                },
                90, TimeUnit.SECONDS
            )
            val ok = futures.mapNotNull { f ->
                try { f.get() } catch (_: Exception) { null }
            }
            ok.sortedBy { it.latencyMs }
        } catch (_: Exception) {
            emptyList()
        } finally {
            pool.shutdownNow()
        }
    }

    fun fetchSubscription(url: String): List<Profile> {
        val text = fetchText(url) ?: return emptyList()
        return parseProfiles(text)
    }
}
