package com.nandi.srctenthouse.data

import android.os.SystemClock
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class PhotoRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val clock: () -> Long = SystemClock::elapsedRealtime
) {
    private val vendorCacheGuard = Any()
    private val vendorCache = mutableMapOf<String, CachedVendor>()
    private val vendorLocksGuard = Any()
    private val vendorLocks = mutableMapOf<String, VendorIdLock>()

    private class VendorIdLock(val mutex: Mutex = Mutex(), var users: Int = 0)

    private fun mapCategory(doc: DocumentSnapshot): EventCategory = EventCategory(
        id = doc.id,
        name = doc.getString("name") ?: "",
        region = doc.getString("region")?.trim()?.uppercase(Locale.ROOT)?.takeIf { it == "INTL" } ?: "IN",
        coverImage = doc.getString("coverImage") ?: "",
        coverThumbnail = doc.getString("coverThumbnail") ?: "",
        order = (doc.getLong("order") ?: 0).toInt(),
        isVendor = doc.getString("type") == "vendor",
        isPaid = doc.getBoolean("isPaid") ?: false,
        showOnApp = doc.getBoolean("showOnApp") ?: false,
        locationName = doc.getString("locationName") ?: "",
        phoneNumber = doc.getString("phoneNumber") ?: "",
        latitude = doc.getDouble("latitude"),
        longitude = doc.getDouble("longitude"),
        subscriptionRequired = doc.getBoolean("subscriptionRequired") ?: false,
        subscriptionStatus = doc.getString("subscriptionStatus") ?: "",
        subscriptionExpiresAt = doc.getLong("subscriptionExpiresAt") ?: 0L,
        youtubeVideoId = doc.getString("youtubeVideoId")?.trim().orEmpty(),
        youtubeVideoTitle = doc.getString("youtubeVideoTitle")?.trim().orEmpty()
    )

    private fun EventCategory.isVisibleToCustomers(): Boolean =
        !isVendor || (showOnApp && (!subscriptionRequired ||
            (subscriptionStatus == "active" && subscriptionExpiresAt > System.currentTimeMillis())))

    private fun mapCategories(snapshot: com.google.firebase.firestore.QuerySnapshot): List<EventCategory> {
        return snapshot.documents.map(::mapCategory)
            .filter { it.isVisibleToCustomers() }
            .sortedBy { it.order }
    }

    fun getCategoriesFlow(
        onServerCategories: (List<EventCategory>) -> Unit = {}
    ): Flow<List<EventCategory>> = flow {
        var emittedFromCache = false
        val cached = try {
            db.collection("events").get(Source.CACHE).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (cached != null && !cached.isEmpty) {
            val categories = mapCategories(cached)
            emit(categories)
            emittedFromCache = true
        }

        val fresh = try {
            db.collection("events").get(Source.SERVER).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!emittedFromCache) throw e
            null
        }
        if (fresh != null) {
            val categories = mapCategories(fresh)
            onServerCategories(categories)
            emit(categories)
        }
    }

    suspend fun getCategory(eventId: String): EventCategory? {
        val document = db.collection("events").document(eventId).get().await()
        return if (document.exists()) mapCategory(document) else null
    }

    suspend fun getCategoryName(eventId: String): String = getCategory(eventId)?.name.orEmpty()

    suspend fun getVendor(eventId: String): EventCategory? {
        val idLock = synchronized(vendorLocksGuard) {
            vendorLocks.getOrPut(eventId) { VendorIdLock() }.also { it.users++ }
        }
        try {
            return idLock.mutex.withLock {
                val staleEntry = synchronized(vendorCacheGuard) { vendorCache[eventId] }
                val now = clock()
                staleEntry?.takeIf { now - it.loadedAtMillis < VENDOR_CACHE_TTL_MS }?.let {
                    return@withLock it.vendor
                }

                val document = try {
                    withTimeoutOrNull(VENDOR_FETCH_TIMEOUT_MS) {
                        db.collection("events").document(eventId).get().await()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to fetch vendor $eventId; using stale cache if available", e)
                    if (staleEntry != null) return@withLock staleEntry.vendor
                    throw e
                }

                if (document == null) {
                    val timeout = IOException("Timed out fetching vendor $eventId")
                    Log.w(TAG, "Timed out fetching vendor $eventId", timeout)
                    if (staleEntry != null) return@withLock staleEntry.vendor
                    throw timeout
                }

                try {
                    val vendor = if (!document.exists() || document.getString("type") != "vendor") {
                        null
                    } else {
                        mapCategory(document).copy(isVendor = true).takeIf { it.isVisibleToCustomers() }
                    }
                    synchronized(vendorCacheGuard) {
                        vendorCache[eventId] = CachedVendor(vendor, clock())
                    }
                    vendor
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to parse vendor $eventId; using stale cache if available", e)
                    if (staleEntry != null) staleEntry.vendor else throw e
                }
            }
        } finally {
            synchronized(vendorLocksGuard) {
                idLock.users--
                if (idLock.users == 0 && vendorLocks[eventId] === idLock) vendorLocks.remove(eventId)
            }
        }
    }

    private data class CachedVendor(val vendor: EventCategory?, val loadedAtMillis: Long)

    private companion object {
        const val TAG = "PhotoRepository"
        // Vendor publication and subscription state can change without changing the app version.
        const val VENDOR_CACHE_TTL_MS = 30 * 1000L
        const val VENDOR_FETCH_TIMEOUT_MS = 8_000L
    }

    /** Categories containing at least one image also present in the vendor album. */
    suspend fun getCategoriesForVendor(
        vendorId: String,
        categories: List<EventCategory>
    ): List<EventCategory> {
        val regularCategories = categories.filterNot { it.isVendor }
        if (regularCategories.isEmpty()) return emptyList()

        val vendorUrls = getPhotoUrls(vendorId)
        if (vendorUrls.isEmpty()) return emptyList()

        // Find all category copies of vendor images in batches instead of issuing one
        // Firestore request per category. Firestore `in` queries accept up to 30 values.
        val matchingPhotos = vendorUrls.toList().chunked(30).flatMap { urlBatch ->
            db.collection("photos")
                .whereIn("imageUrl", urlBatch)
                .get()
                .await()
                .documents
        }
        val categoryIds = regularCategories.mapTo(HashSet()) { it.id }
        val photosByCategory = matchingPhotos
            .filter { it.getString("eventId") in categoryIds }
            .groupBy { it.getString("eventId").orEmpty() }

        return regularCategories.mapNotNull { category ->
            val matchingPhoto = photosByCategory[category.id]?.firstOrNull()
            matchingPhoto?.let { doc ->
                val thumbnail = doc.getString("thumbnailUrl")?.takeIf(String::isNotBlank)
                    ?: doc.getString("imageUrl").orEmpty()
                category.copy(coverImage = thumbnail)
            }
        }
    }

    suspend fun getPhotoUrls(eventId: String): Set<String> = db.collection("photos")
        .whereEqualTo("eventId", eventId)
        .get()
        .await()
        .documents
        .mapNotNull { it.getString("imageUrl")?.takeIf(String::isNotBlank) }
        .toSet()

    /** Returns the first regular category album that contains this shared vendor image. */
    suspend fun getCategoryIdForPhoto(imageUrl: String): String? {
        if (imageUrl.isBlank()) return null
        val eventDocs = db.collection("events").get().await().documents
        val categoryOrder = eventDocs
            .filter { it.getString("type") != "vendor" }
            .associate { it.id to (it.getLong("order") ?: 0L) }
        if (categoryOrder.isEmpty()) return null

        return db.collection("photos")
            .whereEqualTo("imageUrl", imageUrl)
            .get()
            .await()
            .documents
                .mapNotNull { photo -> photo.getString("eventId")?.takeIf(categoryOrder::containsKey) }
            .distinct()
            .minByOrNull { categoryOrder[it] ?: 0L }
    }

    private fun docToPhoto(doc: com.google.firebase.firestore.DocumentSnapshot): Photo {
        return Photo(
            id = doc.id,
            eventId = doc.getString("eventId") ?: "",
            imageUrl = doc.getString("imageUrl") ?: "",
            thumbnailUrl = doc.getString("thumbnailUrl") ?: "",
            caption = doc.getString("caption") ?: "",
            order = (doc.getLong("order") ?: 0).toInt(),
            displayNumber = doc.getLong("displayNumber") ?: 0,
        )
    }

    // Forward pagination. If startAtOrder is given, jumps directly there (O(1) —
    // used when landing from search) instead of paging through from the start.
    suspend fun getPhotosPage(
        eventId: String,
        pageSize: Long = 10,
        lastVisible: DocumentSnapshot? = null,
        startAtOrder: Int? = null,
        allowedImageUrls: Set<String>? = null,
        orderDirection: Query.Direction = Query.Direction.ASCENDING
    ): PhotoPage {
        var query = db.collection("photos")
            .whereEqualTo("eventId", eventId)
            .orderBy("order", orderDirection)
            .limit(pageSize)

        return try {
            if (allowedImageUrls != null && allowedImageUrls.isEmpty()) {
                return PhotoPage(emptyList(), lastVisible, true)
            }
            var cursor = lastVisible
            var firstQuery = true
            var exhausted = false
            val photos = mutableListOf<Photo>()
            var lastScanned = lastVisible
            while (photos.size < pageSize && !exhausted) {
                var pageQuery = query
                if (firstQuery && startAtOrder != null) pageQuery = pageQuery.startAt(startAtOrder)
                else if (cursor != null) pageQuery = pageQuery.startAfter(cursor)
                val snapshot = pageQuery.get().await()
                val fetched = snapshot.documents
                lastScanned = fetched.lastOrNull() ?: cursor
                cursor = lastScanned
                firstQuery = false
                exhausted = snapshot.size() < pageSize
                val pagePhotos = fetched.map { docToPhoto(it) }
                val matchingPhotos = if (allowedImageUrls == null) pagePhotos else
                    pagePhotos.filter { it.imageUrl in allowedImageUrls }
                val remainingSlots = pageSize.toInt() - photos.size
                if (matchingPhotos.size > remainingSlots) {
                    val lastIncludedId = matchingPhotos[remainingSlots - 1].id
                    lastScanned = fetched.first { it.id == lastIncludedId }
                    photos += matchingPhotos.take(remainingSlots)
                    exhausted = false
                    break
                }
                photos += matchingPhotos
                if (fetched.isEmpty()) exhausted = true
            }
            PhotoPage(
                photos = photos.take(pageSize.toInt()),
                lastDocument = lastScanned,
                isLastPage = exhausted
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // let real cancellation (e.g. leaving the screen) propagate normally
        } catch (e: Exception) {
            android.util.Log.e("PhotoRepository", "getPhotosPage failed for eventId=$eventId", e)
            throw e
        }
    }

    // Backward pagination — loads photos just before a given order value, for when
    // the user jumped in via search and swipes UP to see what came before it.
    suspend fun getPhotosPageBefore(
        eventId: String,
        beforeOrder: Int,
        pageSize: Long = 10,
        allowedImageUrls: Set<String>? = null
    ): PhotoPageBefore {
        return try {
            if (allowedImageUrls != null && allowedImageUrls.isEmpty()) {
                return PhotoPageBefore(emptyList(), false)
            }
            var cursor: DocumentSnapshot? = null
            var exhausted = false
            val photos = mutableListOf<Photo>()
            while (photos.size < pageSize && !exhausted) {
                var query = db.collection("photos")
                .whereEqualTo("eventId", eventId)
                .whereLessThan("order", beforeOrder)
                .orderBy("order", Query.Direction.DESCENDING)
                .limit(pageSize)
                if (cursor != null) query = query.startAfter(cursor)
                val snapshot = query.get().await()
                val docs = snapshot.documents
                cursor = docs.lastOrNull()
                exhausted = snapshot.size() < pageSize
                val found = docs.map { docToPhoto(it) }
                photos += if (allowedImageUrls == null) found else
                    found.filter { it.imageUrl in allowedImageUrls }
                if (docs.isEmpty()) exhausted = true
            }

            PhotoPageBefore(
                photos = photos.take(pageSize.toInt()).reversed(),
                hasMoreBefore = !exhausted
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("PhotoRepository", "getPhotosPageBefore failed for eventId=$eventId", e)
            throw e
        }
    }

    /** Loads the next newer photos before a target while presenting reels newest-first. */
    suspend fun getPhotosPageAfterOrder(
        eventId: String,
        afterOrder: Int,
        pageSize: Long = 10,
        lastVisible: DocumentSnapshot? = null,
        allowedImageUrls: Set<String>? = null
    ): PhotoPageBefore {
        return try {
            if (allowedImageUrls != null && allowedImageUrls.isEmpty()) {
                return PhotoPageBefore(emptyList(), false, lastVisible)
            }
            var cursor = lastVisible
            var exhausted = false
            val photos = mutableListOf<Photo>()
            var lastScanned = lastVisible
            while (photos.size < pageSize && !exhausted) {
                var query = db.collection("photos")
                    .whereEqualTo("eventId", eventId)
                    .whereGreaterThan("order", afterOrder)
                    .orderBy("order", Query.Direction.ASCENDING)
                    .limit(pageSize)
                if (cursor != null) query = query.startAfter(cursor)
                val snapshot = query.get().await()
                val fetched = snapshot.documents
                lastScanned = fetched.lastOrNull() ?: cursor
                cursor = lastScanned
                exhausted = snapshot.size() < pageSize
                val found = fetched.map { docToPhoto(it) }
                val matching = if (allowedImageUrls == null) found else
                    found.filter { it.imageUrl in allowedImageUrls }
                val remainingSlots = pageSize.toInt() - photos.size
                if (matching.size > remainingSlots) {
                    val lastIncludedId = matching[remainingSlots - 1].id
                    lastScanned = fetched.first { it.id == lastIncludedId }
                    photos += matching.take(remainingSlots)
                    exhausted = false
                    break
                }
                photos += matching
                if (fetched.isEmpty()) exhausted = true
            }
            PhotoPageBefore(
                photos = photos.take(pageSize.toInt()).reversed(),
                hasMoreBefore = !exhausted,
                lastDocument = lastScanned
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("PhotoRepository", "getPhotosPageAfterOrder failed for eventId=$eventId", e)
            throw e
        }
    }

    suspend fun findPhotoByDisplayNumber(displayNumber: Long): Photo? {
        val snapshot = db.collection("photos")
            .whereEqualTo("displayNumber", displayNumber)
            .limit(1)
            .get()
            .await()
        return snapshot.documents.firstOrNull()?.let { docToPhoto(it) }
    }
}







