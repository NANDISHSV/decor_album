package com.nandi.srctenthouse.data

import com.google.firebase.firestore.DocumentSnapshot

data class EventCategory(
    val id: String = "",
    val name: String = "",
    val region: String = "IN",
    val coverImage: String = "",
    val coverThumbnail: String = "",
    val order: Int = 0,
    val isVendor: Boolean = false,
    val isPaid: Boolean = false,
    val showOnApp: Boolean = false,
    val locationName: String = "",
    val phoneNumber: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val subscriptionRequired: Boolean = false,
    val subscriptionStatus: String = "",
    val subscriptionExpiresAt: Long = 0L,
    val youtubeVideoId: String = "",
    val youtubeVideoTitle: String = ""
)

data class Photo(
    val id: String = "",
    val eventId: String = "",
    val imageUrl: String = "",
    val caption: String = "",
    val order: Int = 0,
    val displayNumber: Long = 0,
    val thumbnailUrl: String = ""
)

data class PhotoPage(
    val photos: List<Photo>,
    val lastDocument: DocumentSnapshot?,
    val isLastPage: Boolean
)

data class PhotoPageBefore(
    val photos: List<Photo>,
    val hasMoreBefore: Boolean,
    val lastDocument: DocumentSnapshot? = null
)





