package com.nandi.srctenthouse.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.RemoteMessage
import com.nandi.srctenthouse.MainActivity
import com.nandi.srctenthouse.R
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val NOTIFICATION_IMAGE_TIMEOUT_MS = 4_000L

class DecorMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // The token can rotate while the app is not open; rejoin its shared notification topic.
        try {
            FirebaseMessaging.getInstance().subscribeToTopic("all_users")
                .addOnFailureListener { error ->
                    Log.w("DecorMessagingService", "Could not resubscribe refreshed token to all_users", error)
                }
        } catch (error: Exception) {
            Log.w("DecorMessagingService", "Could not start topic resubscription", error)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: "Decor Album"
        val body = message.notification?.body ?: ""
        val imageUrl = message.notification?.imageUrl?.toString()
        showNotification(title, body, imageUrl, message.data)
    }

    private fun showNotification(title: String, body: String, imageUrl: String?, data: Map<String, String>) {
        val channelId = "decor_album_updates"
        val notificationManager = getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Decor Album Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data["notification_destination"]?.let { putExtra("notification_destination", it) }
            data["event_id"]?.let { putExtra("event_id", it) }
            data["target_order"]?.let { putExtra("target_order", it) }
        }
        val pendingIntent = PendingIntent.getActivity(
            this, System.currentTimeMillis().toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val image = imageUrl?.let(::downloadImage)
        if (image != null) {
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(image)
                    .setBigContentTitle(title)
                    .setSummaryText(body)
                    .bigLargeIcon(null as Bitmap?)
            )
        }

        notificationManager.notify(System.currentTimeMillis().toInt(), builder.build())
    }

    private fun downloadImage(imageUrl: String): Bitmap? {
        return try {
            runBlocking(Dispatchers.IO) {
                val request = ImageRequest.Builder(this@DecorMessagingService)
                    .data(imageUrl)
                    .size(1024, 1024)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                // Keep a slow image server from delaying the text-only notification indefinitely.
                val result = withTimeout(NOTIFICATION_IMAGE_TIMEOUT_MS) {
                    imageLoader.execute(request)
                }
                (result.drawable as? BitmapDrawable)?.bitmap
            }
        } catch (error: Exception) {
            Log.w("DecorMessagingService", "Could not download notification image", error)
            null
        }
    }
}
