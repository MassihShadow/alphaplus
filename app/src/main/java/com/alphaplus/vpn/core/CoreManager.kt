package com.alphaplus.vpn.core

import android.content.Context
import android.os.Build
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.CoreType
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.parser.SingBoxConfigBuilder
import com.alphaplus.vpn.parser.XrayConfigBuilder
import com.alphaplus.vpn.util.Prefs
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Manages the bundled/downloaded core executables.
 *
 * Cores ship inside the APK as jniLibs "fake libraries"
 * (libxray.so / libsingbox.so / libtun2socks.so). They are copied into
 * filesDir/core, marked executable and started as child processes.
 * (targetSdk is intentionally 28 so that exec() from app data is allowed.)
 */
object CoreManager {

    const val SOCKS_PORT = XrayConfigBuilder.SOCKS_PORT
    const val HTTP_PORT = XrayConfigBuilder.HTTP_PORT

    private const val XRAY_ZIP_URL =
        "https://github.com/XTLS/Xray-core/releases/latest/download/Xray-android-arm64-v8a.zip"

    private const val SINGBOX_API_URL = "https://api.github.com/repos/SagerNet/sing-box/releases/latest"

    private val logBuffer = StringBuilder()
    @Volatile private var process: Process? = null
    @Volatile private var watcher: Thread? = null

    fun logs(): String = synchronized(logBuffer) { logBuffer.toString() }

    private fun log(line: String) {
        synchronized(logBuffer) {
            logBuffer.append(line).append('\n')
            if (logBuffer.length > 24000) logBuffer.delete(0, 8000)
        }
    }

    fun is64BitDevice(): Boolean =
        Build.SUPPORTED_ABIS.any { it.contains("arm64") || it.contains("x86_64") }

    fun coreDir(ctx: Context): File = File(ctx.filesDir, "core").apply { mkdirs() }

    // ------------------------------------------------------------ resolution

    private fun bundledPath(ctx: Context, libName: String): File? {
        return try {
            val dir = File(ctx.applicationInfo.nativeLibraryDir)
            val f = File(dir, libName)
            if (f.exists()) f else null
        } catch (_: Exception) {
            null
        }
    }

    private fun preparedBinary(ctx: Context, libName: String, plainName: String): File? {
        val dir = coreDir(ctx)
        val local = File(dir, plainName)
        if (local.exists()) {
            if (!local.canExecute()) local.setExecutable(true, false)
            return local
        }
        val bundled = bundledPath(ctx, libName) ?: return null
        return try {
            FileInputStream(bundled).use { input ->
                FileOutputStream(local).use { output -> input.copyTo(output) }
            }
            local.setExecutable(true, false)
            local.setReadable(true, false)
            local
        } catch (e: Exception) {
            log("copy core failed: ${e.message}")
            null
        }
    }

    fun xrayBinary(ctx: Context): File? = preparedBinary(ctx, "libxray.so", "xray")
    fun singboxBinary(ctx: Context): File? = preparedBinary(ctx, "libsingbox.so", "singbox")
    fun tun2socksBinary(ctx: Context): File? = preparedBinary(ctx, "libtun2socks.so", "tun2socks")

    fun hasXray(ctx: Context): Boolean = xrayBinary(ctx) != null
    fun hasSingbox(ctx: Context): Boolean = singboxBinary(ctx) != null
    fun hasTun2socks(ctx: Context): Boolean = tun2socksBinary(ctx) != null

    // ------------------------------------------------------------ downloads

    /** Downloads missing cores from their official release feeds. */
    fun downloadCores(ctx: Context, onProgress: (Int, String) -> Unit = { _, _ -> }): String? {
        if (!is64BitDevice()) return "این دستگاه ۶۴ بیتی نیست؛ کرن‌ها فقط برای arm64 پشتیبانی می‌شوند"
        var err: String? = null
        if (!hasXray(ctx)) {
            err = downloadXray(ctx, onProgress)
        }
        if (err == null && !hasSingbox(ctx)) {
            err = downloadSingBox(ctx, onProgress)
        }
        return err
    }

    private fun httpGet(url: String, timeoutMs: Int = 30000): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "AlphaPlus/1.0")
        conn.setRequestProperty("Accept", "*/*")
        return conn
    }

    private fun downloadXray(ctx: Context, onProgress: (Int, String) -> Unit): String? {
        return try {
            onProgress(5, "Xray")
            val conn = httpGet(XRAY_ZIP_URL, 60000)
            val total = conn.contentLengthLong
            val dir = coreDir(ctx)
            ZipInputStream(conn.inputStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                var count = 0
                while (entry != null) {
                    val name = File(entry.name).name
                    if (name == "xray") {
                        val out = File(dir, "xray")
                        FileOutputStream(out).use { zis.copyTo(it) }
                        out.setExecutable(true, false)
                    }
                    count++
                    if (total > 0) onProgress((count * 45).coerceAtMost(45), "Xray")
                    entry = zis.nextEntry
                }
            }
            if (xrayBinary(ctx) == null && !File(dir, "xray").exists()) "فایل xray در بسته نبود"
            else null
        } catch (e: Exception) {
            "دانلود Xray ناموفق: ${e.message}"
        }
    }

    private fun downloadSingBox(ctx: Context, onProgress: (Int, String) -> Unit): String? {
        return try {
            onProgress(50, "sing-box")
            val api = httpGet(SINGBOX_API_URL).inputStream.bufferedReader().readText()
            val tag = JSONObject(api).optString("tag_name")
            if (tag.isBlank()) return "نسخه sing-box پیدا نشد"
            val version = tag.removePrefix("v")
            val candidates = listOf(
                "https://github.com/SagerNet/sing-box/releases/download/$tag/sing-box-$version-android-arm64.tar.gz",
                "https://github.com/SagerNet/sing-box/releases/download/$tag/sing-box-$tag-android-arm64.tar.gz"
            )
            var lastErr = "unknown"
            for (url in candidates) {
                try {
                    val conn = httpGet(url, 60000)
                    if (conn.responseCode != 200) { lastErr = "HTTP ${conn.responseCode}"; continue }
                    extractTarGz(conn.inputStream.buffered(), coreDir(ctx), "singbox", onProgress, 55, 90)
                    return null
                } catch (e: Exception) {
                    lastErr = e.message ?: "error"
                }
            }
            "دانلود sing-box ناموفق: $lastErr"
        } catch (e: Exception) {
            "دانلود sing-box ناموفق: ${e.message}"
        }
    }

    private fun extractTarGz(input: java.io.InputStream, outDir: File, outName: String, onProgress: (Int, String) -> Unit, from: Int, to: Int) {
        val gz = GZIPInputStream(input)
        val header = ByteArray(512)
        var wrote = 0
        while (true) {
            var off = 0
            while (off < 512) {
                val n = gz.read(header, off, 512 - off)
                if (n <= 0) break
                off += n
            }
            if (off < 512) break
            val name = String(header, 0, 100, Charsets.UTF_8).trimEnd('\u0000', ' ')
            if (name.isEmpty()) break
            val sizeStr = String(header, 124, 12, Charsets.UTF_8).trimEnd('\u0000', ' ')
            val size = sizeStr.toLongOrNull(8) ?: 0L
            val typeFlag = header[156]
            val isFile = typeFlag.toInt() == 0 || header[156].toInt() == '0'.code
            if (isFile && size > 0 && (name == "sing-box" || name.endsWith("/sing-box"))) {
                val out = File(outDir, outName)
                FileOutputStream(out).use { fos ->
                    var remaining = size
                    val buf = ByteArray(65536)
                    while (remaining > 0) {
                        val n = gz.read(buf, 0, if (remaining > buf.size) buf.size else remaining.toInt())
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                        remaining -= n
                        wrote += n
                    }
                }
                out.setExecutable(true, false)
            } else if (size > 0) {
                var remaining = size
                val buf = ByteArray(65536)
                while (remaining > 0) {
                    val n = gz.read(buf, 0, if (remaining > buf.size) buf.size else remaining.toInt())
                    if (n <= 0) break
                    remaining -= n
                    wrote += n
                }
                if (size % 512 != 0L) {
                    val pad = (512 - size % 512).toInt()
                    var p = 0
                    while (p < pad) { if (gz.read() < 0) break; p++ }
                }
            } else {
                continue
            }
            onProgress(from + ((to - from) * 0.3f).toInt(), "sing-box")
        }
        onProgress(to, "sing-box")
        gz.close()
    }

    // ------------------------------------------------------------ lifecycle

    fun isRunning(): Boolean = process?.isAlive == true

    /**
     * Starts the proper core process for [profile].
     * @return null on success, or an error message.
     */
    fun start(ctx: Context, profile: Profile, onProgress: (Int, String) -> Unit = { _, _ -> }): String? {
        stop()
        if (!is64BitDevice()) return "کرن‌ها فقط روی گوشی‌های ۶۴ بیتی (arm64) اجرا می‌شوند"

        val meta = try { JSONObject(profile.meta) } catch (_: Exception) { JSONObject() }
        val adDomains = AdsLoader.domains(ctx)
        val dns = Prefs.get(ctx).getString(Prefs.KEY_DNS, "8.8.8.8") ?: "8.8.8.8"

        val bin: File
        val config: String
        when (profile.protocol.core) {
            CoreType.XRAY -> {
                onProgress(30, "Xray")
                bin = xrayBinary(ctx) ?: run {
                    downloadCores(ctx, onProgress)
                    xrayBinary(ctx) ?: return "کرن Xray آماده نیست؛ از تنظیمات «دانلود کرن‌ها» را اجرا کن"
                }
                config = XrayConfigBuilder.build(profile, adDomains, dns)
            }
            CoreType.SINGBOX -> {
                onProgress(30, "sing-box")
                bin = singboxBinary(ctx) ?: run {
                    downloadCores(ctx, onProgress)
                    singboxBinary(ctx) ?: return "کرن sing-box آماده نیست؛ از تنظیمات «دانلود کرن‌ها» را اجرا کن"
                }
                config = SingBoxConfigBuilder.build(profile)
            }
            CoreType.NONE -> return "این پروتکل در این نسخه قابل اجرا نیست (SSR فقط وارد می‌شود)"
        }

        val dir = coreDir(ctx)
        val cfgFile = File(dir, "config.json")
        cfgFile.writeText(config)

        val args = mutableListOf(bin.absolutePath, "run", "-c", cfgFile.absolutePath)
        log("starting core: ${bin.name} for ${profile.protocol.id} ${profile.host}:${profile.port}")

        return try {
            val pb = ProcessBuilder(args)
            pb.directory(dir)
            pb.redirectErrorStream(true)
            val p = pb.start()
            process = p

            val w = Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine { log(it) }
                } catch (_: Exception) {}
            }
            w.isDaemon = true
            w.start()
            watcher = w

            if (!waitForPort(SOCKS_PORT, 20000)) {
                stop()
                return "کرن اجرا شد ولی پورت محلی پاسخ نداد؛ آخرین لاگ:\n${logs().takeLast(500)}"
            }
            null
        } catch (e: Exception) {
            stop()
            "اجرای کرن ناموفق: ${e.message}"
        }
    }

    fun stop() {
        try { process?.destroy() } catch (_: Exception) {}
        try { process?.destroyForcibly() } catch (_: Exception) {}
        process = null
    }

    fun waitForPort(port: Int, timeoutMs: Int): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", port), 800)
                    return true
                }
            } catch (_: Exception) {
                Thread.sleep(250)
            }
        }
        return false
    }

    fun markFreeRunning() {}
}

/** Small embedded ad/tracker domain list (assets/ads.txt). */
object AdsLoader {
    @Volatile private var cached: List<String>? = null
    fun domains(ctx: Context): List<String> {
        cached?.let { return it }
        return try {
            val list = ctx.assets.open("ads.txt").bufferedReader().readLines()
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
            cached = list
            list
        } catch (_: Exception) {
            emptyList()
        }
    }
}
