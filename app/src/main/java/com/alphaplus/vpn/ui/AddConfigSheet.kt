package com.alphaplus.vpn.ui

import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.alphaplus.vpn.R
import com.alphaplus.vpn.databinding.DialogManualBinding
import com.alphaplus.vpn.databinding.SheetAddConfigBinding
import com.alphaplus.vpn.db.Database
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.net.Fetchers
import com.alphaplus.vpn.parser.ConfigParser
import com.alphaplus.vpn.util.Prefs
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

class AddConfigSheet : BottomSheetDialogFragment() {

    private var _binding: SheetAddConfigBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = SheetAddConfigBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnAdd.setOnClickListener { addFromText(binding.etPaste.text.toString()) }
        binding.btnClipboard.setOnClickListener { addFromText(readClipboard()) }
        binding.btnSub.setOnClickListener { addFromSubscription() }
        binding.btnManual.setOnClickListener { openManualDialog() }
    }

    private fun readClipboard(): String {
        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        val item = cm.primaryClip?.getItemAt(0) ?: return ""
        return item.coerceToText(requireContext())?.toString() ?: ""
    }

    private fun addFromText(text: String) {
        if (text.isBlank()) {
            Toast.makeText(requireContext(), R.string.clip_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val profiles = ConfigParser.parseMany(text)
        if (profiles.isEmpty()) {
            binding.etPaste.setText(text)
        }
        insert(profiles)
    }

    private fun addFromSubscription() {
        var url = binding.etSubUrl.text.toString().trim()
        if (url.isBlank()) {
            url = Prefs.get(requireContext()).getString(Prefs.KEY_SUB_URL, "") ?: ""
        }
        if (url.isBlank()) {
            Toast.makeText(requireContext(), R.string.add_sub_hint, Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(requireContext(), R.string.free_fetching, Toast.LENGTH_SHORT).show()
        viewLifecycleOwner.lifecycleScope.launch {
            val profiles = withContext(Dispatchers.IO) { Fetchers.fetchSubscription(url) }
            insert(profiles)
        }
    }

    private fun insert(profiles: List<Profile>) {
        if (profiles.isEmpty()) {
            Toast.makeText(requireContext(), R.string.add_invalid, Toast.LENGTH_SHORT).show()
            return
        }
        val (added, dup) = Database.get(requireContext()).insertAll(profiles)
        val msg = getString(R.string.add_count_added, added) +
            (if (dup > 0) " | " + getString(R.string.add_count_ignored, dup) else "")
        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
        (activity as? SheetRefreshable)?.onSheetsClosed()
        dismissAllowingStateLoss()
    }

    // ------------------------------------------------------------ manual add

    private fun openManualDialog() {
        val dlg = DialogManualBinding.inflate(layoutInflater)
        val protocols = listOf(
            Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN,
            Protocol.SHADOWSOCKS, Protocol.HYSTERIA2, Protocol.TUIC,
            Protocol.SOCKS, Protocol.HTTP
        )
        dlg.spProtocol.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item,
            protocols.map { Protocol.displayName(it) }
        )
        dlg.spSecurity.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf("none", "tls", "reality")
        )
        dlg.spNet.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf("tcp", "ws", "grpc", "http")
        )

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.manual_title)
            .setView(dlg.root)
            .setPositiveButton(R.string.add_btn) { _, _ -> addManual(dlg, protocols) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun addManual(dlg: DialogManualBinding, protocols: List<Protocol>) {
        val host = dlg.etAddress.text.toString().trim()
        val port = dlg.etPort.text.toString().trim().toIntOrNull() ?: 0
        val secret = dlg.etSecret.text.toString().trim()
        if (host.isBlank() || port <= 0) {
            Toast.makeText(requireContext(), R.string.add_invalid, Toast.LENGTH_SHORT).show()
            return
        }
        val remark = "Manual-$host"
        val proto = protocols[dlg.spProtocol.selectedItemPosition]
        val sec = dlg.spSecurity.selectedItem?.toString() ?: "none"
        val net = dlg.spNet.selectedItem?.toString() ?: "tcp"
        val sni = dlg.etSni.text.toString().trim()
        val fp = dlg.etFp.text.toString().trim()
        val pbk = dlg.etPbk.text.toString().trim()
        val sid = dlg.etSid.text.toString().trim()
        val path = dlg.etPath.text.toString().trim()
        val wsHost = dlg.etWsHost.text.toString().trim()
        val flow = dlg.etFlow.text.toString().trim()
        val method = dlg.etMethod.text.toString().trim()

        if ((proto == Protocol.VLESS || proto == Protocol.VMESS || proto == Protocol.TROJAN ||
            proto == Protocol.SHADOWSOCKS || proto == Protocol.HYSTERIA2 || proto == Protocol.TUIC)
            && secret.isBlank()
        ) {
            Toast.makeText(requireContext(), R.string.add_invalid, Toast.LENGTH_SHORT).show()
            return
        }

        val uri: String = when (proto) {
            Protocol.VLESS -> {
                val sb = StringBuilder("vless://$secret@$host:$port?encryption=none&security=$sec&type=$net")
                if (sni.isNotBlank()) sb.append("&sni=").append(enc(sni))
                if (fp.isNotBlank()) sb.append("&fp=").append(enc(fp))
                if (pbk.isNotBlank()) sb.append("&pbk=").append(enc(pbk))
                if (sid.isNotBlank()) sb.append("&sid=").append(enc(sid))
                if (path.isNotBlank()) sb.append("&path=").append(enc(path))
                if (wsHost.isNotBlank()) sb.append("&host=").append(enc(wsHost))
                if (flow.isNotBlank()) sb.append("&flow=").append(enc(flow))
                sb.append('#').append(enc(remark))
                sb.toString()
            }
            Protocol.VMESS -> {
                val o = JSONObject()
                o.put("v", "2")
                o.put("ps", remark)
                o.put("add", host)
                o.put("port", port.toString())
                o.put("id", secret)
                o.put("aid", "0")
                o.put("scy", "auto")
                o.put("net", net)
                o.put("type", "none")
                o.put("host", wsHost)
                o.put("path", path)
                o.put("tls", if (sec == "none") "" else sec)
                o.put("sni", sni)
                o.put("fp", fp)
                val json = o.toString()
                "vmess://" + Base64.encodeToString(json.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            }
            Protocol.TROJAN -> {
                val sb = StringBuilder("trojan://$secret@$host:$port?security=tls&type=$net")
                if (sni.isNotBlank()) sb.append("&sni=").append(enc(sni))
                if (path.isNotBlank()) sb.append("&path=").append(enc(path))
                if (wsHost.isNotBlank()) sb.append("&host=").append(enc(wsHost))
                sb.append('#').append(enc(remark))
                sb.toString()
            }
            Protocol.SHADOWSOCKS -> {
                val userinfo = Base64.encodeToString(
                    "$method:$secret".toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                "ss://$userinfo@$host:$port#${enc(remark)}"
            }
            Protocol.HYSTERIA2 -> {
                val sb = StringBuilder("hy2://$secret@$host:$port")
                if (sni.isNotBlank()) sb.append("?sni=").append(enc(sni)).append("&insecure=1")
                sb.append('#').append(enc(remark))
                sb.toString()
            }
            Protocol.TUIC -> {
                val sb = StringBuilder("tuic://$secret@$host:$port?congestion_control=bbr&alpn=h3")
                if (sni.isNotBlank()) sb.append("&sni=").append(enc(sni))
                sb.append('#').append(enc(remark))
                sb.toString()
            }
            Protocol.SOCKS -> "socks://$secret@$host:$port#${enc(remark)}"
            Protocol.HTTP -> "http://$secret@$host:$port#${enc(remark)}"
            else -> return
        }

        val parsed = ConfigParser.parseLine(uri)
        insert(if (parsed != null) listOf(parsed) else emptyList())
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
