package com.alphaplus.vpn.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.alphaplus.vpn.R
import com.alphaplus.vpn.core.VpnManager
import com.alphaplus.vpn.databinding.ItemProfileBinding
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol
import com.alphaplus.vpn.model.VpnState

class ProfileAdapter(
    private var items: List<Profile>,
    private val onConnect: (Profile) -> Unit,
    private val onCopy: (Profile) -> Unit,
    private val onDelete: (Profile) -> Unit
) : RecyclerView.Adapter<ProfileAdapter.Holder>() {

    private var activeProfileId: Long = -1

    fun setActiveProfile(id: Long) {
        if (activeProfileId != id) {
            activeProfileId = id
            notifyDataSetChanged()
        }
    }

    /** Re-binds visible rows so the connection badge stays in sync. */
    fun refreshStates() {
        notifyDataSetChanged()
    }

    class Holder(val binding: ItemProfileBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemProfileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val p = items[position]
        val b = holder.binding
        val ctx = holder.binding.root.context

        b.tvFlag.text = p.country.ifBlank { "--" }
        b.tvRemark.text = p.remark
        b.tvMeta.text = "${Protocol.displayName(p.protocol)} • ${p.host}:${p.port}"

        if (p.latencyMs < 0) {
            b.tvLatency.setText(R.string.ping_fail)
            b.tvLatency.setTextColor(ctx.getColor(R.color.red))
        } else {
            b.tvLatency.text = "${p.latencyMs}ms"
            b.tvLatency.setTextColor(
                ctx.getColor(
                    when {
                        p.latencyMs < 300 -> R.color.green
                        p.latencyMs < 800 -> R.color.orange
                        else -> R.color.red
                    }
                )
            )
        }

        // active-connection badge
        val st = VpnManager.state.value
        val active = activeProfileId > 0 && p.id == activeProfileId
        if (active && st.state == VpnState.CONNECTED) {
            b.tvState.text = ctx.getString(R.string.status_connected)
            b.tvState.setTextColor(ctx.getColor(R.color.green))
            b.tvState.visibility = View.VISIBLE
        } else if (active && st.state == VpnState.CONNECTING) {
            b.tvState.text = ctx.getString(R.string.status_connecting)
            b.tvState.setTextColor(ctx.getColor(R.color.orange))
            b.tvState.visibility = View.VISIBLE
        } else {
            b.tvState.visibility = View.GONE
        }
        b.tvFlag.setTextColor(ctx.getColor(if (active) R.color.green else R.color.accent))

        b.btnConnectItem.setOnClickListener { onConnect(p) }
        b.btnCopyItem.setOnClickListener { onCopy(p) }
        b.btnDeleteItem.setOnClickListener { onDelete(p) }
        b.root.setOnClickListener { onConnect(p) }
        b.root.setOnLongClickListener {
            onCopy(p)
            true
        }
    }

    fun submit(list: List<Profile>) {
        items = list
        notifyDataSetChanged()
    }
}
