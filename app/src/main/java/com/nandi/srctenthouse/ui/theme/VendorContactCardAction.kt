package com.nandi.srctenthouse.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContactPage
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.DecorApplication
import com.nandi.srctenthouse.data.EventCategory
import com.nandi.srctenthouse.ui.theme.ContactDialogBackground
import com.nandi.srctenthouse.ui.theme.ContactDirectionsSurface
import com.nandi.srctenthouse.ui.theme.ContactGold
import com.nandi.srctenthouse.ui.theme.ContactInk
import com.nandi.srctenthouse.ui.theme.ContactMuted
import com.nandi.srctenthouse.ui.theme.IvoryText

@Composable
fun VendorContactCardAction(vendorId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    var vendor by remember(vendorId) { mutableStateOf<EventCategory?>(null) }
    var vendorLoading by remember(vendorId) { mutableStateOf(true) }
    var vendorLoadFailed by remember(vendorId) { mutableStateOf(false) }
    var retryKey by remember(vendorId) { mutableIntStateOf(0) }
    var showCard by remember(vendorId) { mutableStateOf(false) }

    LaunchedEffect(vendorId, retryKey) {
        vendorLoading = true
        vendorLoadFailed = false
        try {
            vendor = repository.getVendor(vendorId)
            vendorLoadFailed = vendor == null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            vendorLoadFailed = true
        } finally {
            vendorLoading = false
        }
    }

    Button(
        onClick = { showCard = true },
        enabled = !vendorLoading,
        modifier = modifier.clip(RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = ContactInk.copy(alpha = 0.78f),
            contentColor = IvoryText,
            disabledContainerColor = ContactInk.copy(alpha = 0.58f),
            disabledContentColor = IvoryText.copy(alpha = 0.75f)
        )
    ) {
        if (vendorLoading) {
            CircularProgressIndicator(
                modifier = Modifier.padding(end = 8.dp),
                color = ContactGold,
                strokeWidth = 2.dp
            )
        } else {
            Icon(Icons.Default.ContactPage, contentDescription = null, tint = ContactGold)
        }
        Text(if (vendorLoading) "Loading contact…" else "View contact card", fontSize = 12.sp, maxLines = 1)
    }

    if (showCard) {
        val currentVendor = vendor
        AlertDialog(
            onDismissRequest = { showCard = false },
            title = {
                Text(
                    if (vendorLoading || currentVendor == null) "Vendor contact" else currentVendor.name,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when {
                        vendorLoading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = ContactGold, strokeWidth = 2.dp)
                                Text("Loading vendor details…", modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                        vendorLoadFailed -> {
                            Text("Vendor contact details couldn’t be loaded. Check your connection and try again.")
                            Button(
                                onClick = { retryKey++ },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ContactGold,
                                    contentColor = ContactInk
                                )
                            ) { Text("Try again") }
                        }
                        currentVendor != null -> {
                            val phone = currentVendor.phoneNumber.trim()
                            val address = currentVendor.locationName.trim()
                            if (phone.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Phone / WhatsApp", color = ContactMuted, fontSize = 13.sp)
                                    Text(phone, color = IvoryText)
                                }
                            } else {
                                Text("Phone / WhatsApp details haven’t been added yet.", color = ContactMuted)
                            }
                            if (address.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Address", color = ContactMuted, fontSize = 13.sp)
                                    Text(address, color = IvoryText)
                                }
                            } else {
                                Text("Address hasn’t been added yet.", color = ContactMuted)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (phone.isNotEmpty()) {
                                    OutlinedButton(onClick = {
                                        AnalyticsTracker.vendorContactTapped(context, vendorId, currentVendor.name, "call")
                                        launchContactIntent(
                                            context,
                                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")),
                                            "Couldn’t open the phone app."
                                        )
                                    }) {
                                        Icon(Icons.Default.Phone, contentDescription = null, tint = ContactGold)
                                        Text("Call")
                                    }
                                    OutlinedButton(onClick = {
                                        val digits = normalizeWhatsAppNumber(phone)
                                        if (digits == null) {
                                            Toast.makeText(context, "Add the vendor’s number with its country code to use WhatsApp.", Toast.LENGTH_SHORT).show()
                                        } else {
                                            AnalyticsTracker.vendorContactTapped(context, vendorId, currentVendor.name, "whatsapp")
                                            launchContactIntent(
                                                context,
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")),
                                                "Couldn’t open WhatsApp."
                                            )
                                        }
                                    }) { Text("WhatsApp") }
                                }
                            }

                            if (address.isNotEmpty() || (currentVendor.latitude != null && currentVendor.longitude != null)) {
                                Surface(
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                                    color = ContactDirectionsSurface
                                ) {
                                    TextButton(onClick = {
                                        AnalyticsTracker.vendorContactTapped(context, vendorId, currentVendor.name, "directions")
                                        val uri = if (currentVendor.latitude != null && currentVendor.longitude != null) {
                                            Uri.parse("geo:${currentVendor.latitude},${currentVendor.longitude}?q=${currentVendor.latitude},${currentVendor.longitude}(${Uri.encode(currentVendor.name)})")
                                        } else Uri.parse("geo:0,0?q=${Uri.encode(address)}")
                                        launchContactIntent(
                                            context,
                                            Intent(Intent.ACTION_VIEW, uri),
                                            "Couldn’t open a maps app."
                                        )
                                    }) {
                                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = ContactGold)
                                        Text("Open directions", color = ContactInk)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCard = false }) { Text("Close", color = ContactGold) } },
            containerColor = ContactDialogBackground,
            titleContentColor = IvoryText,
            textContentColor = IvoryText
        )
    }
}

private fun launchContactIntent(context: android.content.Context, intent: Intent, failureMessage: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        Toast.makeText(context, failureMessage, Toast.LENGTH_SHORT).show()
    }
}

private fun normalizeWhatsAppNumber(phone: String): String? {
    val trimmed = phone.trim()
    val digits = trimmed.filter(Char::isDigit)
    val hasExplicitCountryCode = trimmed.startsWith('+') || trimmed.startsWith("00")
    return digits.takeIf { hasExplicitCountryCode && it.length in 8..15 }
}
