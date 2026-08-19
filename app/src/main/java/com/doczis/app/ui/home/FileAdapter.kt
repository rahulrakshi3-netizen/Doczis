package com.doczis.app.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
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
            binding.fileSize.text = formatSize(file.fileSize)
            binding.toolType.text = formatToolType(file.toolType)

            val name = file.fileName.lowercase()
            when {
                name.endsWith(".pdf") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pdf_viewer)
                }
                name.endsWith(".docx") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_docx)
                }
                name.endsWith(".pptx") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pptx)
                }
                name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".gif") -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_image)
                }
                else -> {
                    binding.fileTypeIcon.setImageResource(R.drawable.ic_pdf_viewer)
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
