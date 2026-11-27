package com.nandi.srctenthouse.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

class VendorRequestRepository {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    suspend fun submit(
        businessName: String,
        contactName: String,
        phoneNumber: String,
        location: String,
        message: String
    ) {
        if (auth.currentUser == null) auth.signInAnonymously().await()
        db.collection("vendorRequests").add(
            mapOf(
                "businessName" to businessName.trim(),
                "contactName" to contactName.trim(),
                "phoneNumber" to phoneNumber.trim(),
                "location" to location.trim(),
                "message" to message.trim(),
                "status" to "pending",
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }
}
