package com.alphaplus.vpn.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val KEY_AUTO_UPDATE = "auto_update"
    const val KEY_ADBLOCK = "adblock"
    const val KEY_IPV6 = "ipv6"
    const val KEY_DNS = "dns"
    const val KEY_PREFER_TUN = "prefer_tun"
    const val KEY_SUB_URL = "sub_url"
    const val KEY_LAST_FREE_UPDATE = "last_free_update"
    const val KEY_ACTIVE_PROFILE = "active_profile"
    const val KEY_SELECTIONS = "last_selections"

    fun get(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("alphaplus_prefs", Context.MODE_PRIVATE)
}

object ClipboardUtils {
    fun read(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val item = cm.primaryClip?.getItemAt(0) ?: return ""
        return item.coerceToText(ctx)?.toString() ?: ""
    }

    fun write(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("config", text))
    }
}

object Fmt {
    fun bytes(v: Long): String {
        val kb = 1024.0; val mb = kb * 1024; val gb = mb * 1024
        return when {
            v >= gb -> String.format("%.2f GB", v / gb)
            v >= mb -> String.format("%.2f MB", v / mb)
            v >= kb -> String.format("%.1f KB", v / kb)
            else -> "$v B"
        }
    }

    fun duration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }
}

object LatencyTester {
    /** TCP connect latency in ms, or -1 on failure. */
    fun test(host: String, port: Int, timeoutMs: Int = 3500): Int {
        return try {
            val t0 = System.currentTimeMillis()
            val s = java.net.Socket()
            s.connect(java.net.InetSocketAddress(host, port), timeoutMs)
            val dt = (System.currentTimeMillis() - t0).toInt()
            try { s.close() } catch (_: Exception) {}
            dt
        } catch (_: Exception) {
            -1
        }
    }
}
