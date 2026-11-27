package com.nandi.srctenthouse.data

import java.util.Locale
import kotlin.random.Random

/** Pure ranking logic; no network, SDK, or Android dependencies. */
object FeedRanker {
    data class Candidate(
        val id: String,
        val imageUrl: String,
        val category: String,
        val caption: String,
        val order: Int,
        val seen: Boolean
    )

    private val stopWords = setOf("the", "and", "for", "with", "this", "that", "from", "decor", "decoration", "image", "photo", "design")

    fun tokens(caption: String): Set<String> = caption.lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{M}\\p{N}]+"))
        .filter { it.length in 3..32 && it !in stopWords && it.any(Char::isLetter) }
        .take(20).toSet()

    fun rank(candidates: List<Candidate>, interests: Map<String, Double>, seed: Int): List<String> {
        val unique = candidates.distinctBy { it.id }.distinctBy { it.imageUrl.ifBlank { it.id } }
        val minOrder = unique.minOfOrNull { it.order } ?: return emptyList()
        val orderRange = (unique.maxOf { it.order }.toDouble() - minOrder).coerceAtLeast(1.0)
        fun score(item: Candidate): Double {
            val words = tokens(item.caption)
            val affinity = words.map { interests["word:$it"] ?: 0.0 }.average().takeUnless { it.isNaN() } ?: 0.0
            return (if (item.seen) 0.0 else 100.0) +
                (interests["category:${item.category}"] ?: 0.0).coerceIn(0.0, 10.0) +
                affinity.coerceIn(0.0, 20.0) + 2.0 * (item.order.toDouble() - minOrder) / orderRange +
                4.0 * Random(seed xor item.id.hashCode()).nextDouble()
        }
        val remaining = unique.sortedWith(compareByDescending<Candidate> { score(it) }.thenBy { it.id }).toMutableList()
        val result = mutableListOf<String>()
        while (remaining.isNotEmpty()) {
            // Stable within one visit, with a new mix on another visit or refresh.
            val next = if (result.size % 5 == 4) {
                remaining.filterNot { it.seen }.minByOrNull { Random(seed xor it.id.hashCode()).nextDouble() }
                    ?: remaining.first()
            } else remaining.first()
            result += next.id
            remaining.remove(next)
        }
        return result
    }
}
