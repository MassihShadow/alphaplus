package com.alphaplus.vpn.model

enum class CoreType { XRAY, SINGBOX, NONE }

enum class Protocol(val id: String, val core: CoreType) {
    VLESS("vless", CoreType.XRAY),
    VMESS("vmess", CoreType.XRAY),
    TROJAN("trojan", CoreType.XRAY),
    SHADOWSOCKS("ss", CoreType.XRAY),
    WIREGUARD("wireguard", CoreType.XRAY),
    SOCKS("socks", CoreType.XRAY),
    HTTP("http", CoreType.XRAY),
    HYSTERIA2("hy2", CoreType.SINGBOX),
    TUIC("tuic", CoreType.SINGBOX),
    SSR("ssr", CoreType.NONE),
    UNKNOWN("unknown", CoreType.NONE);

    companion object {
        fun fromId(v: String?): Protocol {
            val s = (v ?: "").lowercase().trim()
            return entries.firstOrNull { it.id == s } ?: UNKNOWN
        }

        fun displayName(p: Protocol): String = when (p) {
            VLESS -> "VLESS"; VMESS -> "VMess"; TROJAN -> "Trojan"
            SHADOWSOCKS -> "Shadowsocks"; WIREGUARD -> "WireGuard"
            SOCKS -> "SOCKS5"; HTTP -> "HTTP"; HYSTERIA2 -> "Hysteria2"
            TUIC -> "TUIC"; SSR -> "SSR"; UNKNOWN -> "?"
        }
    }
}

data class Profile(
    val id: Long = 0,
    val remark: String = "",
    val protocol: Protocol = Protocol.UNKNOWN,
    val uri: String = "",
    val meta: String = "{}",
    val host: String = "",
    val port: Int = 0,
    val country: String = "",
    val latencyMs: Int = -1,
    val isFree: Boolean = false,
    val lastTest: Long = 0,
    val createdAt: Long = System.currentTimeMillis()
)

enum class VpnState { DISCONNECTED, CONNECTING, CONNECTED, DISCONNECTING }

data class VpnUiState(
    val state: VpnState = VpnState.DISCONNECTED,
    val remark: String = "",
    val mode: String = "",
    val seconds: Long = 0,
    val rxBytes: Long = 0,
    val txBytes: Long = 0,
    val message: String? = null
)
