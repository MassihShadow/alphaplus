package com.alphaplus.vpn.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.alphaplus.vpn.R
import com.alphaplus.vpn.core.AlphaVpnService
import com.alphaplus.vpn.core.VpnManager
import com.alphaplus.vpn.databinding.ActivityMainBinding
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.VpnState
import com.alphaplus.vpn.util.Fmt
import com.alphaplus.vpn.util.Prefs
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var pendingProfileId: Long = -1
    private var pulse: ValueAnimator? = null
    private var lastState: VpnState = VpnState.DISCONNECTED

    private val vpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && pendingProfileId > 0) {
                VpnManager.connect(this, Database.get(this).get(pendingProfileId) ?: return@registerForActivityResult)
            } else if (result.resultCode != RESULT_OK) {
                Toast.makeText(this, R.string.vpn_prepare, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnConnect.setOnClickListener { onConnectClicked() }
        binding.cardServer.setOnClickListener {
            startActivity(Intent(this, ConfigsActivity::class.java))
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_configs -> { startActivity(Intent(this, ConfigsActivity::class.java)); false }
                R.id.nav_free -> { startActivity(Intent(this, FreeConfigsActivity::class.java)); false }
                R.id.nav_settings -> { startActivity(Intent(this, SettingsActivity::class.java)); false }
                else -> true
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                VpnManager.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        renderServerCard()
    }

    private fun onConnectClicked() {
        val st = VpnManager.state.value.state
        if (st == VpnState.CONNECTED || st == VpnState.CONNECTING) {
            AlphaVpnService.stop(this)
            return
        }
        val id = Prefs.get(this).getLong(Prefs.KEY_ACTIVE_PROFILE, -1)
        val profile = if (id > 0) Database.get(this).get(id) else null
        if (profile == null) {
            Toast.makeText(this, R.string.no_server_selected, Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, ConfigsActivity::class.java))
            return
        }
        Toast.makeText(this, getString(R.string.connecting_toast, profile.remark), Toast.LENGTH_SHORT).show()
        val prepare = VpnManager.prepareIntent(this)
        if (prepare != null) {
            pendingProfileId = profile.id
            vpnPermission.launch(prepare)
        } else {
            VpnManager.connect(this, profile)
        }
    }

    private fun renderServerCard() {
        val id = Prefs.get(this).getLong(Prefs.KEY_ACTIVE_PROFILE, -1)
        val profile = if (id > 0) Database.get(this).get(id) else null
        if (profile == null) {
            binding.tvServerName.setText(R.string.no_server_selected)
            binding.tvServerMeta.text = ""
        } else {
            binding.tvServerName.text = profile.remark
            val country = if (profile.country.isBlank()) "" else " • " + profile.country
            val latency = if (profile.latencyMs < 0) "" else " • ${profile.latencyMs}ms"
            binding.tvServerMeta.text =
                "${com.alphaplus.vpn.model.Protocol.displayName(profile.protocol)} • ${profile.host}:${profile.port}$country$latency"
        }
    }

    private fun render(s: com.alphaplus.vpn.model.VpnUiState) {
        val dotColor = when (s.state) {
            VpnState.CONNECTED -> ContextCompat.getColor(this, R.color.green)
            VpnState.CONNECTING -> ContextCompat.getColor(this, R.color.orange)
            else -> ContextCompat.getColor(this, R.color.dotGray)
        }
        binding.statusDot.background?.setTint(dotColor)

        binding.tvStatus.setText(
            when (s.state) {
                VpnState.CONNECTED -> R.string.status_connected
                VpnState.CONNECTING -> R.string.status_connecting
                else -> R.string.status_disconnected
            }
        )
        binding.tvStatus.setTextColor(dotColor)

        binding.tvTimer.text = if (s.state == VpnState.CONNECTED) Fmt.duration(s.seconds) else "00:00:00"
        binding.tvDown.text = Fmt.bytes(s.rxBytes)
        binding.tvUp.text = Fmt.bytes(s.txBytes)

        val connected = s.state == VpnState.CONNECTED
        val connecting = s.state == VpnState.CONNECTING
        binding.imgConnectIcon.setImageResource(if (connected) R.drawable.ic_stop else R.drawable.ic_play)
        binding.tvConnectLabel.setText(
            when {
                connected -> R.string.btn_disconnect
                connecting -> R.string.status_connecting
                else -> R.string.btn_connect
            }
        )

        // one-shot "connected" feedback
        if (s.state != lastState) {
            if (s.state == VpnState.CONNECTED) {
                Toast.makeText(this, getString(R.string.connected_toast, s.remark), Toast.LENGTH_SHORT).show()
            }
            lastState = s.state
        }

        if (connecting) startPulse() else stopPulse()

        val modeText = if (s.mode.isBlank()) "" else " • ${s.mode}"
        val msg = s.message
        binding.tvEngineHint.text = when {
            msg != null -> msg
            connected -> getString(R.string.status_connected) + modeText
            else -> getString(R.string.settings_engine_desc)
        }
        binding.tvEngineHint.setTextColor(
            if (msg != null) ContextCompat.getColor(this, R.color.orange)
            else ContextCompat.getColor(this, R.color.textSecondary)
        )
        renderServerCard()
    }

    private fun startPulse() {
        if (pulse?.isRunning == true) return
        pulse = ValueAnimator.ofFloat(1f, 1.35f).apply {
            duration = 1100
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                binding.pulseRing.scaleX = v
                binding.pulseRing.scaleY = v
                binding.pulseRing.alpha = (1.4f - v).coerceIn(0.15f, 1f)
            }
            start()
        }
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        binding.pulseRing.scaleX = 1f
        binding.pulseRing.scaleY = 1f
        binding.pulseRing.alpha = if (VpnManager.state.value.state == VpnState.CONNECTED) 0.5f else 0f
    }

    override fun onDestroy() {
        stopPulse()
        super.onDestroy()
    }
}
