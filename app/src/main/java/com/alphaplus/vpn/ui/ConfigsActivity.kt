package com.alphaplus.vpn.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
import com.alphaplus.vpn.util.Prefs
import com.google.android.material.chip.Chip

interface SheetRefreshable { fun onSheetsClosed() }

class ConfigsActivity : AppCompatActivity(), SheetRefreshable {

    private lateinit var binding: ActivityConfigsBinding
    private lateinit var adapter: ProfileAdapter
    private var all: List<Profile> = emptyList()
    private var filterProto: Protocol? = null
    private var query: String = ""
    private var pendingProfileId: Long = -1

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
        Prefs.get(this).edit().putLong(Prefs.KEY_ACTIVE_PROFILE, p.id).apply()
        if (VpnManager.state.value.state == VpnState.CONNECTED ||
            VpnManager.state.value.state == VpnState.CONNECTING
        ) {
            AlphaVpnService.stop(this)
            return
        }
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
}
