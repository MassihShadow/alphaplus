package com.alphaplus.vpn.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.alphaplus.vpn.databinding.ItemCountryBinding

data class CountryItem(val code: String, val name: String)

class CountryAdapter(
    private var items: List<CountryItem>,
    private val onClick: (CountryItem) -> Unit
) : RecyclerView.Adapter<CountryAdapter.Holder>() {

    class Holder(val binding: ItemCountryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemCountryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.binding.tvCode.text = item.code.ifBlank { "*" }
        holder.binding.tvName.text = item.name
        holder.binding.root.setOnClickListener { onClick(item) }
    }

    fun submit(list: List<CountryItem>) {
        items = list
        notifyDataSetChanged()
    }
}
