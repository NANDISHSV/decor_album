package com.nandi.srctenthouse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.nandi.srctenthouse.data.LocalImageStore
import com.nandi.srctenthouse.ads.NativeAdvancedAdCard
import com.nandi.srctenthouse.ads.rememberNativeAdState
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import kotlinx.coroutines.launch
import java.io.File

private val DownloadTileSurface = Color(0xFF20202C)
private const val SAVED_PHOTOS_PER_AD = 6

private sealed interface SavedGridEntry {
    val key: String
    data class PhotoEntry(val file: File, val photoNumber: Int) : SavedGridEntry {
        override val key: String = "saved:${file.absolutePath}"
    }
    data class AdEntry(override val key: String) : SavedGridEntry
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun DownloadsScreen(
    onBrowseClick: () -> Unit,
    onImageClick: (File) -> Unit,
    adsEnabled: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<File>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val savedFiles = files.orEmpty()
    val gridEntries = remember(savedFiles, adsEnabled) {
        buildList {
            savedFiles.forEachIndexed { index, file ->
                val position = index + 1
                add(SavedGridEntry.PhotoEntry(file, position))
                if (adsEnabled && position % SAVED_PHOTOS_PER_AD == 0) {
                    add(SavedGridEntry.AdEntry("saved-native-ad:$position"))
                }
            }
        }
    }
    val nearbyAdKeys by remember(gridEntries, adsEnabled) {
        derivedStateOf {
            if (!adsEnabled) emptyList() else {
                val visible = gridState.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull()?.index ?: 0
                val last = visible.lastOrNull()?.index ?: first
                val slots = gridEntries.withIndex().filter { it.value is SavedGridEntry.AdEntry }
                val previous = slots.lastOrNull { it.index < first }
                val next = slots.firstOrNull { it.index > last }
                slots.filter { it.index in first..last || it == previous || it == next }
                    .map { it.value.key }
            }
        }
    }
    val nativeAdStates = nearbyAdKeys.associateWith { adKey ->
        key(adKey) { rememberNativeAdState(adKey) }
    }

    val refreshFiles = rememberUpdatedState {
        if (!isRefreshing) {
            isRefreshing = true
            scope.launch {
                try {
                    files = LocalImageStore.listDownloadedImages(context)
                    loadFailed = false
                } catch (e: Exception) {
                    Log.e("DownloadsScreen", "Failed to load saved photos", e)
                    loadFailed = true
                } finally {
                    isRefreshing = false
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshFiles.value()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(modifier = Modifier.fillMaxSize().background(InkBackground)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Saved",
                color = IvoryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp
            )
            files?.takeIf { it.isNotEmpty() }?.let { savedFiles ->
                Text(
                    text = "${savedFiles.size} ${if (savedFiles.size == 1) "image" else "images"}",
                    color = MutedGoldBeige,
                    fontSize = 13.sp
                )
            }
        }

        when {
            files == null && loadFailed -> Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Saved photos couldn’t load", color = IvoryText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Check your device storage and try again.", color = MutedGoldBeige, modifier = Modifier.padding(top = 8.dp))
                TextButton(onClick = { refreshFiles.value() }) { Text("Try again", color = MutedGoldBeige) }
            }
            files == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MutedGoldBeige)
            }
            files!!.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Nothing saved yet", color = IvoryText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Tap Save on a photo to keep it here.",
                    color = MutedGoldBeige,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onBrowseClick) {
                    Text("Browse designs", color = MutedGoldBeige)
                }
            }
            else -> PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { refreshFiles.value() },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = gridEntries,
                        key = { _, entry -> entry.key },
                        span = { _, entry ->
                            if (entry is SavedGridEntry.AdEntry) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                        }
                    ) { index, entry ->
                        when (entry) {
                            is SavedGridEntry.AdEntry -> NativeAdvancedAdCard(state = nativeAdStates[entry.key])
                            is SavedGridEntry.PhotoEntry -> {
                                val file = entry.file
                                var imageLoaded by remember(file.absolutePath) { mutableStateOf(false) }
                                var imageLoadFailed by remember(file.absolutePath) { mutableStateOf(false) }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.4f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DownloadTileSurface)
                                        .clickable { onImageClick(file) }
                                ) {
                                    AsyncImage(
                                        model = file,
                                        contentDescription = "Saved photo ${entry.photoNumber}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        onSuccess = {
                                            imageLoaded = true
                                            imageLoadFailed = false
                                        },
                                        onError = {
                                            imageLoaded = false
                                            imageLoadFailed = true
                                        }
                                    )
                                    if (!imageLoaded) {
                                        if (imageLoadFailed) {
                                            Box(
                                                Modifier.fillMaxSize().background(DownloadTileSurface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Preview unavailable", color = MutedGoldBeige, fontSize = 11.sp)
                                            }
                                        } else {
                                            Box(
                                                Modifier.fillMaxSize().background(
                                                    Brush.verticalGradient(
                                                        listOf(Color(0xFF302B3A), DownloadTileSurface, Color(0xFF1C1B24))
                                                    )
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
