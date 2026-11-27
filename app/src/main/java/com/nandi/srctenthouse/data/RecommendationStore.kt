package com.nandi.srctenthouse.data

import android.content.Context
import java.security.MessageDigest
import kotlin.math.pow

/** Per-device preferences only. Signals are bounded, decay, and never leave the device. */
class RecommendationStore(context: Context) {
    private var rankingSeed = kotlin.random.Random.nextInt()
    fun startNewVisit() { rankingSeed = kotlin.random.Random.nextInt() }
    private val prefs = context.applicationContext.getSharedPreferences("decor_recommendations", Context.MODE_PRIVATE)

    enum class Action(val weight: Double) { SAVE(4.0), UNSAVE(-4.0), DOWNLOAD(3.0), SHARE_ATTEMPT(1.0) }

    fun interests(now: Long = System.currentTimeMillis()): Map<String, Double> {
        val ageDays = ((now - prefs.getLong("updated", now)).coerceAtLeast(0L) / 86_400_000.0)
        val decay = 0.5.pow(ageDays / 30.0)
        return prefs.all.mapNotNull { (key, value) ->
            if (key.startsWith("interest:") && value is Float) key.removePrefix("interest:") to value * decay else null
        }.toMap()
    }

    fun record(photo: Photo, action: Action) {
        val now = System.currentTimeMillis()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${photo.id}:${action.name}".toByteArray()).joinToString("") { "%02x".format(it) }
        val signalKey = "signal:$digest"
        // Repeated taps on the same action must not dominate recommendations.
        if (now - prefs.getLong(signalKey, 0L) < 86_400_000L) return
        val weights = interests(now).toMutableMap()
        val features = FeedRanker.tokens(photo.caption).map { "word:$it" } + "category:${photo.eventId}"
        features.forEach { feature -> weights[feature] = ((weights[feature] ?: 0.0) + action.weight).coerceIn(0.0, 20.0) }
        val retained = weights.entries.sortedByDescending { it.value }.take(200)
        val oldSignals = prefs.all.filter { it.key.startsWith("signal:") && it.value is Long }
            .entries.sortedByDescending { it.value as Long }.drop(499)
        prefs.edit().apply {
            prefs.all.keys.filter { it.startsWith("interest:") }.forEach { remove(it) }
            retained.forEach { putFloat("interest:${it.key}", it.value.toFloat()) }
            oldSignals.forEach { remove(it.key) }
            putLong(signalKey, now)
            putLong("updated", now)
        }.apply()
    }

    fun rank(photos: List<Photo>, seenStore: SeenPhotoStore, seenKeys: Set<String>): List<Photo> {
        val byId = photos.associateBy { it.id }
        return FeedRanker.rank(photos.map {
            FeedRanker.Candidate(it.id, it.imageUrl, it.eventId, it.caption, it.order,
                seenStore.isSeen(it.imageUrl, seenKeys, it.id))
        }, interests(), rankingSeed).mapNotNull(byId::get)
    }

    fun reset() { prefs.edit().clear().apply() }
}
