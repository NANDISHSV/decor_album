package com.nandi.srctenthouse.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Privacy policy") },
        text = {
            AndroidView(
                modifier = Modifier.fillMaxWidth().heightIn(min = 440.dp, max = 620.dp),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = false
                        settings.domStorageEnabled = false
                        webViewClient = WebViewClient()
                        loadUrl("file:///android_asset/privacy_policy.html")
                    }
                },
                update = { webView ->
                    if (webView.url == null) webView.loadUrl("file:///android_asset/privacy_policy.html")
                }
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
