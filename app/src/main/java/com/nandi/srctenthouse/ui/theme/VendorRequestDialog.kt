package com.nandi.srctenthouse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nandi.srctenthouse.R
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.data.VendorRequestRepository
import com.nandi.srctenthouse.ui.theme.CardPlaceholderSurface
import com.nandi.srctenthouse.ui.theme.ContactDialogBackground
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun VendorRequestDialog(onDismiss: () -> Unit) {
    val repository = remember { VendorRequestRepository() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val focusManager = LocalFocusManager.current
    val contactNameFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    val locationFocus = remember { FocusRequester() }
    val messageFocus = remember { FocusRequester() }

    var businessName by rememberSaveable { mutableStateOf("") }
    var contactName by rememberSaveable { mutableStateOf("") }
    var phoneNumber by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var submitting by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var showValidationErrors by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirmation by rememberSaveable { mutableStateOf(false) }

    val hasDraft = businessName.isNotBlank() || contactName.isNotBlank() ||
        phoneNumber.isNotBlank() || location.isNotBlank() || message.isNotBlank()
    val requestDismiss = {
        if (!submitting) {
            if (!submitted && hasDraft) showDiscardConfirmation = true else onDismiss()
        }
    }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = IvoryText,
        unfocusedTextColor = IvoryText,
        focusedContainerColor = CardPlaceholderSurface,
        unfocusedContainerColor = CardPlaceholderSurface,
        disabledTextColor = MutedGoldBeige,
        focusedBorderColor = MarigoldGold.copy(alpha = 0.75f),
        unfocusedBorderColor = MutedGoldBeige.copy(alpha = 0.45f),
        focusedLabelColor = MarigoldGold,
        unfocusedLabelColor = MutedGoldBeige,
        cursorColor = MarigoldGold,
        errorBorderColor = androidx.compose.ui.graphics.Color(0xFFE57373),
        errorLabelColor = androidx.compose.ui.graphics.Color(0xFFE57373)
    )
    val nextOptions = KeyboardOptions(imeAction = ImeAction.Next)
    val maxDialogHeight = (configuration.screenHeightDp.dp * 0.65f).coerceAtMost(560.dp)

    AlertDialog(
        onDismissRequest = requestDismiss,
        title = {
            Text(
                text = stringResource(if (submitted) R.string.vendor_request_received else R.string.vendor_request_title),
                color = IvoryText
            )
        },
        text = {
            if (submitted) {
                Text(stringResource(R.string.vendor_request_thanks), color = IvoryText)
            } else {
                Column(
                    modifier = Modifier.heightIn(max = maxDialogHeight).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.vendor_request_intro), color = MutedGoldBeige)
                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it; error = null },
                        label = { Text(stringResource(R.string.vendor_request_business_name)) },
                        singleLine = true,
                        enabled = !submitting,
                        isError = showValidationErrors && businessName.isBlank(),
                        keyboardOptions = nextOptions,
                        keyboardActions = KeyboardActions(onNext = { contactNameFocus.requestFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = contactName,
                        onValueChange = { contactName = it; error = null },
                        label = { Text(stringResource(R.string.vendor_request_contact_name)) },
                        singleLine = true,
                        enabled = !submitting,
                        isError = showValidationErrors && contactName.isBlank(),
                        keyboardOptions = nextOptions,
                        keyboardActions = KeyboardActions(onNext = { phoneFocus.requestFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(contactNameFocus),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = phoneNumber,
                        onValueChange = { value ->
                            phoneNumber = value.filter { c -> c.isDigit() || c == '+' || c == ' ' || c == '-' }
                            error = null
                        },
                        label = { Text(stringResource(R.string.vendor_request_phone)) },
                        singleLine = true,
                        enabled = !submitting,
                        isError = showValidationErrors && phoneNumber.isBlank(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { locationFocus.requestFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(phoneFocus),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text(stringResource(R.string.vendor_request_location)) },
                        singleLine = true,
                        enabled = !submitting,
                        keyboardOptions = nextOptions,
                        keyboardActions = KeyboardActions(onNext = { messageFocus.requestFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(locationFocus),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text(stringResource(R.string.vendor_request_work_message)) },
                        enabled = !submitting,
                        minLines = 2,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(messageFocus),
                        colors = fieldColors
                    )
                    error?.let {
                        Text(it, color = androidx.compose.ui.graphics.Color(0xFFE57373))
                    }
                }
            }
        },
        confirmButton = {
            if (submitted) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)
                ) { Text(stringResource(R.string.vendor_request_done)) }
            } else {
                Button(
                    enabled = !submitting,
                    colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground),
                    onClick = {
                        val cleanBusinessName = businessName.trim()
                        val cleanContactName = contactName.trim()
                        val cleanPhoneNumber = phoneNumber.trim()
                        val cleanLocation = location.trim()
                        val cleanMessage = message.trim()
                        if (cleanBusinessName.isBlank() || cleanContactName.isBlank() || cleanPhoneNumber.isBlank()) {
                            showValidationErrors = true
                            error = context.getString(R.string.vendor_request_validation)
                            return@Button
                        }
                        showValidationErrors = false
                        submitting = true
                        error = null
                        scope.launch {
                            try {
                                repository.submit(
                                    cleanBusinessName,
                                    cleanContactName,
                                    cleanPhoneNumber,
                                    cleanLocation,
                                    cleanMessage
                                )
                                AnalyticsTracker.vendorRequestSubmitted(context)
                                submitted = true
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                AnalyticsTracker.vendorRequestSubmissionFailed(context)
                                error = context.getString(R.string.vendor_request_send_failed)
                            } finally {
                                submitting = false
                            }
                        }
                    }
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 8.dp),
                            color = InkBackground,
                            strokeWidth = 2.dp
                        )
                    }
                    Text(stringResource(if (submitting) R.string.vendor_request_sending else R.string.vendor_request_send))
                }
            }
        },
        dismissButton = {
            if (!submitted) {
                TextButton(enabled = !submitting, onClick = requestDismiss) {
                    Text(stringResource(R.string.vendor_request_cancel), color = MarigoldGold)
                }
            }
        },
        containerColor = ContactDialogBackground,
        titleContentColor = IvoryText,
        textContentColor = IvoryText
    )

    if (showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirmation = false },
            title = { Text(stringResource(R.string.vendor_request_discard_title), color = IvoryText) },
            text = { Text(stringResource(R.string.vendor_request_discard_message), color = IvoryText) },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.vendor_request_discard), color = MarigoldGold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirmation = false }) {
                    Text(stringResource(R.string.vendor_request_keep_editing), color = MutedGoldBeige)
                }
            },
            containerColor = ContactDialogBackground,
            titleContentColor = IvoryText,
            textContentColor = IvoryText
        )
    }
}
