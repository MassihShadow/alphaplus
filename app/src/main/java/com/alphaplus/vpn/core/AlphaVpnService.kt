package com.alphaplus.vpn.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.net.TrafficStats
import androidx.core.app.NotificationCompat
import com.alphaplus.vpn.R
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.VpnState
import com.alphaplus.vpn.ui.MainActivity
import com.alphaplus.vpn.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class AlphaVpnService : VpnService() {

    companion object {
        const val ACTION_STOP = "com.alphaplus.vpn.action.STOP"
        const val EXTRA_PROFILE_ID = "profile_id"
        private const val CHANNEL_ID = "alpha_status"
        private const val NOTIF_ID = 1001
        private const val MTU = 8500

        fun start(ctx: android.content.Context, profileId: Long) {
            val i = Intent(ctx, AlphaVpnService::class.java)
            i.putExtra(EXTRA_PROFILE_ID, profileId)
            ctx.startService(i)
        }

        fun stop(ctx: android.content.Context) {
            val i = Intent(ctx, AlphaVpnService::class.java)
            i.action = ACTION_STOP
            ctx.startService(i)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tunPfd: ParcelFileDescriptor? = null
    private var tunProcess: Process? = null
    private var statsJob: Job? = null
    private var timerJob: Job? = null
    private var activeProfileId: Long = -1

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdownAndStop()
            return START_NOT_STICKY
        }
        val id = intent?.getLongExtra(EXTRA_PROFILE_ID, -1L) ?: -1L
        if (id > 0) {
            activeProfileId = id
            connectFlow(id)
        }
        return START_STICKY
    }

    // ------------------------------------------------------------ flow

    private fun connectFlow(profileId: Long) {
        scope.launch(Dispatchers.IO) {
            VpnManager.setState(VpnState.CONNECTING)
            notifyState()
            val profile = Database.get(this@AlphaVpnService).get(profileId)
            if (profile == null) {
                fail("کانفیگ پیدا نشد")
                return@launch
            }

            val coreErr = CoreManager.start(this@AlphaVpnService, profile) { pct, _ ->
                notifyProgress(pct)
            }
            if (coreErr != null) {
                fail(coreErr)
                return@launch
            }

            when (val tunnelErr = startTunnel()) {
                null -> {
                    VpnManager.setState(VpnState.CONNECTED, profile.remark, engineLabel())
                    notifyState()
                    startMeters()
                    // Verify that traffic actually passes through the config;
                    // if the server is dead the user gets an honest warning
                    // instead of a silent "connected but no internet".
                    scope.launch(Dispatchers.IO) {
                        val ok = CoreManager.probeInternet()
                        if (!ok) {
                            VpnManager.setMessage(getString(R.string.probe_fail))
                        } else if (VpnManager.state.value.message == getString(R.string.vpn_no_engine)) {
                            // keep engine notice, connection itself is fine
                        } else {
                            VpnManager.setMessage(null)
                        }
                    }
                }
                else -> fail(tunnelErr)
            }
        }
    }

    private var engineMode: String = ""

    private fun engineLabel(): String = when (engineMode) {
        "hev" -> "TUN/hev"
        "t2s" -> "TUN"
        "proxy" -> "Proxy"
        else -> ""
    }

    /** @return null on success, else error message. */
    private fun startTunnel(): String? {
        val ipv6 = Prefs.get(this).getBoolean(Prefs.KEY_IPV6, true)
        val dns = Prefs.get(this).getString(Prefs.KEY_DNS, "8.8.8.8") ?: "8.8.8.8"
        val preferTun = Prefs.get(this).getBoolean(Prefs.KEY_PREFER_TUN, true)

        val tunAvailable = (HevTunnel.available() || CoreManager.hasTun2socks(this)) && preferTun

        val builder = Builder()
            .setSession("Alpha+")
            .setMtu(MTU)
            .addAddress("26.26.26.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(dns)
        if (ipv6) {
            builder.addAddress("fdfe:dcba:9876::1", 126)
            builder.addRoute("::", 0)
        }
        try {
            builder.addDisallowedApplication(packageName)
        } catch (_: Exception) {
        }

        if (!tunAvailable) {
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", CoreManager.HTTP_PORT))
                } catch (_: Exception) {
                }
                tunPfd = builder.establish() ?: return "برقراری VPN ناموفق بود (اجازه VPN رد شد یا VPN دیگری فعال است)"
                engineMode = "proxy"
                VpnManager.setMessage(getString(R.string.vpn_no_engine))
                return null
            } else {
                CoreManager.stop()
                return "موتور TUN موجود نیست و این نسخه اندروید حالت سازگار را هم پشتیبانی نمی‌کند"
            }
        }

        tunPfd = builder.establish()
            ?: return "برقراری VPN ناموفق بود (اجازه VPN رد شد یا VPN دیگری فعال است)"

        val workFd = try {
            ParcelFileDescriptor.dup(tunPfd!!.fileDescriptor).fd
        } catch (_: Exception) {
            tunPfd!!.fd
        }

        // 1) JNI hev engine (built by CI when available)
        if (HevTunnel.available()) {
            try {
                val cfg = File(cacheDir, "hev.log")
                val ok = HevTunnel.start(
                    workFd, "127.0.0.1", CoreManager.SOCKS_PORT, MTU, cfg.absolutePath
                )
                if (ok) {
                    engineMode = "hev"
                    return null
                }
            } catch (_: Throwable) {
            }
        }

        // 2) bundled tun2socks binary
        val t2s = CoreManager.tun2socksBinary(this)
        if (t2s != null) {
            val variants = listOf(
                arrayOf("--device", "fd://$workFd", "--proxy", "socks5://127.0.0.1:${CoreManager.SOCKS_PORT}", "--mtu", "$MTU", "--loglevel", "warn"),
                arrayOf("--device", "fd:$workFd", "--proxy", "socks5://127.0.0.1:${CoreManager.SOCKS_PORT}", "--mtu", "$MTU", "--loglevel", "warn")
            )
            for (args in variants) {
                try {
                    val pb = ProcessBuilder(listOf(t2s.absolutePath) + args)
                    pb.redirectErrorStream(true)
                    val p = pb.start()
                    Thread {
                        try { p.inputStream.bufferedReader().forEachLine { } } catch (_: Exception) {}
                    }.apply { isDaemon = true }.start()
                    Thread.sleep(3500)
                    if (p.isAlive) {
                        tunProcess = p
                        engineMode = "t2s"
                        return null
                    }
                    p.destroy()
                } catch (_: Exception) {
                }
            }
        }

        // 3) compatible proxy mode
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                tunPfd?.close()
            } catch (_: Exception) {}
            val compat = Builder()
                .setSession("Alpha+")
                .setMtu(MTU)
                .addAddress("26.26.26.1", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer(dns)
            if (ipv6) {
                compat.addAddress("fdfe:dcba:9876::1", 126)
                compat.addRoute("::", 0)
            }
            try {
                compat.addDisallowedApplication(packageName)
            } catch (_: Exception) {
            }
            try {
                compat.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", CoreManager.HTTP_PORT))
            } catch (_: Exception) {
            }
            tunPfd = compat.establish() ?: return "برقراری VPN ناموفق بود"
            engineMode = "proxy"
            VpnManager.setMessage(getString(R.string.vpn_no_engine))
            return null
        }

        CoreManager.stop()
        return "هیچ موتور TUNی در دسترس نبود"
    }

    private fun fail(message: String) {
        VpnManager.setState(VpnState.DISCONNECTED)
        VpnManager.setMessage(message)
        shutdown()
        stopSelf()
    }

    private fun shutdownAndStop() {
        shutdown()
        stopSelf()
    }

    private fun shutdown() {
        statsJob?.cancel(); statsJob = null
        timerJob?.cancel(); timerJob = null
        try { if (engineMode == "hev") HevTunnel.stop() } catch (_: Throwable) {}
        try { tunProcess?.destroy() } catch (_: Exception) {}
        tunProcess = null
        CoreManager.stop()
        try { tunPfd?.close() } catch (_: Exception) {}
        tunPfd = null
        if (VpnManager.state.value.state == VpnState.CONNECTED ||
            VpnManager.state.value.state == VpnState.CONNECTING
        ) {
            VpnManager.setState(VpnState.DISCONNECTED)
        }
        engineMode = ""
    }

    // ------------------------------------------------------------ meters

    private fun startMeters() {
        timerJob?.cancel()
        statsJob?.cancel()
        val baseRx = TrafficStats.getTotalRxBytes()
        val baseTx = TrafficStats.getTotalTxBytes()
        timerJob = scope.launch {
            var seconds = 0L
            while (isActive) {
                delay(1000)
                seconds++
                VpnManager.update { it.copy(seconds = seconds) }
            }
        }
        statsJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1000)
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                if (rx >= 0 && tx >= 0) {
                    val drx = (rx - baseRx).coerceAtLeast(0)
                    val dtx = (tx - baseTx).coerceAtLeast(0)
                    VpnManager.update { it.copy(rxBytes = drx, txBytes = dtx) }
                }
            }
        }
    }

    // ------------------------------------------------------------ notification

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun baseBuilder(): NotificationCompat.Builder =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(
                0, getString(R.string.notif_action_disconnect),
                PendingIntent.getService(
                    this, 1,
                    Intent(this, AlphaVpnService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

    private fun notifyState() {
        val s = VpnManager.state.value
        val (title, text) = when (s.state) {
            VpnState.CONNECTED ->
                getString(R.string.notif_connected_title) to
                    getString(R.string.notif_connected_text, s.remark.ifBlank { "-" })
            else ->
                getString(R.string.notif_connecting_title) to getString(R.string.notif_connecting_text)
        }
        notifyInternal(
            baseBuilder().setContentTitle(title).setContentText(text)
                .setProgress(0, 0, s.state == VpnState.CONNECTING).build()
        )
    }

    private fun notifyProgress(pct: Int) {
        notifyInternal(
            baseBuilder()
                .setContentTitle(getString(R.string.notif_connecting_title))
                .setContentText(getString(R.string.notif_downloading, pct))
                .setProgress(100, pct.coerceIn(0, 100), false)
                .build()
        )
    }

    private fun notifyInternal(n: Notification) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
        } catch (_: Exception) {
        }
    }

    override fun onRevoke() {
        shutdownAndStop()
        super.onRevoke()
    }

    override fun onDestroy() {
        shutdown()
        scope.cancel()
        super.onDestroy()
    }
}
