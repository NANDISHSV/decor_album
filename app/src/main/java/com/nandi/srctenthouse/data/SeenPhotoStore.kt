package com.nandi.srctenthouse.data

import android.content.Context
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Local, per-installation history for photos actually displayed in the reel viewer. */
class SeenPhotoStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "seen_photo_history",
        Context.MODE_PRIVATE
    )
    private val keyCache = ConcurrentHashMap<String, String>()

    fun getSeenImageKeys(): Set<String> = preferences
        .getStringSet(KEY_SEEN_IMAGES, emptySet())
        .orEmpty()
        .toSet()

    fun isSeen(
        imageUrl: String,
        seenKeys: Set<String> = getSeenImageKeys(),
        photoId: String = ""
    ): Boolean = (photoId.isNotBlank() && photoIdKey(photoId) in seenKeys) ||
        (imageUrl.isNotBlank() && imageKey(imageUrl) in seenKeys)

    fun markSeen(imageUrl: String, photoId: String = "") {
        if (imageUrl.isBlank() && photoId.isBlank()) return
        val updated = getSeenImageKeys().toMutableSet()
        var changed = false
        if (imageUrl.isNotBlank()) changed = updated.add(imageKey(imageUrl)) || changed
        if (photoId.isNotBlank()) changed = updated.add(photoIdKey(photoId)) || changed
        if (changed) {
            preferences.edit().putStringSet(KEY_SEEN_IMAGES, updated).apply()
        }
    }

    private fun photoIdKey(photoId: String): String = "photo:$photoId"

    private fun imageKey(imageUrl: String): String = keyCache.getOrPut(imageUrl) {
        MessageDigest
            .getInstance("SHA-256")
            .digest(imageUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    private companion object {
        const val KEY_SEEN_IMAGES = "seen_image_keys"
    }
}

/** Freezes the seen history used for ordering until the next fresh app launch. */
object SeenPhotoSession {
    @Volatile
    private var prioritizationSeenKeys: Set<String>? = null

    @Synchronized
    fun beginSession(context: Context, newLaunch: Boolean) {
        if (newLaunch || prioritizationSeenKeys == null) {
            prioritizationSeenKeys = SeenPhotoStore(context).getSeenImageKeys()
            CategoryPhotoOrderSession.clear()
        }
    }

    fun getPrioritizationSeenKeys(): Set<String> = prioritizationSeenKeys.orEmpty()
}

/** Keeps the displayed thumbnail order stable while navigating between thumbnails and reels. */
object CategoryPhotoOrderSession {
    private val orders = ConcurrentHashMap<String, List<String>>()

    fun clear() { orders.clear() }

    fun get(eventId: String, vendorId: String?): List<String>? =
        orders["$eventId|${vendorId.orEmpty()}"]

    fun set(eventId: String, vendorId: String?, photoIds: List<String>) {
        orders["$eventId|${vendorId.orEmpty()}"] = photoIds
    }
}
