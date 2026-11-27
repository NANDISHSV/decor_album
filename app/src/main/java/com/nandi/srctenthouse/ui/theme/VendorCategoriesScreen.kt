package com.nandi.srctenthouse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nandi.srctenthouse.DecorApplication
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

@Composable
fun VendorCategoriesScreen(
    vendorId: String,
    onCategoryClick: (EventCategory) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    var vendor by remember(vendorId) { mutableStateOf<EventCategory?>(null) }
    var categories by remember(vendorId) { mutableStateOf<List<EventCategory>>(emptyList()) }
    var loading by remember(vendorId) { mutableStateOf(true) }
    var failed by remember(vendorId) { mutableStateOf(false) }
    var hasLoadedSuccessfully by remember(vendorId) { mutableStateOf(false) }
    var retryKey by remember(vendorId) { mutableStateOf(0) }

    LaunchedEffect(vendorId, retryKey) {
        if (!hasLoadedSuccessfully) {
            loading = true
            failed = false
        }
        try {
            repository.getCategoriesFlow().collectLatest { all ->
                try {
                    val latestVendor = all.firstOrNull { it.id == vendorId }
                    val latestCategories = if (latestVendor?.showOnApp == true) {
                        repository.getCategoriesForVendor(
                            vendorId = vendorId,
                            categories = all.filterNot { it.isVendor }
                        )
                    } else {
                        emptyList()
                    }
                    vendor = latestVendor
                    categories = latestCategories
                    hasLoadedSuccessfully = true
                    failed = false
                    loading = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the last successfully displayed vendor and categories.
                    if (!hasLoadedSuccessfully) {
                        failed = true
                        loading = false
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!hasLoadedSuccessfully) {
                failed = true
                loading = false
            }
        }
    }

    ColumnWithVendorHeader(vendor?.name ?: "Vendor", vendorId) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MarigoldGold)
            }
            failed -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "Couldn't load this vendor's categories. Check your connection and try again.",
                        color = MutedGoldBeige
                    )
                    Button(
                        onClick = { retryKey++ },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MarigoldGold,
                            contentColor = InkBackground
                        )
                    ) {
                        Text("Try again")
                    }
                }
            }
            vendor == null || vendor?.showOnApp == false -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("This vendor isn’t currently available.", color = MutedGoldBeige)
            }
            categories.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No categories with photos for this vendor yet", color = MutedGoldBeige)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(categories, key = { it.id }) { category ->
                    TileEventCard(category) { onCategoryClick(category) }
                }
            }
        }
    }
}

@Composable
private fun ColumnWithVendorHeader(
    title: String,
    vendorId: String,
    content: @Composable () -> Unit
) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxSize().background(InkBackground)
    ) {
        // MainActivity's Scaffold passes system-bar insets through NavHost innerPadding.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = IvoryText,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                modifier = Modifier.weight(1f)
            )
            VendorContactCardAction(vendorId)
        }
        content()
    }
}
