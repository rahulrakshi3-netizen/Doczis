package com.doczis.app.ui.documents

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.doczis.app.R
import com.doczis.app.data.db.FileEntity
import com.doczis.app.databinding.ItemDocumentFileBinding

class DocumentFileAdapter(
    private val onItemClick: (FileEntity) -> Unit,
    private val onItemDelete: (FileEntity) -> Unit
) : ListAdapter<FileEntity, DocumentFileAdapter.FileViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FileViewHolder {
        val binding = ItemDocumentFileBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return FileViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FileViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FileViewHolder(private val binding: ItemDocumentFileBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(file: FileEntity) {
            val ctx = binding.root.context
            binding.fileName.text = file.fileName
            binding.fileSize.text = formatSize(file.fileSize)

            val ext = file.fileName.substringAfterLast('.', "").lowercase()
            when (ext) {
                "pdf" -> {
                    binding.fileType.text = "PDF"
                    binding.thumbnailIcon.setImageResource(R.drawable.ic_pdf)
                    binding.thumbnailBg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_red)
                    binding.thumbnailIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_red))
                }
                "docx" -> {
                    binding.fileType.text = "DOCX"
                    binding.thumbnailIcon.setImageResource(R.drawable.ic_convert)
                    binding.thumbnailBg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_blue)
                    binding.thumbnailIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_blue))
                }
                "pptx" -> {
                    binding.fileType.text = "PPTX"
                    binding.thumbnailIcon.setImageResource(R.drawable.ic_convert)
                    binding.thumbnailBg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_orange)
                    binding.thumbnailIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_orange))
                }
                "png", "jpg", "jpeg", "webp", "gif" -> {
                    binding.fileType.text = ext.uppercase()
                    binding.thumbnailIcon.setImageResource(R.drawable.ic_image)
                    binding.thumbnailBg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_purple)
                    binding.thumbnailIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.icon_purple))
                }
                else -> {
                    binding.fileType.text = ext.uppercase()
                    binding.thumbnailIcon.setImageResource(R.drawable.ic_pdf_viewer)
                    binding.thumbnailBg.background = ContextCompat.getDrawable(ctx, R.drawable.bg_icon_badge_green)
                    binding.thumbnailIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.brand_green))
                }
            }

            binding.root.setOnClickListener { onItemClick(file) }
            binding.fileName.setOnClickListener { onItemClick(file) }

            binding.menuButton.setOnClickListener { view ->
                android.widget.PopupMenu(view.context, view).apply {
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
        }

        private fun formatSize(bytes: Long): String {
            val safeBytes = bytes.coerceAtLeast(0)
            return when {
                safeBytes < 1024 -> "$safeBytes B"
                safeBytes < 1024 * 1024 -> "${safeBytes / 1024} KB"
                else -> "%.1f MB".format(safeBytes / (1024.0 * 1024.0))
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<FileEntity>() {
        override fun areItemsTheSame(oldItem: FileEntity, newItem: FileEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: FileEntity, newItem: FileEntity) = oldItem == newItem
    }
}
