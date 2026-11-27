package com.nandi.srctenthouse.data

import org.junit.Assert.*
import org.junit.Test

class FeedRankerTest {
    private fun photo(id: String, caption: String = "", seen: Boolean = false, order: Int = 1) =
        FeedRanker.Candidate(id, "https://images/$id", "birthday", caption, order, seen)

    @Test fun unseenOutranksHighlyPreferredSeenPhoto() {
        val result = FeedRanker.rank(listOf(photo("seen", "pink balloons", true, 100), photo("new")),
            mapOf("word:pink" to 20.0, "category:birthday" to 10.0), 1)
        assertEquals("new", result.first())
    }

    @Test fun learnsStyleFromCaptionWords() {
        assertEquals("pink", FeedRanker.rank(listOf(photo("blue", "blue flowers"), photo("pink", "pink balloons")),
            mapOf("word:pink" to 8.0, "word:balloons" to 8.0), 1).first())
    }

    @Test fun newVisitChangesColdStartMix() {
        val input = (1..30).map { photo("$it", order = it) }
        assertNotEquals(FeedRanker.rank(input, emptyMap(), 1).take(4), FeedRanker.rank(input, emptyMap(), 2).take(4))
    }

    @Test fun removesDuplicateIdsAndImages() {
        val original = photo("one")
        assertEquals(listOf("one"), FeedRanker.rank(listOf(original, original, original.copy(id = "copy")), emptyMap(), 1))
    }

    @Test fun stableExplorationKeepsEveryUniqueCandidate() {
        val input = (1..30).map { photo("$it", order = it) }
        val first = FeedRanker.rank(input, emptyMap(), 42)
        assertEquals(first, FeedRanker.rank(input, emptyMap(), 42))
        assertEquals(input.map { it.id }.toSet(), first.toSet())
        assertEquals(input.size, first.size)
    }

    @Test fun supportsUnicodeAndEmptyInput() {
        assertTrue(FeedRanker.tokens("Blue BLUE #flowers 123").containsAll(listOf("blue", "flowers")))
        assertFalse(FeedRanker.tokens("123").contains("123"))
        assertTrue(FeedRanker.tokens("ಹೂವು").contains("ಹೂವು"))
        assertEquals(emptyList<String>(), FeedRanker.rank(emptyList(), emptyMap(), 1))
    }
}
