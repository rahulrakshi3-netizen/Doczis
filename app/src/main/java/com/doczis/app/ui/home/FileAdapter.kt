package com.doczis.app.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.ItemRecentFileBinding

class FileAdapter(
    private val onItemClick: (FileEntity) -> Unit,
    private val onItemDelete: (FileEntity) -> Unit,
    private val onItemRename: (FileEntity) -> Unit
) : ListAdapter<FileEntity, FileAdapter.ListViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ListViewHolder {
        val binding = ItemRecentFileBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ListViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ListViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ListViewHolder(
        private val binding: ItemRecentFileBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(file: FileEntity) {
            binding.fileName.text = file.fileName
            binding.metaText.text = "${formatSize(file.fileSize)} • ${formatToolType(file.toolType)} • ${relativeTime(file.createdAt)}"

            val name = file.fileName.lowercase()
            val ctx = binding.root.context
            when {
                name.endsWith(".pdf") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pdf_viewer)
                    binding.fileTypeBadge.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_red)
                    binding.fileTypeIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_red))
                }
                name.endsWith(".docx") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_docx)
                    binding.fileTypeBadge.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_blue)
                    binding.fileTypeIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_blue))
                }
                name.endsWith(".pptx") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pptx)
                    binding.fileTypeBadge.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_orange)
                    binding.fileTypeIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_orange))
                }
                name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".gif") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_image)
                    binding.fileTypeBadge.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_purple)
                    binding.fileTypeIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_purple))
                }
                else -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pdf_viewer)
                    binding.fileTypeBadge.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_green)
                    binding.fileTypeIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.brand_green))
                }
            }

            binding.root.setOnClickListener { onItemClick(file) }

            binding.menuButton.setOnClickListener { view ->
                PopupMenu(view.context, view).apply {
                    menuInflater.inflate(R.menu.menu_recent_item, menu)
                    setOnMenuItemClickListener { menuItem ->
                        when (menuItem.itemId) {
                            R.id.action_rename -> { onItemRename(file); true }
                            R.id.action_delete -> { onItemDelete(file); true }
                            else -> false
                        }
                    }
                    show()
                }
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

    private fun relativeTime(ts: Long): String {
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < 60_000 -> "Just now"
            diff < 3_600_000 -> "${diff / 60_000}m ago"
            diff < 24 * 3_600_000 -> "${diff / 3_600_000}h ago"
            diff < 48 * 3_600_000 -> "Yesterday"
            else -> "${diff / (24 * 3_600_000)}d ago"
        }
    }

    private fun formatToolType(raw: String): String {
        if (raw.isBlank()) return ""
        return when (raw.lowercase().trim()) {
            "protect" -> "Protected"
            "password_protect", "encrypt" -> "Password Protected"
            "compress" -> "Compressed"
            "ocr", "scan" -> "OCR Scanned"
            "image_to_pdf", "img_to_pdf", "convert_to_pdf" -> "Converted to PDF"
            "convert", "pdf_to_image", "pdf_to_images" -> "Converted"
            "merge" -> "Merged"
            "split" -> "Split"
            "reorder", "reorder_pages" -> "Reordered"
            "delete_pages" -> "Pages Deleted"
            "watermark" -> "Watermarked"
            "sign", "sign_pdf" -> "Signed"
            "unprotect", "remove_password" -> "Unprotected"
            "rotate" -> "Rotated"
            else -> raw.replace("_", " ").split(" ").joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<FileEntity>() {
        override fun areItemsTheSame(old: FileEntity, new: FileEntity) = old.id == new.id
        override fun areContentsTheSame(old: FileEntity, new: FileEntity) = old == new
    }
}
