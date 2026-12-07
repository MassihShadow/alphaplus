package com.alphaplus.vpn.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.alphaplus.vpn.R
import com.alphaplus.vpn.databinding.ItemProfileBinding
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol

class ProfileAdapter(
    private var items: List<Profile>,
    private val onConnect: (Profile) -> Unit,
    private val onCopy: (Profile) -> Unit,
    private val onDelete: (Profile) -> Unit
) : RecyclerView.Adapter<ProfileAdapter.Holder>() {

    class Holder(val binding: ItemProfileBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemProfileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val p = items[position]
        val b = holder.binding

        b.tvFlag.text = p.country.ifBlank { "--" }
        b.tvRemark.text = p.remark
        b.tvMeta.text = "${Protocol.displayName(p.protocol)} • ${p.host}:${p.port}"

        if (p.latencyMs < 0) {
            b.tvLatency.setText(R.string.ping_fail)
            b.tvLatency.setTextColor(holder.binding.root.context.getColor(R.color.red))
        } else {
            b.tvLatency.text = "${p.latencyMs}ms"
            val c = holder.binding.root.context
            b.tvLatency.setTextColor(
                c.getColor(
                    when {
                        p.latencyMs < 300 -> R.color.green
                        p.latencyMs < 800 -> R.color.orange
                        else -> R.color.red
                    }
                )
            )
        }

        b.btnConnectItem.setOnClickListener { onConnect(p) }
        b.btnCopyItem.setOnClickListener { onCopy(p) }
        b.btnDeleteItem.setOnClickListener { onDelete(p) }
        b.root.setOnClickListener { onConnect(p) }
    }

    fun submit(list: List<Profile>) {
        items = list
        notifyDataSetChanged()
    }
}
