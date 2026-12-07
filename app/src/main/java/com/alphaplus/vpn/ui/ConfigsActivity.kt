package com.alphaplus.vpn.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.alphaplus.vpn.R
import com.alphaplus.vpn.core.AlphaVpnService
import com.alphaplus.vpn.core.VpnManager
import com.alphaplus.vpn.databinding.ActivityConfigsBinding
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.model.VpnState
import com.alphaplus.vpn.util.ClipboardUtils
import com.alphaplus.vpn.util.LatencyTester
import com.alphaplus.vpn.util.Prefs
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface SheetRefreshable { fun onSheetsClosed() }

class ConfigsActivity : AppCompatActivity(), SheetRefreshable {

    private lateinit var binding: ActivityConfigsBinding
    private lateinit var adapter: ProfileAdapter
    private var all: List<Profile> = emptyList()
    private var filterProto: Protocol? = null
    private var query: String = ""
    private var pendingProfileId: Long = -1
    private var pinging = false
    private var lastState: VpnState = VpnState.DISCONNECTED

    private val vpnPermission =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK && pendingProfileId > 0) {
                val p = Database.get(this).get(pendingProfileId)
                if (p != null) VpnManager.connect(this, p)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityConfigsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ProfileAdapter(
            emptyList(),
            onConnect = { p -> connectTo(p) },
            onCopy = { p ->
                ClipboardUtils.write(this, p.uri)
                Toast.makeText(this, R.string.copy_done, Toast.LENGTH_SHORT).show()
            },
            onDelete = { p -> confirmDelete(p) }
        )
        binding.rvProfiles.layoutManager = LinearLayoutManager(this)
        binding.rvProfiles.adapter = adapter

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {}
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s?.toString() ?: ""
                applyFilter()
            }
        })

        binding.fabAdd.setOnClickListener {
            AddConfigSheet().show(supportFragmentManager, "add_config")
        }

        binding.btnBack.setOnClickListener { finish() }

        binding.btnPingTest.setOnClickListener { if (!pinging) pingAllVisible() }

        binding.btnDeleteAll.setOnClickListener { confirmDeleteAll() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                VpnManager.state.collect { st ->
                    adapter.setActiveProfile(Prefs.get(this@ConfigsActivity)
                        .getLong(Prefs.KEY_ACTIVE_PROFILE, -1))
                    if (st.state != lastState) {
                        adapter.refreshStates()
                        when (st.state) {
                            VpnState.CONNECTED ->
                                Toast.makeText(this@ConfigsActivity,
                                    getString(R.string.connected_toast, st.remark),
                                    Toast.LENGTH_SHORT).show()
                            else -> {}
                        }
                        lastState = st.state
                    }
                }
            }
        }

        buildChips()
        reload()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSheetsClosed() { reload() }

    private fun buildChips() {
        binding.cgFilters.removeAllViews()
        val addChip: (String?, String) -> Unit = { protoId, label ->
            val chip = Chip(this)
            chip.text = label
            chip.isCheckable = true
            chip.tag = protoId
            if (protoId == null) chip.isChecked = filterProto == null
            else chip.isChecked = filterProto?.id == protoId
            chip.setOnCheckedChangeListener { c, checked ->
                if (checked) {
                    filterProto = if (protoId == null) null else Protocol.fromId(protoId)
                    for (i in 0 until binding.cgFilters.childCount) {
                        val other = binding.cgFilters.getChildAt(i) as Chip
                        if (other !== c) other.isChecked = false
                    }
                    applyFilter()
                }
            }
            binding.cgFilters.addView(chip)
        }
        addChip(null, getString(R.string.chip_all))
        for (p in Protocol.entries) {
            if (p == Protocol.UNKNOWN || p == Protocol.SSR) continue
            addChip(p.id, Protocol.displayName(p))
        }
    }

    private fun reload() {
        all = Database.get(this).getAll()
        applyFilter()
    }

    private fun applyFilter() {
        val list = all.filter { p ->
            val protoOk = filterProto == null || p.protocol == filterProto
            val q = query.trim()
            val textOk = q.isBlank() || p.remark.contains(q, true) ||
                p.host.contains(q, true) || p.country.contains(q, true)
            protoOk && textOk
        }
        adapter.submit(list)
        binding.tvCount.text = list.size.toString()
        binding.tvEmpty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun connectTo(p: Profile) {
        val st = VpnManager.state.value.state
        if (st == VpnState.CONNECTED || st == VpnState.CONNECTING) {
            AlphaVpnService.stop(this)
            return
        }
        Prefs.get(this).edit().putLong(Prefs.KEY_ACTIVE_PROFILE, p.id).apply()
        adapter.setActiveProfile(p.id)
        Toast.makeText(this, getString(R.string.connecting_toast, p.remark), Toast.LENGTH_SHORT).show()
        val prepare = VpnManager.prepareIntent(this)
        if (prepare != null) {
            pendingProfileId = p.id
            vpnPermission.launch(prepare)
        } else {
            VpnManager.connect(this, p)
        }
    }

    private fun confirmDelete(p: Profile) {
        AlertDialog.Builder(this)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                Database.get(this).delete(p.id)
                if (Prefs.get(this).getLong(Prefs.KEY_ACTIVE_PROFILE, -1) == p.id) {
                    Prefs.get(this).edit().remove(Prefs.KEY_ACTIVE_PROFILE).apply()
                }
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------------------------------------------------- delete all

    private fun confirmDeleteAll() {
        AlertDialog.Builder(this)
            .setMessage(R.string.delete_all_confirm)
            .setPositiveButton(R.string.delete) { _, _ ->
                val hadActive = Prefs.get(this).getLong(Prefs.KEY_ACTIVE_PROFILE, -1) > 0
                Database.get(this).deleteAll()
                Prefs.get(this).edit().remove(Prefs.KEY_ACTIVE_PROFILE).apply()
                if (hadActive || VpnManager.state.value.state != VpnState.DISCONNECTED) {
                    AlphaVpnService.stop(this)
                }
                reload()
                Toast.makeText(this, R.string.delete_all_done, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------------------------------------------------- ping test

    private fun pingAllVisible() {
        val targets = applyFilterList()
        if (targets.isEmpty()) return
        pinging = true
        binding.btnPingTest.isEnabled = false
        binding.btnPingTest.alpha = 0.6f
        Toast.makeText(this, R.string.ping_running, Toast.LENGTH_SHORT).show()

        val db = Database.get(this)
        val tested = mutableListOf<Profile>()
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                for (p in targets) {
                    val ms = LatencyTester.test(p.host, p.port)
                    db.updateLatency(p.id, ms)
                    tested.add(p.copy(latencyMs = ms))
                }
            }
            // merge fresh latencies into the shown list
            all = all.map { old -> tested.firstOrNull { it.id == old.id } ?: old }
            pinging = false
            binding.btnPingTest.isEnabled = true
            binding.btnPingTest.alpha = 1f
            applyFilter()
            Toast.makeText(this@ConfigsActivity, R.string.ping_done, Toast.LENGTH_SHORT).show()
        }
    }

    /** Re-applies the current filter to produce the visible list. */
    private fun applyFilterList(): List<Profile> {
        return all.filter { p ->
            val protoOk = filterProto == null || p.protocol == filterProto
            val q = query.trim()
            val textOk = q.isBlank() || p.remark.contains(q, true) ||
                p.host.contains(q, true) || p.country.contains(q, true)
            protoOk && textOk
        }
    }
}
