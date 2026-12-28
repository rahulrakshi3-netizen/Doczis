package com.doczis.app.ui.documents

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.ItemDocumentFileBinding
import com.doczis.app.databinding.ItemDocumentFileGridBinding

class DocumentFileAdapter(
    private val onItemClick: (FileEntity) -> Unit,
    private val onItemDelete: (FileEntity) -> Unit
) : ListAdapter<FileEntity, RecyclerView.ViewHolder>(DiffCallback()) {

    companion object {
        private const val TYPE_LIST = 0
        private const val TYPE_GRID = 1
    }

    /** When true, documents are shown as 2-column cards instead of rows. */
    var gridMode = false

    override fun getItemViewType(position: Int): Int = if (gridMode) TYPE_GRID else TYPE_LIST

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_GRID) {
            GridFileViewHolder(ItemDocumentFileGridBinding.inflate(inflater, parent, false))
        } else {
            FileViewHolder(ItemDocumentFileBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val file = getItem(position)
        when (holder) {
            is GridFileViewHolder -> holder.bind(file)
            else -> (holder as FileViewHolder).bind(file)
        }
    }

    private fun applyThumbnail(icon: ImageView, bg: View, file: FileEntity): String {
        val ctx = icon.context
        val ext = file.fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> {
                icon.clearColorFilter()
                icon.setImageResource(R.drawable.ic_pdf_page)
                bg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_red)
                "PDF"
            }
            "docx" -> {
                icon.setImageResource(R.drawable.ic_docx)
                bg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_blue)
                icon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_blue))
                "DOCX"
            }
            "pptx" -> {
                icon.setImageResource(R.drawable.ic_pptx)
                bg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_orange)
                icon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_orange))
                "PPTX"
            }
            "png", "jpg", "jpeg", "webp", "gif" -> {
                icon.setImageResource(R.drawable.ic_image)
                bg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_purple)
                icon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_purple))
                ext.uppercase()
            }
            else -> {
                icon.setImageResource(R.drawable.ic_pdf_viewer)
                bg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_green)
                icon.setColorFilter(ContextCompat.getColor(ctx, R.color.brand_green))
                ext.uppercase()
            }
        }
    }

    private fun formatSize(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0)
        return when {
            safeBytes < 1024 -> "$safeBytes B"
            safeBytes < 1024 * 1024 -> "${safeBytes / 1024} KB"
            else -> "%.1f MB".format(safeBytes / (1024.0 * 1024.0))
        }
    }

    private fun showMenu(anchor: View, file: FileEntity) {
        PopupMenu(anchor.context, anchor).apply {
            menu.add("Delete")
            setOnMenuItemClickListener { item ->
                if (item.title.toString() == "Delete") {
                    onItemDelete(file)
                    true
                } else false
            }
            show()
        }
    }

    inner class FileViewHolder(
        private val binding: ItemDocumentFileBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(file: FileEntity) {
            binding.fileName.text = file.fileName
            binding.fileSize.text = formatSize(file.fileSize)
            binding.fileType.text = applyThumbnail(binding.thumbnailIcon, binding.thumbnailBg, file)

            binding.root.setOnClickListener { onItemClick(file) }
            binding.fileName.setOnClickListener { onItemClick(file) }
            binding.menuButton.setOnClickListener { showMenu(it, file) }
        }
    }

    inner class GridFileViewHolder(
        private val binding: ItemDocumentFileGridBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(file: FileEntity) {
            binding.fileName.text = file.fileName
            val type = applyThumbnail(binding.thumbnailIcon, binding.thumbnailBg, file)
            binding.fileMeta.text = "${formatSize(file.fileSize)} · $type"

            binding.root.setOnClickListener { onItemClick(file) }
            binding.menuButton.setOnClickListener { showMenu(it, file) }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<FileEntity>() {
        override fun areItemsTheSame(oldItem: FileEntity, newItem: FileEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: FileEntity, newItem: FileEntity) = oldItem == newItem
    }
}