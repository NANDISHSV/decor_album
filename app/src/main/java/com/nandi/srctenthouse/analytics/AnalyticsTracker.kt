package com.nandi.srctenthouse.analytics

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

/** App interaction events. Do not add photo IDs, search terms, URLs, or other user content here. */
object AnalyticsTracker {
    fun photoSearchFinished(context: Context, outcome: String) = log(
        context,
        "photo_search_result",
        Bundle().apply { putString("outcome", outcome) }
    )

    fun categoryOpened(context: Context) = log(
        context,
        FirebaseAnalytics.Event.SELECT_CONTENT,
        Bundle().apply { putString(FirebaseAnalytics.Param.CONTENT_TYPE, "category") }
    )

    fun photoSearchSubmitted(context: Context) = log(
        context,
        FirebaseAnalytics.Event.SEARCH,
        Bundle().apply { putString("search_type", "photo_number") }
    )

    fun categorySearchResultSelected(context: Context) = log(
        context,
        FirebaseAnalytics.Event.SEARCH,
        Bundle().apply {
            putString("search_type", "category")
            putString(FirebaseAnalytics.Param.CONTENT_TYPE, "category")
        }
    )

    fun imageSaved(context: Context) = log(
        context,
        FirebaseAnalytics.Event.ADD_TO_WISHLIST,
        Bundle().apply { putString(FirebaseAnalytics.Param.CONTENT_TYPE, "image") }
    )

    fun imageUnsaved(context: Context) = log(context, "image_unsaved")

    fun imageDownloaded(context: Context) = log(
        context,
        "image_download",
        Bundle().apply { putString(FirebaseAnalytics.Param.CONTENT_TYPE, "image") }
    )

    fun imageShared(context: Context) = log(
        context,
        FirebaseAnalytics.Event.SHARE,
        Bundle().apply {
            putString(FirebaseAnalytics.Param.CONTENT_TYPE, "image")
            putString(FirebaseAnalytics.Param.METHOD, "system_chooser")
        }
    )

    fun vendorContactTapped(
        context: Context,
        vendorId: String,
        vendorName: String,
        contactMethod: String
    ) = log(
        context,
        "vendor_contact_tap",
        Bundle().apply {
            putString("vendor_id", vendorId)
            putString("vendor_name", vendorName)
            putString("contact_method", contactMethod)
        }
    )

    fun vendorRequestSubmitted(context: Context) = log(context, "vendor_request_submitted")

    fun vendorRequestSubmissionFailed(context: Context) = log(context, "vendor_request_submission_failed")

    private fun log(context: Context, eventName: String, params: Bundle? = null) {
        FirebaseAnalytics.getInstance(context.applicationContext).logEvent(eventName, params)
    }
}
