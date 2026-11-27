package com.nandi.srctenthouse.data

import android.os.SystemClock
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

data class AppUpdateConfig(
    val minVersionCode: Long = 0,
    val message: String = "A new version is available. Please update to continue.",
    val latestVersionCode: Long = 0,
    val softMessage: String = "A new version is available."
)

class AppConfigRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val clock: () -> Long = SystemClock::elapsedRealtime
) {
    private val cacheMutex = Mutex()
    private var cachedConfig: AppUpdateConfig? = null
    private var cachedAtMillis: Long = 0L

    suspend fun getUpdateConfig(): AppUpdateConfig? = cacheMutex.withLock {
        val staleConfig = cachedConfig
        cachedConfig?.takeIf { clock() - cachedAtMillis < CACHE_TTL_MILLIS }?.let { return@withLock it }
        try {
            val doc = withTimeoutOrNull(FETCH_TIMEOUT_MILLIS) {
                db.collection(COLLECTION_NAME).document(DOCUMENT_ID).get().await()
            }
            if (doc == null) {
                Log.w(TAG, "Timed out fetching app update config")
                return@withLock staleConfig
            }
            if (!doc.exists()) {
                cachedConfig = null
                cachedAtMillis = 0L
                return@withLock null
            }
            val defaults = AppUpdateConfig()
            AppUpdateConfig(
                minVersionCode = doc.getLong("minVersionCode") ?: defaults.minVersionCode,
                message = doc.getString("message")
                    ?: defaults.message,
                latestVersionCode = doc.getLong("latestVersionCode") ?: defaults.latestVersionCode,
                softMessage = doc.getString("softMessage") ?: defaults.softMessage
            ).also {
                cachedConfig = it
                cachedAtMillis = clock()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch app update config", e)
            staleConfig
        }
    }

    private companion object {
        const val COLLECTION_NAME = "config"
        const val DOCUMENT_ID = "app_version"
        const val CACHE_TTL_MILLIS = 2 * 60 * 1000L
        const val FETCH_TIMEOUT_MILLIS = 8 * 1000L
        const val TAG = "AppConfigRepository"
    }
}
