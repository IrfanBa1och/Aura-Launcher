package com.aura.launcher.ui.drawer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.aura.launcher.data.AppRepository
import com.aura.launcher.databinding.ItemDrawerAppBinding
import com.aura.launcher.model.AppEntry

class AppDrawerAdapter(
    private val appRepository: AppRepository,
    private val onAppClick: (AppEntry) -> Unit,
    private val onAppLongClick: (AppEntry) -> Boolean
) : RecyclerView.Adapter<AppDrawerAdapter.AppViewHolder>() {

    private val items = mutableListOf<AppEntry>()

    fun submitList(newItems: List<AppEntry>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemDrawerAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class AppViewHolder(
        private val binding: ItemDrawerAppBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: AppEntry) {
            binding.appLabelTextView.text = entry.label
            val icon = appRepository.getIcon(entry.componentName)
            binding.appIconImageView.setImageDrawable(icon)

            binding.root.setOnClickListener { onAppClick(entry) }
            binding.root.setOnLongClickListener { onAppLongClick(entry) }
        }
    }
}
