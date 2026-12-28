package com.doczis.app.ui.tools

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.R
import com.doczis.app.databinding.ItemCategoryHeaderBinding
import com.doczis.app.databinding.ItemToolCardBinding
import com.doczis.app.databinding.ItemToolRowBinding
import com.doczis.app.ui.navigation.Screen

class ToolAdapter(
    private val items: List<ToolListItem>,
    private val onToolClick: (ToolItem) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_TOOL = 1
        private const val TYPE_TOOL_ROW = 2
    }

    /** When true, tools are drawn as full-width rows (list view) instead of cards. */
    var listMode = false

    override fun getItemViewType(position: Int): Int {
        return when (val item = items[position]) {
            is ToolListItem.Header -> TYPE_HEADER
            is ToolListItem.Item -> if (listMode) TYPE_TOOL_ROW else TYPE_TOOL
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(ItemCategoryHeaderBinding.inflate(inflater, parent, false))
            TYPE_TOOL_ROW -> ToolRowViewHolder(ItemToolRowBinding.inflate(inflater, parent, false))
            else -> ToolViewHolder(ItemToolCardBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is ToolListItem.Header -> (holder as HeaderViewHolder).bind(item.category)
            is ToolListItem.Item -> when (holder) {
                is ToolRowViewHolder -> holder.bind(item.tool)
                else -> (holder as ToolViewHolder).bind(item.tool)
            }
        }
    }

    override fun getItemCount() = items.size

    fun attachSpanSizeLookup(layoutManager: GridLayoutManager) {
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return when (val item = items[position]) {
                    is ToolListItem.Header -> layoutManager.spanCount
                    is ToolListItem.Item -> if (item.fullWidth) layoutManager.spanCount else 1
                }
            }
        }
    }

    private fun badgeAndTint(tool: ToolItem): Pair<Int, Int> = when (tool.screen) {
        Screen.ImageToPdf -> R.drawable.bg_icon_badge_purple to R.color.icon_purple
        Screen.Convert -> R.drawable.bg_icon_badge_blue to R.color.icon_blue
        Screen.Ocr -> R.drawable.bg_icon_badge_green to R.color.brand_green
        Screen.ReorderPages -> R.drawable.bg_icon_badge_teal to R.color.icon_teal
        Screen.DeletePages -> R.drawable.bg_icon_badge_red to R.color.icon_red
        Screen.Split -> R.drawable.bg_icon_badge_orange to R.color.icon_orange
        Screen.Merge -> R.drawable.bg_icon_badge_orange to R.color.icon_orange
        Screen.Compress -> R.drawable.bg_icon_badge_blue to R.color.icon_blue
        Screen.ProtectPdf -> R.drawable.bg_icon_badge_red to R.color.icon_red
        Screen.UnprotectPdf -> R.drawable.bg_icon_badge_purple to R.color.icon_purple
        Screen.Watermark -> R.drawable.bg_icon_badge_teal to R.color.icon_teal
        Screen.SignPdf -> R.drawable.bg_icon_badge_green to R.color.brand_green
        else -> R.drawable.bg_icon_badge_purple to R.color.icon_purple
    }

    inner class HeaderViewHolder(
        private val binding: ItemCategoryHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(category: ToolCategory) {
            binding.categoryTitle.text = category.displayName
        }
    }

    inner class ToolViewHolder(
        private val binding: ItemToolCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(tool: ToolItem) {
            binding.toolIcon.setImageResource(tool.iconRes)
            binding.toolName.text = tool.name
            binding.toolDescription.text = tool.description

            val (badge, tint) = badgeAndTint(tool)
            binding.iconBadge.setBackgroundResource(badge)
            binding.toolIcon.setColorFilter(ContextCompat.getColor(binding.root.context, tint))

            binding.root.setOnClickListener { onToolClick(tool) }
        }
    }

    inner class ToolRowViewHolder(
        private val binding: ItemToolRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(tool: ToolItem) {
            binding.toolIcon.setImageResource(tool.iconRes)
            binding.toolName.text = tool.name
            binding.toolDescription.text = tool.description

            val (badge, tint) = badgeAndTint(tool)
            binding.iconBadge.setBackgroundResource(badge)
            binding.toolIcon.setColorFilter(ContextCompat.getColor(binding.root.context, tint))

            binding.root.setOnClickListener { onToolClick(tool) }
        }
    }
}