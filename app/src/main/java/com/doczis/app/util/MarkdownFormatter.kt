package com.doczis.app.util

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.BulletSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import androidx.core.content.ContextCompat
import com.doczis.app.R

object MarkdownFormatter {

    private const val FLAG = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE

    fun format(context: Context, markdown: String): CharSequence {
        if (markdown.isBlank()) return markdown

        val codeBg = ContextCompat.getColor(context, R.color.surface_card_alt)
        val linkColor = ContextCompat.getColor(context, R.color.icon_blue)

        val builder = SpannableStringBuilder()
        val segments = markdown.split("```")

        for ((index, segment) in segments.withIndex()) {
            if (index % 2 == 1) {
                appendCodeBlock(builder, segment, codeBg)
            } else if (segment.isNotEmpty()) {
                appendProse(builder, segment)
            }
        }

        applyInlineCode(builder, codeBg)
        applyBold(builder)
        applyItalic(builder)
        applyLinks(builder, linkColor)

        trimTrailingNewlines(builder)
        return builder
    }

    private fun appendProse(builder: SpannableStringBuilder, text: String) {
        for (line in text.split("\n")) {
            val trimmed = line.trimEnd()
            when {
                trimmed.matches(Regex("^#{1,6}\\s+.+")) -> {
                    val level = trimmed.takeWhile { it == '#' }.length
                    val content = trimmed.dropWhile { it == '#' }.trim()
                    val start = builder.length
                    builder.append(content).append("\n")
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length - 1, FLAG)
                    builder.setSpan(
                        RelativeSizeSpan(if (level <= 2) 1.15f else 1.05f),
                        start, builder.length - 1, FLAG
                    )
                }
                trimmed.matches(Regex("^\\s*[-*•]\\s+.+")) -> {
                    val content = trimmed.replaceFirst(Regex("^\\s*[-*•]\\s+"), "")
                    val start = builder.length
                    builder.append(content).append("\n")
                    builder.setSpan(BulletSpan(10), start, builder.length - 1, FLAG)
                }
                trimmed.isBlank() -> builder.append("\n")
                else -> builder.append(trimmed).append("\n")
            }
        }
    }

    private fun appendCodeBlock(builder: SpannableStringBuilder, block: String, codeBg: Int) {
        val lines = block.trimEnd('\n').split("\n").toMutableList()
        if (lines.size > 1 && lines.first().isNotBlank() && !lines.first().contains(' ')) {
            lines.removeAt(0)
        }
        val body = lines.joinToString("\n")
        if (body.isBlank()) return

        val start = builder.length
        builder.append(body).append("\n")
        builder.setSpan(TypefaceSpan("monospace"), start, builder.length - 1, FLAG)
        builder.setSpan(BackgroundColorSpan(codeBg), start, builder.length - 1, FLAG)
    }

    private fun applyInlineCode(builder: SpannableStringBuilder, codeBg: Int) {
        val regex = Regex("`([^`\n]+)`")
        while (true) {
            val m = regex.find(builder.toString()) ?: break
            val content = m.groupValues[1]
            val start = m.range.first
            val end = start + content.length
            builder.replace(start, m.range.last + 1, content)
            builder.setSpan(TypefaceSpan("monospace"), start, end, FLAG)
            builder.setSpan(BackgroundColorSpan(codeBg), start, end, FLAG)
        }
    }

    private fun applyBold(builder: SpannableStringBuilder) {
        val regex = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__")
        while (true) {
            val m = regex.find(builder.toString()) ?: break
            val content = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val start = m.range.first
            val end = start + content.length
            builder.replace(start, m.range.last + 1, content)
            builder.setSpan(StyleSpan(Typeface.BOLD), start, end, FLAG)
        }
    }

    private fun applyItalic(builder: SpannableStringBuilder) {
        val regex = Regex("(?<![*\\w])\\*([^*\n]+?)\\*(?!\\*)|(?<![\\w_])_([^_\n]+?)_(?![\\w_])")
        while (true) {
            val m = regex.find(builder.toString()) ?: break
            val content = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val start = m.range.first
            val end = start + content.length
            builder.replace(start, m.range.last + 1, content)
            builder.setSpan(StyleSpan(Typeface.ITALIC), start, end, FLAG)
        }
    }

    private fun applyLinks(builder: SpannableStringBuilder, linkColor: Int) {
        val regex = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
        while (true) {
            val m = regex.find(builder.toString()) ?: break
            val content = m.groupValues[1]
            val start = m.range.first
            val end = start + content.length
            builder.replace(start, m.range.last + 1, content)
            builder.setSpan(UnderlineSpan(), start, end, FLAG)
            builder.setSpan(ForegroundColorSpan(linkColor), start, end, FLAG)
        }
    }

    private fun trimTrailingNewlines(builder: SpannableStringBuilder) {
        while (builder.isNotEmpty() && builder.last() == '\n') {
            builder.delete(builder.length - 1, builder.length)
        }
    }
}
