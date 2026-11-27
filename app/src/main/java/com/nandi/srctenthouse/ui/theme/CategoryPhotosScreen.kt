package com.nandi.srctenthouse.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.nandi.srctenthouse.DecorApplication
import com.nandi.srctenthouse.data.NetworkObserver
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.nandi.srctenthouse.data.Photo
import com.nandi.srctenthouse.data.SeenPhotoStore
import com.nandi.srctenthouse.data.RecommendationStore
import com.nandi.srctenthouse.data.SeenPhotoSession
import com.nandi.srctenthouse.data.CategoryPhotoOrderSession
import com.nandi.srctenthouse.ads.NativeAdvancedAdCard
import com.nandi.srctenthouse.ads.rememberNativeAdState
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import com.nandi.srctenthouse.ui.theme.CardPlaceholderSurface

private val CategoryPhotosBackground = InkBackground
private val CategoryPhotosText = IvoryText
private val CategoryPhotosMuted = MutedGoldBeige
private val CategoryPhotosSurface = CardPlaceholderSurface
private val CategoryPhotosGold = MarigoldGold
private const val THUMBNAIL_PAGE_SIZE = 30L
private val YouTubeVideoIdPattern = Regex("^[A-Za-z0-9_-]{11}$")

private fun openYouTubeVideo(context: Context, videoId: String) {
    if (!YouTubeVideoIdPattern.matches(videoId)) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId"))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "YouTube video could not be opened.", Toast.LENGTH_SHORT).show()
    }
}

private sealed interface CategoryGridEntry {
    val key: String
    data class PhotoEntry(val photo: Photo) : CategoryGridEntry { override val key = "photo:${photo.id}" }
    data class AdEntry(override val key: String) : CategoryGridEntry
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun CategoryPhotosScreen(
    eventId: String,
    vendorId: String? = null,
    adsEnabled: Boolean = false,
    onPhotoClick: (Photo) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    val seenPhotoStore = remember(context) { SeenPhotoStore(context) }
    val recommendations = remember(context) { RecommendationStore(context) }
    val gridState = rememberLazyGridState()
    val prefetchScope = rememberCoroutineScope()
    val imageLoader = context.imageLoader
    var categoryName by remember(eventId) { mutableStateOf("") }
    var youtubeVideoId by remember(eventId) { mutableStateOf("") }
    var youtubeVideoTitle by remember(eventId) { mutableStateOf("") }
    val sessionSeenImageKeys = remember(eventId, vendorId) { seenPhotoStore.getSeenImageKeys() }
    var hasLoadedThisVisit by rememberSaveable(eventId, vendorId) { mutableStateOf(false) }
    var photos by remember(eventId, vendorId) { mutableStateOf<List<Photo>>(emptyList()) }
    var prioritizedPhotos by remember(eventId, vendorId) { mutableStateOf<List<Photo>>(emptyList()) }
    var lastDocument by remember(eventId, vendorId) { mutableStateOf<DocumentSnapshot?>(null) }
    var allowedImageUrls by remember(eventId, vendorId) {
        mutableStateOf<Set<String>?>(if (vendorId == null) null else emptySet())
    }
    var hasMore by remember(eventId, vendorId) { mutableStateOf(true) }
    var loading by remember(eventId, vendorId) { mutableStateOf(true) }
    var isRefreshing by remember(eventId, vendorId) { mutableStateOf(false) }
    var loadingMore by remember(eventId, vendorId) { mutableStateOf(false) }
    var loadFailed by remember(eventId, vendorId) { mutableStateOf(false) }
    var refreshLoadFailed by remember(eventId, vendorId) { mutableStateOf(false) }
    var retryKey by remember(eventId, vendorId) { mutableStateOf(0) }
    var paginationRetryKey by remember(eventId, vendorId) { mutableIntStateOf(0) }
    var nextThumbnailPrefetchStart by remember(eventId, vendorId) { mutableIntStateOf(-1) }
    val prefetchedThumbnailIds = remember(eventId, vendorId) { mutableStateSetOf<String>() }
    val prefetchingThumbnailIds = remember(eventId, vendorId) { mutableStateSetOf<String>() }
    var imageNetworkOnline by remember { mutableStateOf<Boolean?>(null) }
    var refreshSeenImageKeys by remember(eventId, vendorId) { mutableStateOf<Set<String>?>(null) }
    var savedGridIndex by rememberSaveable(eventId, vendorId) { mutableIntStateOf(0) }
    var savedGridOffset by rememberSaveable(eventId, vendorId) { mutableIntStateOf(0) }
    var shouldRestoreGridPosition by remember(eventId, vendorId) {
        mutableStateOf(savedGridIndex > 0 || savedGridOffset > 0)
    }
    val gridEntries = remember(prioritizedPhotos, eventId, vendorId) {
        buildList {
            prioritizedPhotos.forEachIndexed { index, photo ->
                add(CategoryGridEntry.PhotoEntry(photo))
                val position = index + 1
                if (position % 8 == 0 || (index == prioritizedPhotos.lastIndex && position < 8)) {
                    add(CategoryGridEntry.AdEntry("native-ad:$eventId:${vendorId.orEmpty()}:$position"))
                }
            }
        }
    }

    // Own ads outside lazy rows: load the next slot ahead of scrolling and retain
    // the previous slot. Distant slots are disposed, keeping memory usage bounded.
    val nearbyAdKeys by remember(gridEntries, adsEnabled) {
        derivedStateOf {
            if (!adsEnabled) emptyList() else {
                val visible = gridState.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull()?.index ?: savedGridIndex
                val last = visible.lastOrNull()?.index ?: first
                val slots = gridEntries.withIndex().filter { it.value is CategoryGridEntry.AdEntry }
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

    LaunchedEffect(gridState, shouldRestoreGridPosition) {
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (!shouldRestoreGridPosition) {
                savedGridIndex = index
                savedGridOffset = offset
            }
        }
    }

    LaunchedEffect(context) {
        NetworkObserver.isOnlineFlow(context).collect { imageNetworkOnline = it }
    }

    LaunchedEffect(gridState, gridEntries, prioritizedPhotos, imageNetworkOnline) {
        snapshotFlow {
            val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (lastVisibleIndex < 0) -1 else
                gridEntries.take(lastVisibleIndex + 1).count { it is CategoryGridEntry.PhotoEntry } - 1
        }.collect { visiblePhotoIndex ->
            if (visiblePhotoIndex < 0 || imageNetworkOnline == false) return@collect
            if (nextThumbnailPrefetchStart < 0) {
                nextThumbnailPrefetchStart = visiblePhotoIndex + 1
            }
            if (visiblePhotoIndex < nextThumbnailPrefetchStart) return@collect

            val batchStart = nextThumbnailPrefetchStart
            val batch = prioritizedPhotos.drop(batchStart).take(8)
            if (batch.isEmpty()) return@collect
            nextThumbnailPrefetchStart = batchStart + batch.size

            batch.forEach { photo ->
                if (photo.id in prefetchedThumbnailIds || !prefetchingThumbnailIds.add(photo.id)) return@forEach
                prefetchScope.launch {
                    try {
                        val result = imageLoader.execute(
                            ImageRequest.Builder(context)
                                .data(photo.thumbnailUrl.ifBlank { photo.imageUrl })
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                        )
                        if (result is SuccessResult) prefetchedThumbnailIds.add(photo.id)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    } finally {
                        prefetchingThumbnailIds.remove(photo.id)
                    }
                }
            }
        }
    }

    LaunchedEffect(eventId) {
        val category = try {
            repository.getCategory(eventId)
        } catch (_: Exception) {
            null
        }
        categoryName = category?.name.orEmpty()
        youtubeVideoId = category?.youtubeVideoId.orEmpty()
        youtubeVideoTitle = category?.youtubeVideoTitle.orEmpty()
    }

    LaunchedEffect(eventId, vendorId, retryKey) {
        nextThumbnailPrefetchStart = -1
        val refreshing = isRefreshing
        val previousLastDocument = lastDocument
        val previousHasMore = hasMore
        if (!refreshing) {
            photos = emptyList()
            prioritizedPhotos = emptyList()
            loading = true
        }
        lastDocument = null
        hasMore = true
        loadFailed = false
        refreshLoadFailed = false
        try {
            var vendorPhotosUnavailable = false
            allowedImageUrls = if (vendorId == null) null else try {
                repository.getPhotoUrls(vendorId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                vendorPhotosUnavailable = true
                emptySet()
            }
            val page = repository.getPhotosPage(
                eventId = eventId,
                pageSize = THUMBNAIL_PAGE_SIZE,
                allowedImageUrls = allowedImageUrls,
                orderDirection = Query.Direction.DESCENDING
            )
            val seenKeysForOrdering = if (refreshing) {
                refreshSeenImageKeys ?: seenPhotoStore.getSeenImageKeys()
            } else {
                sessionSeenImageKeys
            }
            val cachedOrder = if (refreshing || !hasLoadedThisVisit) null else CategoryPhotoOrderSession.get(eventId, vendorId)
            if (refreshing || !hasLoadedThisVisit) {
                recommendations.startNewVisit()
                CategoryPhotoOrderSession.set(eventId, vendorId, emptyList())
            }
            val orderedPhotos = if (!cachedOrder.isNullOrEmpty()) {
                val photosById = page.photos.associateBy { it.id }
                cachedOrder.mapNotNull(photosById::get) + page.photos.filter { it.id !in cachedOrder }
            } else {
                recommendations.rank(page.photos, seenPhotoStore, seenKeysForOrdering)
            }
            // Queue the scroll for the same remeasure that applies the reordered list.
            // scrollToItem(0) after the state update can lose to LazyGrid's stable-key
            // anchoring, which otherwise keeps the newly moved seen photo in view.
            if (refreshing) gridState.requestScrollToItem(0)
            photos = page.photos
            prioritizedPhotos = orderedPhotos
            hasLoadedThisVisit = true
            CategoryPhotoOrderSession.set(
                eventId,
                vendorId,
                orderedPhotos.map { it.id } + cachedOrder.orEmpty().filter { cachedId ->
                    orderedPhotos.none { it.id == cachedId }
                }
            )
            lastDocument = page.lastDocument
            hasMore = page.photos.isNotEmpty() && !page.isLastPage
            loadFailed = vendorPhotosUnavailable || (page.photos.isEmpty() && !page.isLastPage)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
            if (refreshing) {
                refreshLoadFailed = true
                lastDocument = previousLastDocument
                hasMore = previousHasMore
            } else {
                hasMore = false
            }
        } finally {
            loading = false
            isRefreshing = false
            refreshSeenImageKeys = null
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            photos.isNotEmpty() && lastVisibleIndex >= photos.size - 6
        }
    }

    LaunchedEffect(nearEnd, photos.size, hasMore, eventId, paginationRetryKey, isRefreshing) {
        if (!nearEnd || !hasMore || loadingMore || loading || isRefreshing || loadFailed) return@LaunchedEffect
        loadingMore = true
        loadFailed = false
        try {
            val page = repository.getPhotosPage(
                eventId = eventId,
                pageSize = THUMBNAIL_PAGE_SIZE,
                lastVisible = lastDocument,
                allowedImageUrls = allowedImageUrls,
                orderDirection = Query.Direction.DESCENDING
            )
            if (page.photos.isNotEmpty()) {
                val cachedOrder = CategoryPhotoOrderSession.get(eventId, vendorId).orEmpty()
                val cachedPositions = cachedOrder.withIndex().associate { it.value to it.index }
                val appendedPhotos = recommendations.rank(page.photos, seenPhotoStore, sessionSeenImageKeys)
                    .sortedBy { cachedPositions[it.id] ?: Int.MAX_VALUE }
                photos = photos + page.photos
                prioritizedPhotos = prioritizedPhotos + appendedPhotos
                CategoryPhotoOrderSession.set(eventId, vendorId, prioritizedPhotos.map { it.id })
                lastDocument = page.lastDocument
                hasMore = !page.isLastPage
            } else {
                hasMore = false
                loadFailed = !page.isLastPage
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            loadingMore = false
        }
    }

    LaunchedEffect(
        prioritizedPhotos.size,
        loading,
        loadingMore,
        hasMore,
        shouldRestoreGridPosition,
        savedGridIndex,
        savedGridOffset
    ) {
        if (!shouldRestoreGridPosition || loading || loadingMore || prioritizedPhotos.isEmpty()) return@LaunchedEffect

        when {
            savedGridIndex < prioritizedPhotos.size -> {
                gridState.scrollToItem(savedGridIndex, savedGridOffset)
                shouldRestoreGridPosition = false
            }
            hasMore -> gridState.scrollToItem(prioritizedPhotos.lastIndex)
            else -> {
                gridState.scrollToItem(prioritizedPhotos.lastIndex)
                shouldRestoreGridPosition = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(CategoryPhotosBackground)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = categoryName.ifBlank { "Photos" },
                    color = CategoryPhotosText,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                vendorId?.let { VendorContactCardAction(it) }
            }
            if (YouTubeVideoIdPattern.matches(youtubeVideoId)) {
                TextButton(
                    onClick = { openYouTubeVideo(context, youtubeVideoId) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                    Text(
                        text = youtubeVideoTitle.ifBlank { stringResource(com.nandi.srctenthouse.R.string.watch_video) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        when {
            loading -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                userScrollEnabled = false
            ) {
                items(6, key = { "photo-skeleton-$it" }) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.78f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(CategoryPhotosSurface)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(Modifier.fillMaxWidth(0.62f).height(10.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.09f)))
                        Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.34f).height(7.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f)))
                    }
                }
            }
            photos.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Text(
                        if (loadFailed) "Photos couldn’t load" else "Nothing here yet",
                        color = CategoryPhotosText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (loadFailed) "Check your connection and try again." else "New moments will appear here when added.",
                        color = CategoryPhotosMuted,
                        fontSize = 13.sp
                    )
                    if (loadFailed) {
                        Button(
                            onClick = {
                                if (refreshLoadFailed) {
                                    isRefreshing = true
                                    retryKey++
                                } else {
                                    loadFailed = false
                                    paginationRetryKey++
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CategoryPhotosGold,
                                contentColor = CategoryPhotosBackground
                            )
                        ) { Text("Try again") }
                    }
                }
            }
            else -> PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    if (!isRefreshing && !loading) {
                        shouldRestoreGridPosition = false
                        savedGridIndex = 0
                        savedGridOffset = 0
                        refreshSeenImageKeys = seenPhotoStore.getSeenImageKeys()
                        isRefreshing = true
                        retryKey++
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                itemsIndexed(
                    gridEntries,
                    key = { _, entry -> entry.key },
                    span = { _, entry ->
                        if (entry is CategoryGridEntry.AdEntry) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                    }
                ) { _, entry ->
                    when (entry) {
                        is CategoryGridEntry.AdEntry -> if (adsEnabled) {
                            NativeAdvancedAdCard(state = nativeAdStates[entry.key])
                        }
                        is CategoryGridEntry.PhotoEntry -> {
                    val photo = entry.photo
                    var imageLoaded by remember(photo.id, photo.thumbnailUrl, photo.imageUrl) { mutableStateOf(false) }
                    var imageLoadFailed by remember(photo.id, photo.thumbnailUrl, photo.imageUrl) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.78f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(CategoryPhotosSurface)
                            .clickable {
                                savedGridIndex = gridState.firstVisibleItemIndex
                                savedGridOffset = gridState.firstVisibleItemScrollOffset
                                seenPhotoStore.markSeen(photo.imageUrl, photo.id)
                                onPhotoClick(photo)
                            }
                    ) {
                        AsyncImage(
                            model = photo.thumbnailUrl.ifBlank { photo.imageUrl },
                            contentDescription = null,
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
                                Box(Modifier.fillMaxSize().background(CategoryPhotosSurface), contentAlignment = Alignment.Center) {
                                    Text("Preview unavailable", color = CategoryPhotosMuted, fontSize = 11.sp)
                                }
                            } else {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF302B3A), CategoryPhotosSurface, Color(0xFF1C1B24))
                                        )
                                    )
                                )
                            }
                        }
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.16f),
                                        0.42f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.72f)
                                    )
                                )
                            )
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(9.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.42f))
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "${photo.displayNumber.toString().padStart(2, '0')}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 0.5.sp
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 11.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = photo.caption.ifBlank { "PHOTO ${photo.displayNumber}" },
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 2
                            )
                        }
                    }
                        }
                    }
                }
                if (loadingMore) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color(0xFFD4A24E))
                        }
                    }
                }
                if (loadFailed && photos.isNotEmpty()) {
                    item(key = "retry") {
                        Button(
                            onClick = { retryKey++ },
                            modifier = Modifier.padding(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CategoryPhotosSurface,
                                contentColor = CategoryPhotosGold
                            )
                        ) {
                            Text(
                                if (refreshLoadFailed) "Couldn't refresh photos — tap to retry"
                                else "Couldn’t load more — tap to retry",
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                }
            }
        }
    }
}

