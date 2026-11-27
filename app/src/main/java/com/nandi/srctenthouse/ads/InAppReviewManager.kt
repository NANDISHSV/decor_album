package com.nandi.srctenthouse.ads

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory

object InAppReviewManager {
    private const val PREFS_NAME = "decor_review_prefs"
    private const val ACTION_COUNT_KEY = "positive_action_count"
    private const val LAST_PROMPT_KEY = "last_review_prompt_timestamp"
    private const val ACTIONS_THRESHOLD = 3
    private const val MIN_DAYS_BETWEEN_PROMPTS = 14L * 24 * 60 * 60 * 1000

    /** Call this whenever a user completes a positive engagement (sharing or downloading a photo). */
    fun onUserAction(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(ACTION_COUNT_KEY, 0) + 1
        val lastPromptTime = prefs.getLong(LAST_PROMPT_KEY, 0L)
        val now = System.currentTimeMillis()

        if (count >= ACTIONS_THRESHOLD && (now - lastPromptTime) > MIN_DAYS_BETWEEN_PROMPTS) {
            prefs.edit()
                .putInt(ACTION_COUNT_KEY, 0)
                .putLong(LAST_PROMPT_KEY, now)
                .apply()

            val manager = ReviewManagerFactory.create(activity)
            val request = manager.requestReviewFlow()
            request.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val reviewInfo = task.result
                    manager.launchReviewFlow(activity, reviewInfo)
                }
            }
        } else {
            prefs.edit().putInt(ACTION_COUNT_KEY, count).apply()
        }
    }
}
