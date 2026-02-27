package com.lutcam.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.lutcam.R
import com.lutcam.data.LutItem

class BrandAdapter(
    private val brands: List<String>,
    private val onSelect: (String) -> Unit
) : RecyclerView.Adapter<BrandAdapter.VH>() {

    var selectedPos = 0

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tv: TextView = v.findViewById(R.id.tvBrand)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_brand, p, false))

    override fun getItemCount() = brands.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        h.tv.text = brands[pos]
        h.itemView.isSelected = pos == selectedPos
        h.itemView.setOnClickListener {
            val old = selectedPos
            selectedPos = h.bindingAdapterPosition
            notifyItemChanged(old); notifyItemChanged(selectedPos)
            onSelect(brands[selectedPos])
        }
    }
}

class LutAdapter(
    private var items: List<LutItem>,
    private val onSelect: (LutItem) -> Unit,
    private val onLongPress: ((LutItem) -> Unit)? = null,
) : RecyclerView.Adapter<LutAdapter.VH>() {

    var selectedPos = -1

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name:  TextView = v.findViewById(R.id.tvLutName)
        val badge: TextView = v.findViewById(R.id.tvBadge)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_lut, p, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = items[pos]
        h.name.text = item.name
        h.badge.visibility = if (item.isCustom) View.VISIBLE else View.GONE
        h.itemView.isSelected = pos == selectedPos
        h.itemView.setOnClickListener {
            val old = selectedPos; selectedPos = h.bindingAdapterPosition
            notifyItemChanged(old); notifyItemChanged(selectedPos)
            onSelect(items[selectedPos])
        }
        h.itemView.setOnLongClickListener { onLongPress?.invoke(item); true }
    }

    fun update(list: List<LutItem>) { items = list; selectedPos = -1; notifyDataSetChanged() }
}
