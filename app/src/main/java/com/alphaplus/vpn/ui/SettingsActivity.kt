package com.alphaplus.vpn.ui

import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.alphaplus.vpn.R
import com.alphaplus.vpn.core.CoreManager
import com.alphaplus.vpn.databinding.ActivitySettingsBinding
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.util.LatencyTester
import com.alphaplus.vpn.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val dnsList = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9", "208.67.222.222")

    // "" = follow system, "fa" = Persian, "en" = English
    private val langTags = listOf("", "fa", "en")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val prefs = Prefs.get(this)

        binding.btnBack.setOnClickListener { finish() }

        // ---------------- language ----------------
        val langItems = listOf(
            getString(R.string.lang_system),
            getString(R.string.lang_fa),
            getString(R.string.lang_en)
        )
        binding.spLang.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, langItems)
        val curTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        binding.spLang.setSelection(
            when {
                curTag.isBlank() -> 0
                curTag.startsWith("fa") -> 1
                else -> 2
            }
        )
        binding.spLang.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                val tag = langTags[pos]
                val cur = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                if (cur != tag) {
                    AppCompatDelegate.setApplicationLocales(
                        if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList()
                        else LocaleListCompat.forLanguageTags(tag)
                    )
                }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        binding.swAdblock.isChecked = prefs.getBoolean(Prefs.KEY_ADBLOCK, true)
        binding.swAdblock.setOnCheckedChangeListener { _, c ->
            prefs.edit().putBoolean(Prefs.KEY_ADBLOCK, c).apply()
        }

        binding.swIpv6.isChecked = prefs.getBoolean(Prefs.KEY_IPV6, true)
        binding.swIpv6.setOnCheckedChangeListener { _, c ->
            prefs.edit().putBoolean(Prefs.KEY_IPV6, c).apply()
        }

        val modeItems = listOf(
            getString(R.string.settings_vpn_mode_tun),
            getString(R.string.settings_vpn_mode_compat)
        )
        binding.spMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modeItems)
        binding.spMode.setSelection(if (prefs.getBoolean(Prefs.KEY_PREFER_TUN, true)) 0 else 1)
        binding.spMode.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                prefs.edit().putBoolean(Prefs.KEY_PREFER_TUN, pos == 0).apply()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        binding.spDns.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, dnsList)
        val dnsIdx = dnsList.indexOf(prefs.getString(Prefs.KEY_DNS, "8.8.8.8") ?: "8.8.8.8")
        binding.spDns.setSelection(if (dnsIdx >= 0) dnsIdx else 0)
        binding.spDns.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                prefs.edit().putString(Prefs.KEY_DNS, dnsList[pos]).apply()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        binding.etSubUrl.setText(prefs.getString(Prefs.KEY_SUB_URL, "") ?: "")
        binding.btnSaveSub.setOnClickListener {
            prefs.edit().putString(Prefs.KEY_SUB_URL, binding.etSubUrl.text.toString().trim()).apply()
            Toast.makeText(this, R.string.save, Toast.LENGTH_SHORT).show()
        }

        binding.btnCores.setOnClickListener { downloadCores() }
        binding.btnPingAll.setOnClickListener { pingAll() }
        binding.btnClearFree.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage(R.string.settings_clear_free_confirm)
                .setPositiveButton(R.string.delete) { _, _ ->
                    Database.get(this).clearFree()
                    Toast.makeText(this, R.string.settings_clear_free, Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun downloadCores() {
        Toast.makeText(this, R.string.core_downloading, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) { CoreManager.downloadCores(this@SettingsActivity) }
            if (err == null) {
                Toast.makeText(this@SettingsActivity, R.string.core_ready, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@SettingsActivity, getString(R.string.core_error, err), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun pingAll() {
        Toast.makeText(this, R.string.ping_running, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val profiles = withContext(Dispatchers.IO) { Database.get(this@SettingsActivity).getAll() }
            withContext(Dispatchers.IO) {
                val db = Database.get(this@SettingsActivity)
                for (p in profiles) {
                    val ms = LatencyTester.test(p.host, p.port)
                    db.updateLatency(p.id, ms)
                }
            }
            Toast.makeText(this@SettingsActivity, R.string.ping_done, Toast.LENGTH_LONG).show()
        }
    }
}
