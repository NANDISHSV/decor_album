package com.nandi.srctenthouse.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nandi.srctenthouse.DecorApplication
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nandi.srctenthouse.data.EventCategory
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorListScreen(onVendorClick: (EventCategory) -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    var vendors by remember { mutableStateOf<List<EventCategory>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var hasLoadedOnce by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(retryKey) {
        if (!hasLoadedOnce && !isRefreshing) {
            loading = true
            failed = false
        }
        try {
            repository.getCategoriesFlow().collectLatest { categories ->
                vendors = categories
                    .filter { it.isVendor && it.showOnApp }
                    .sortedBy { it.order }
                hasLoadedOnce = true
                failed = false
                loading = false
                isRefreshing = false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loading = false
            isRefreshing = false
            if (!hasLoadedOnce) {
                failed = true
            } else {
                // Preserve the last working grid if a later refresh fails.
                Toast.makeText(context, "Couldn't refresh vendors. Showing the last loaded list.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(InkBackground)) {
        Text(
            text = "Vendors",
            color = IvoryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)
        )

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MarigoldGold)
            }
            failed -> VendorListMessage(
                title = "Couldn't load vendors",
                message = "Check your connection and try again.",
                retry = { retryKey++ }
            )
            vendors.isEmpty() -> VendorListMessage(
                title = "No vendors yet",
                message = "Vendors will appear here when they are added."
            )
            else -> PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    retryKey++
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(vendors, key = { it.id }) { vendor ->
                        TileEventCard(vendor) { onVendorClick(vendor) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VendorListMessage(title: String, message: String, retry: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = IvoryText, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text(message, modifier = Modifier.padding(top = 8.dp), color = MutedGoldBeige, fontSize = 13.sp)
        if (retry != null) {
            Button(
                onClick = retry,
                modifier = Modifier.padding(top = 16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MarigoldGold,
                    contentColor = InkBackground
                )
            ) { Text("Try again") }
        }
    }
}
