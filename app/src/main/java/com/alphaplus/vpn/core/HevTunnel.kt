package com.alphaplus.vpn.core

/**
 * JNI bridge to the hev-socks5-tunnel TUN engine.
 * The native library (libalphaplus-tun.so) is built by the CI workflow from
 * https://github.com/heiher/hev-socks5-tunnel (sources are cloned into
 * app/src/main/jni/hev-socks5-tunnel and compiled with the wrapper in
 * app/src/main/jni/alphaplus_tun.c). When the library is absent the app
 * falls back to the bundled tun2socks binary, then to compatible proxy mode.
 */
object HevTunnel {

    @Volatile private var triedLoad = false
    @Volatile private var loadOk = false

    fun available(): Boolean {
        if (!triedLoad) {
            synchronized(this) {
                if (!triedLoad) {
                    loadOk = try {
                        System.loadLibrary("alphaplus-tun")
                        true
                    } catch (_: Throwable) {
                        false
                    }
                    triedLoad = true
                }
            }
        }
        return loadOk
    }

    /** @return true when the engine thread started. */
    fun start(tunFd: Int, socksAddr: String, socksPort: Int, mtu: Int, configPath: String): Boolean =
        nativeStart(tunFd, socksAddr, socksPort, mtu, configPath)

    fun stop() = nativeStop()

    private external fun nativeStart(
        tunFd: Int, socksAddr: String, socksPort: Int, mtu: Int, configPath: String
    ): Boolean

    external fun nativeStop()
}
