package com.alphaplus.vpn.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.alphaplus.vpn.R
import com.alphaplus.vpn.databinding.ActivityFreeBinding
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.net.Fetchers
import com.alphaplus.vpn.util.Countries
import com.alphaplus.vpn.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FreeConfigsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFreeBinding
    private var busy = false

    private val freeProtocols = listOf(
        Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN,
        Protocol.SHADOWSOCKS, Protocol.HYSTERIA2, Protocol.TUIC
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFreeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        binding.rvCountries.layoutManager = GridLayoutManager(this, 3)

        val isFa = resources.configuration.locales[0].language == "fa"
        val items = mutableListOf(CountryItem("", if (isFa) "همه کشورها" else getString(R.string.free_country_all)))
        for (c in Countries.ALL) items.add(CountryItem(c.code, if (isFa) c.fa else c.en))

        binding.rvCountries.adapter = CountryAdapter(items) { item ->
            showProtocolDialog(item)
        }

        binding.swAutoUpdate.isChecked = Prefs.get(this).getBoolean(Prefs.KEY_AUTO_UPDATE, true)
        binding.swAutoUpdate.setOnCheckedChangeListener { _, checked ->
            Prefs.get(this).edit().putBoolean(Prefs.KEY_AUTO_UPDATE, checked).apply()
        }

        binding.btnUpdateNow.setOnClickListener {
            val prefs = Prefs.get(this)
            val sel = readSelections(prefs).firstOrNull()
            val country = sel?.optString("country", "") ?: ""
            val proto = Protocol.fromId(sel?.optString("protocol", ""))
            fetch(country, proto)
        }

        renderLastUpdate()
    }

    private fun showProtocolDialog(item: CountryItem) {
        val names = freeProtocols.map { Protocol.displayName(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.free_protocol_title) + " (${item.code.ifBlank { "*" }})")
            .setItems(names) { _, i ->
                fetch(item.code, freeProtocols[i])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun readSelections(prefs: android.content.SharedPreferences): List<JSONObject> {
        val raw = prefs.getString(Prefs.KEY_SELECTIONS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<JSONObject>()
            for (i in 0 until arr.length()) out.add(arr.getJSONObject(i))
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSelection(country: String, protocol: Protocol) {
        val prefs = Prefs.get(this)
        val list = readSelections(prefs).toMutableList()
        list.removeAll { it.optString("country", "") == country && it.optString("protocol", "") == protocol.id }
        list.add(0, JSONObject().put("country", country).put("protocol", protocol.id))
        while (list.size > 12) list.removeAt(list.size - 1)
        val arr = JSONArray()
        for (o in list) arr.put(o)
        prefs.edit().putString(Prefs.KEY_SELECTIONS, arr.toString()).apply()
    }

    private fun fetch(country: String, protocol: Protocol) {
        if (busy) return
        busy = true
        binding.pbFree.visibility = View.VISIBLE
        Toast.makeText(this, R.string.free_fetching, Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val profiles = withContext(Dispatchers.IO) {
                val prefs = Prefs.get(this@FreeConfigsActivity)
                val subUrl = prefs.getString(Prefs.KEY_SUB_URL, null)
                val list = Fetchers.fetchFree(
                    country, protocol, 10,
                    Database.get(this@FreeConfigsActivity).getUris(), subUrl
                )
                Database.get(this@FreeConfigsActivity).insertAll(list, isFree = true).first
            }
            busy = false
            binding.pbFree.visibility = View.GONE

            if (profiles > 0) {
                saveSelection(country, protocol)
                Prefs.get(this@FreeConfigsActivity).edit()
                    .putLong(Prefs.KEY_LAST_FREE_UPDATE, System.currentTimeMillis()).apply()
                renderLastUpdate()
                val msg = if (profiles == 10) getString(R.string.free_result_ok)
                else getString(R.string.free_result_partial, profiles)
                Toast.makeText(this@FreeConfigsActivity, msg, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@FreeConfigsActivity, R.string.free_result_empty, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun renderLastUpdate() {
        val t = Prefs.get(this).getLong(Prefs.KEY_LAST_FREE_UPDATE, 0)
        if (t <= 0) {
            binding.tvLastUpdate.setText(R.string.free_never)
        } else {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            binding.tvLastUpdate.text = getString(R.string.free_last_update, fmt.format(Date(t)))
        }
    }
}
