package com.doczis.app.util

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.PriorityQueue
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlin.math.sqrt

@Singleton
class DocumentProcessor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    init {
        PDFBoxResourceLoader.init(context)
    }

    suspend fun extractText(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val doc = PDDocument.load(stream)
                val stripper = PDFTextStripper()
                val text = stripper.getText(doc)
                doc.close()
                text
            } ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    suspend fun summarize(text: String, sentenceCount: Int = 5): String =
        withContext(Dispatchers.Default) {
            val sentences = splitIntoSentences(text)
            if (sentences.isEmpty()) return@withContext "No text found in document."
            if (sentences.size <= sentenceCount) return@withContext sentences.joinToString(" ")

            val wordFreq = computeWordFrequency(text)
            val scored = sentences.mapIndexed { index, sentence ->
                val score = scoreSentence(sentence, wordFreq, index, sentences.size)
                ScoredSentence(index, sentence, score)
            }

            scored.sortedByDescending { it.score }
                .take(sentenceCount)
                .sortedBy { it.index }
                .joinToString(" ") { it.sentence }
        }

    suspend fun extractKeywords(text: String, count: Int = 10): List<String> =
        withContext(Dispatchers.Default) {
            val words = tokenize(text)
            val freq = mutableMapOf<String, Int>()
            for (word in words) {
                if (word.length > 2 && word !in STOP_WORDS) {
                    freq[word] = (freq[word] ?: 0) + 1
                }
            }
            freq.entries.sortedByDescending { it.value }
                .take(count)
                .map { it.key }
        }

    suspend fun answerQuestion(text: String, question: String): String =
        withContext(Dispatchers.Default) {
            val sentences = splitIntoSentences(text)
            if (sentences.isEmpty()) return@withContext "No text found in document."

            val questionKeywords = tokenize(question.lowercase())
                .filter { it.length > 2 && it !in STOP_WORDS }

            if (questionKeywords.isEmpty()) {
                return@withContext "Could not understand the question. Please try rephrasing."
            }

            val scored = sentences.map { sentence ->
                val sentWords = tokenize(sentence.lowercase())
                var relevance = 0.0
                for (keyword in questionKeywords) {
                    if (keyword in sentWords) {
                        relevance += 2.0
                    }
                    for (sentWord in sentWords) {
                        if (sentWord.startsWith(keyword) || keyword.startsWith(sentWord)) {
                            relevance += 1.0
                        }
                    }
                }
                ScoredSentence(0, sentence, relevance)
            }

            val relevant = scored.filter { it.score > 0 }
                .sortedByDescending { it.score }
                .take(3)

            if (relevant.isEmpty()) {
                "I couldn't find a direct answer in the document. Here are some keywords: " +
                    extractKeywords(text, 5).joinToString(", ")
            } else {
                relevant.joinToString(" ") { it.sentence }
            }
        }

    suspend fun rewriteText(text: String, mode: String = "simplify"): String =
        withContext(Dispatchers.Default) {
            val sentences = splitIntoSentences(text)
            when (mode) {
                "simplify" -> sentences.joinToString(" ") { simplifySentence(it) }
                "formal" -> sentences.joinToString(" ") { formalizeSentence(it) }
                "bullet" -> sentences.joinToString("\n") { "• ${it.trim()}" }
                else -> text
            }
        }

    private fun splitIntoSentences(text: String): List<String> {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        return cleaned.split(Regex("(?<=[.!?])\\s+"))
            .filter { it.length > 10 }
            .map { it.trim() }
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 1 }
    }

    private fun computeWordFrequency(text: String): Map<String, Double> {
        val words = tokenize(text)
        val freq = mutableMapOf<String, Int>()
        for (word in words) {
            if (word.length > 2 && word !in STOP_WORDS) {
                freq[word] = (freq[word] ?: 0) + 1
            }
        }
        val maxFreq = freq.values.maxOrNull()?.toDouble() ?: 1.0
        return freq.mapValues { it.value / maxFreq }
    }

    private fun scoreSentence(
        sentence: String,
        wordFreq: Map<String, Double>,
        index: Int,
        totalSentences: Int
    ): Double {
        val words = tokenize(sentence)
        var wordScore = 0.0
        for (word in words) {
            wordScore += (wordFreq[word] ?: 0.0)
        }
        val avgWordScore = if (words.isNotEmpty()) wordScore / words.size else 0.0

        val positionBonus = when {
            index == 0 -> 0.3
            index < totalSentences * 0.15 -> 0.2
            index > totalSentences * 0.85 -> 0.15
            else -> 0.0
        }

        val lengthBonus = if (words.size in 8..25) 0.1 else 0.0

        return avgWordScore + positionBonus + lengthBonus
    }

    private fun simplifySentence(sentence: String): String {
        var result = sentence
        val complexWords = mapOf(
            "utilize" to "use", "commence" to "start", "terminate" to "end",
            "subsequently" to "then", "approximately" to "about",
            "demonstrate" to "show", "subsequently" to "after",
            "furthermore" to "also", "nevertheless" to "but",
            "consequently" to "so", "prior to" to "before",
            "in the event that" to "if", "a large number of" to "many",
            "due to the fact that" to "because", "in order to" to "to",
            "it is important to note that" to "",
            "it should be noted that" to "", "with regard to" to "about",
            "in terms of" to "for", "at this point in time" to "now",
            "for the purpose of" to "to", "in the near future" to "soon"
        )
        for ((complex, simple) in complexWords) {
            result = result.replace(complex, simple, ignoreCase = true)
        }
        return result.trim()
    }

    private fun formalizeSentence(sentence: String): String {
        var result = sentence
        val informalToFormal = mapOf(
            "a lot" to "numerous", "get" to "obtain", "give" to "provide",
            "help" to "assist", "show" to "demonstrate", "start" to "commence",
            "end" to "conclude", "use" to "utilize", "buy" to "purchase",
            "big" to "significant", "small" to "minimal"
        )
        for ((informal, formal) in informalToFormal) {
            result = result.replace(Regex("\\b$informal\\b", RegexOption.IGNORE_CASE), formal)
        }
        return result.trim()
    }

    data class ScoredSentence(val index: Int, val sentence: String, val score: Double)

    companion object {
        private val STOP_WORDS = setOf(
            "the", "a", "an", "is", "are", "was", "were", "be", "been", "being",
            "have", "has", "had", "do", "does", "did", "will", "would", "could",
            "should", "may", "might", "shall", "can", "to", "of", "in", "for",
            "on", "with", "at", "by", "from", "as", "into", "through", "during",
            "before", "after", "above", "below", "between", "out", "off", "over",
            "under", "again", "further", "then", "once", "here", "there", "when",
            "where", "why", "how", "all", "each", "every", "both", "few", "more",
            "most", "other", "some", "such", "no", "nor", "not", "only", "own",
            "same", "so", "than", "too", "very", "just", "because", "but", "and",
            "or", "if", "while", "about", "up", "it", "its", "that", "this",
            "these", "those", "what", "which", "who", "whom", "he", "she", "they",
            "them", "we", "you", "me", "my", "your", "his", "her", "our", "their",
            "this", "also", "however", "therefore", "moreover", "although", "though"
        )
    }
}
