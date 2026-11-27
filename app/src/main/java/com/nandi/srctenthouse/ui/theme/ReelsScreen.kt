package com.nandi.srctenthouse.ui

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Save
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.SubcomposeAsyncImage
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import com.nandi.srctenthouse.BuildConfig
import com.nandi.srctenthouse.DecorApplication
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.ads.InterstitialAdManager
import com.nandi.srctenthouse.ads.InAppReviewManager
import com.nandi.srctenthouse.data.LocalImageStore
import com.nandi.srctenthouse.data.NetworkObserver
import com.nandi.srctenthouse.data.Photo
import com.nandi.srctenthouse.data.SeenPhotoStore
import com.nandi.srctenthouse.data.RecommendationStore
import com.nandi.srctenthouse.data.SeenPhotoSession
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PREFETCH_AHEAD = 2
private const val PAGE_SIZE = 10L
private const val LOAD_MORE_THRESHOLD = 3
private const val SWIPES_PER_AD = 10

private data class ForwardLoadState(
    val currentPage: Int,
    val totalLoaded: Int,
    val isLastPage: Boolean,
    val loadingMore: Boolean,
    val loadFailed: Boolean,
    val hasMoreBefore: Boolean,
    val loadingBefore: Boolean,
    val beforeLoadFailed: Boolean
)

private data class BackwardLoadState(
    val currentPage: Int,
    val hasMoreBefore: Boolean,
    val loadingBefore: Boolean,
    val loadFailed: Boolean
)

private data class AdCheckState(
    val currentPage: Int,
    val isScrollInProgress: Boolean,
    val isRestoringPage: Boolean
)

@Composable
fun ReelsScreen(
    eventId: String,
    targetOrder: Int? = null,
    vendorId: String? = null,
    startWithSelectedPhoto: Boolean = false
) {
    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var lastDocument by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var beforeLastDocument by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var isLastPage by remember { mutableStateOf(false) }
    var hasMoreBefore by remember { mutableStateOf(targetOrder != null) }
    var loadingFirstPage by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadingBefore by remember { mutableStateOf(false) }
    var firstPageLoadFailed by remember { mutableStateOf(false) }
    var vendorPhotoFilterLoadFailed by remember { mutableStateOf(false) }
    var nextPageLoadFailed by remember { mutableStateOf(false) }
    var beforePageLoadFailed by remember { mutableStateOf(false) }
    var retryKey by remember { mutableStateOf(0) }
    var allowedImageUrls by remember(vendorId) {
        mutableStateOf<Set<String>?>(if (vendorId == null) null else emptySet())
    }
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    val seenPhotoStore = remember(context) { SeenPhotoStore(context) }
    val recommendations = remember(context) { RecommendationStore(context) }
    val sessionSeenImageKeys = remember(eventId, targetOrder, vendorId) { seenPhotoStore.getSeenImageKeys() }
    val scope = rememberCoroutineScope()
    var networkOnline by remember { mutableStateOf<Boolean?>(null) }
    var previousNetworkOnline by remember { mutableStateOf<Boolean?>(null) }
    val failedImageIds = remember { mutableStateSetOf<String>() }
    val imageRetryCounts = remember { mutableStateMapOf<String, Int>() }

    LaunchedEffect(context) {
        NetworkObserver.isOnlineFlow(context).collectLatest { networkOnline = it }
    }

    LaunchedEffect(networkOnline) {
        if (networkOnline == true && previousNetworkOnline == false) {
            failedImageIds.toList().forEach { photoId ->
                imageRetryCounts[photoId] = (imageRetryCounts[photoId] ?: 0) + 1
            }
        }
        previousNetworkOnline = networkOnline
    }

    // Serializes all mutations of `photos` so forward-load appends and backward-load
    // prepends can't interleave and corrupt the list during rapid swiping.
    val photosMutex = remember { Mutex() }

    var savedPageIndex by rememberSaveable(eventId, targetOrder, vendorId) { mutableIntStateOf(0) }
    var pendingPageRestore by remember(eventId, targetOrder, vendorId) {
        mutableStateOf<Int?>(savedPageIndex)
    }
    val pagerState = rememberPagerState(pageCount = { photos.size })
    val imageLoader = context.imageLoader
    val prefetchedReelIds = remember(eventId, targetOrder, vendorId) { mutableStateSetOf<String>() }
    val prefetchingReelIds = remember(eventId, targetOrder, vendorId) { mutableStateSetOf<String>() }
    var currentImageScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(pagerState, photos, networkOnline) {
        snapshotFlow { pagerState.currentPage }.collect { currentPage ->
            if (networkOnline == false) return@collect
            photos.drop(currentPage + 1).take(3).forEach { photo ->
                if (photo.id in prefetchedReelIds || !prefetchingReelIds.add(photo.id)) return@forEach
                scope.launch {
                    try {
                        val result = imageLoader.execute(
                            ImageRequest.Builder(context)
                                .data(photo.imageUrl)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                        )
                        if (result is SuccessResult) prefetchedReelIds.add(photo.id)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    } finally {
                        prefetchingReelIds.remove(photo.id)
                    }
                }
            }
        }
    }

    suspend fun appendThumbnailPhotosAndPrioritize(additions: List<Photo>) {
        if (additions.isEmpty()) return
        val visiblePhotoId = photos.getOrNull(pagerState.currentPage)?.id
        photosMutex.withLock {
            // Never reshuffle photos already on screen when another batch arrives.
            val existingIds = photos.map { it.id }.toSet()
            val existingUrls = photos.map { it.imageUrl }.filter { it.isNotBlank() }.toSet()
            val fresh = additions.filter { it.id !in existingIds && it.imageUrl !in existingUrls }
            photos = photos + recommendations.rank(fresh, seenPhotoStore, sessionSeenImageKeys)
        }
        val restoredPage = visiblePhotoId?.let { id -> photos.indexOfFirst { it.id == id } } ?: -1
        if (restoredPage >= 0 && restoredPage != pagerState.currentPage) {
            pagerState.scrollToPage(restoredPage)
        }
    }

    suspend fun loadNextPage() {
        if (isLastPage) return
        val alreadyLoading = photosMutex.withLock {
            if (loadingMore) true else {
                loadingMore = true
                false
            }
        }
        if (alreadyLoading) return

        nextPageLoadFailed = false
        try {
            val page = repository.getPhotosPage(
                eventId,
                PAGE_SIZE,
                lastDocument,
                allowedImageUrls = allowedImageUrls,
                orderDirection = Query.Direction.DESCENDING
            )
            if (BuildConfig.DEBUG) {
                Log.d("ReelsScreen", "Loaded ${page.photos.size} more photos; isLastPage=${page.isLastPage}")
            }
            if (startWithSelectedPhoto) {
                appendThumbnailPhotosAndPrioritize(page.photos)
            }
            photosMutex.withLock {
                if (!startWithSelectedPhoto) {
                    val existingIds = photos.map { it.id }.toSet()
                    photos = photos + recommendations.rank(page.photos.filter { it.id !in existingIds }, seenPhotoStore, sessionSeenImageKeys)
                }
                lastDocument = page.lastDocument
                isLastPage = page.isLastPage
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("ReelsScreen", "Failed to load next photo page", e)
            nextPageLoadFailed = true
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                photosMutex.withLock { loadingMore = false }
            }
        }
    }

    suspend fun loadBeforePage() {
        if (!hasMoreBefore) return
        val alreadyLoading = photosMutex.withLock {
            if (loadingBefore) true else {
                loadingBefore = true
                false
            }
        }
        if (alreadyLoading) return

        beforePageLoadFailed = false
        try {
            if (targetOrder != null) {
                val before = repository.getPhotosPageAfterOrder(
                    eventId,
                    targetOrder,
                    PAGE_SIZE,
                    beforeLastDocument,
                    allowedImageUrls
                )
                if (before.photos.isNotEmpty()) {
                    if (startWithSelectedPhoto) {
                        // Keep the tapped thumbnail at page one; fetch the newer side only as the user reaches the loaded end.
                        appendThumbnailPhotosAndPrioritize(before.photos)
                    } else {
                        val prioritizedBefore = recommendations.rank(before.photos, seenPhotoStore, sessionSeenImageKeys)
                        val prependCount = prioritizedBefore.size
                        photosMutex.withLock {
                            photos = prioritizedBefore + photos
                        }
                        pagerState.scrollToPage(pagerState.currentPage + prependCount)
                    }
                }
                beforeLastDocument = before.lastDocument
                hasMoreBefore = before.hasMoreBefore
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("ReelsScreen", "Failed to load photos before current page", e)
            beforePageLoadFailed = true
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                photosMutex.withLock { loadingBefore = false }
            }
        }
    }

    LaunchedEffect(eventId, targetOrder, vendorId, retryKey) {
        photos = emptyList()
        lastDocument = null
        beforeLastDocument = null
        isLastPage = false
        // Thumbnail taps start at the selected photo and continue through the
        // existing newest-first reel sequence without prepending newer items.
        hasMoreBefore = targetOrder != null
        loadingFirstPage = true
        firstPageLoadFailed = false
        vendorPhotoFilterLoadFailed = false
        try {
            allowedImageUrls = if (vendorId == null) null else try {
                repository.getPhotoUrls(vendorId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                vendorPhotoFilterLoadFailed = true
                throw e
            }

            val firstPage = repository.getPhotosPage(
                eventId,
                PAGE_SIZE,
                null,
                startAtOrder = targetOrder,
                allowedImageUrls = allowedImageUrls,
                orderDirection = Query.Direction.DESCENDING
            )
            val pageToDisplay = if (targetOrder != null && firstPage.photos.isNotEmpty()) {
                // Keep explicit thumbnail/search selections first, then rank the remaining candidates.
                val selected = firstPage.photos.first()
                listOf(selected) + recommendations.rank(firstPage.photos.drop(1).filter { it.imageUrl != selected.imageUrl }, seenPhotoStore, sessionSeenImageKeys)
            } else {
                recommendations.rank(firstPage.photos, seenPhotoStore, sessionSeenImageKeys)
            }
            photos = pageToDisplay
            lastDocument = firstPage.lastDocument
            isLastPage = firstPage.isLastPage
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e("ReelsScreen", "Failed to load initial photo page", e)
            photos = emptyList()
            firstPageLoadFailed = true
        } finally {
            loadingFirstPage = false
        }
    }

    // The photo list is fetched again after an Activity recreation. Keep the saved
    // page pending while pages are fetched up to it, then restore the exact reel.
    LaunchedEffect(loadingFirstPage, photos.size, pendingPageRestore, isLastPage) {
        val requestedPage = pendingPageRestore ?: return@LaunchedEffect
        if (loadingFirstPage || photos.isEmpty()) return@LaunchedEffect

        val availablePage = requestedPage.coerceIn(0, photos.lastIndex)
        pagerState.scrollToPage(availablePage)
        if (availablePage == requestedPage || isLastPage) {
            savedPageIndex = availablePage
            pendingPageRestore = null
        }
    }

    LaunchedEffect(pagerState, pendingPageRestore, photos.size) {
        if (pendingPageRestore != null) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .collect { (page, isScrolling) ->
                if (!isScrolling && photos.isNotEmpty()) savedPageIndex = page
            }
    }

    if (loadingFirstPage) {
        ReelsSkeleton()
        return
    }

    if (photos.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().background(InkBackground).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                when {
                    vendorPhotoFilterLoadFailed -> "Couldn't load vendor photos"
                    firstPageLoadFailed -> "Couldn't load photos"
                    else -> "No photos found"
                },
                color = MutedGoldBeige,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                if (firstPageLoadFailed || vendorPhotoFilterLoadFailed) {
                    "Check your connection and try again"
                } else {
                    "This may be because you're offline and haven't viewed this event before"
                },
                color = MutedGoldBeige,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { retryKey++ },
                colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)
            ) {
                Text("Retry")
            }
        }
        return
    }

    val activity = context as? Activity
    val shareReturnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        activity?.let {
            InterstitialAdManager.onShareReturned(it)
            InAppReviewManager.onUserAction(it)
        }
    }

    // Ad counter survives recomposition/config changes for as long as this screen
    // instance is alive; a genuinely different event is a new instance by design.
    var lastSeenPage by rememberSaveable { mutableStateOf(pagerState.currentPage) }
    var swipesSinceLastAd by rememberSaveable { mutableStateOf(0) }

    // Ad timing: only fires once the pager has fully settled, never mid-fling.
    LaunchedEffect(Unit) {
        snapshotFlow {
            AdCheckState(
                pagerState.currentPage,
                pagerState.isScrollInProgress,
                pendingPageRestore != null
            )
        }
            .collect { state ->
                if (state.isRestoringPage) {
                    lastSeenPage = state.currentPage
                } else if (!state.isScrollInProgress && state.currentPage != lastSeenPage) {
                    lastSeenPage = state.currentPage
                    swipesSinceLastAd++
                    if (swipesSinceLastAd >= SWIPES_PER_AD) {
                        swipesSinceLastAd = 0
                        activity?.let { InterstitialAdManager.showIfAvailable(it) {} }
                    }
                }
            }
    }

    // Forward pagination: reacts to live snapshots of page position + loaded state,
    // so it always evaluates against current values rather than a captured closure.
    LaunchedEffect(Unit) {
        snapshotFlow {
            ForwardLoadState(
                pagerState.currentPage,
                photos.size,
                isLastPage,
                loadingMore,
                nextPageLoadFailed,
                hasMoreBefore,
                loadingBefore,
                beforePageLoadFailed
            )
        }
            .collect { state ->
                if (state.currentPage >= state.totalLoaded - LOAD_MORE_THRESHOLD) {
                    if (startWithSelectedPhoto && state.isLastPage && state.hasMoreBefore &&
                        !state.loadingBefore && !state.beforeLoadFailed
                    ) {
                        loadBeforePage()
                    } else if (!state.isLastPage && !state.loadingMore && !state.loadFailed) {
                        loadNextPage()
                    }
                }
            }
    }

    // Backward pagination: same pattern, only relevant after a search-jump landed
    // the user mid-event.
    LaunchedEffect(Unit) {
        snapshotFlow { BackwardLoadState(pagerState.currentPage, hasMoreBefore, loadingBefore, beforePageLoadFailed) }
            .collect { state ->
                if (!startWithSelectedPhoto && state.hasMoreBefore && !state.loadingBefore && !state.loadFailed && state.currentPage <= LOAD_MORE_THRESHOLD) {
                    loadBeforePage()
                }
            }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    VerticalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = currentImageScale <= 1.01f,
        beyondViewportPageCount = PREFETCH_AHEAD,
        key = { page -> photos.getOrNull(page)?.id ?: page }
    ) { page ->
        val photo = photos[page]
        val fileName = "decor_${photo.id}.jpg"
        var downloaded by remember(photo.id) { mutableStateOf(false) }
        var downloading by remember(photo.id) { mutableStateOf(false) }
        var exportedToDevice by remember(photo.id) { mutableStateOf(false) }
        var exportingToDevice by remember(photo.id) { mutableStateOf(false) }
        var sharing by remember(photo.id) { mutableStateOf(false) }
        var captionExpanded by remember(photo.id) { mutableStateOf(false) }
        LaunchedEffect(photo.id) {
            downloaded = LocalImageStore.isDownloaded(context, fileName)
        }
        LaunchedEffect(photo.id, page == pagerState.currentPage) {
            if (page == pagerState.currentPage) {
                seenPhotoStore.markSeen(photo.imageUrl, photo.id)
            }
        }

        fun exportImageToDevice() {
            if (exportingToDevice || exportedToDevice) return
            exportingToDevice = true
            Toast.makeText(context, "Saving photo… confirmation will appear after the ad", Toast.LENGTH_SHORT).show()
            scope.launch {
                val resultMessage = try {
                    LocalImageStore.exportToDeviceDownloads(context, photo.imageUrl, fileName)
                    exportedToDevice = true
                    AnalyticsTracker.imageDownloaded(context)
                    activity?.let { InAppReviewManager.onUserAction(it) }
                    recommendations.record(photo, RecommendationStore.Action.DOWNLOAD)
                    "Image downloaded to your device"
                } catch (e: Exception) {
                    Log.e("ReelsScreen", "Failed to export photo ${photo.id}", e)
                    "Couldn't download image to device"
                } finally {
                    exportingToDevice = false
                }
                val showResultToast = {
                    Toast.makeText(context, resultMessage, Toast.LENGTH_SHORT).show()
                }
                activity?.let { InterstitialAdManager.showIfAvailable(it) { showResultToast() } }
                    ?: showResultToast()
            }
        }

        val deviceExportPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) exportImageToDevice()
            else Toast.makeText(context, "Storage permission is needed to save to device Downloads", Toast.LENGTH_SHORT).show()
        }
        Box(modifier = Modifier.fillMaxSize().background(InkBackground)) {
            InteractiveImage(
                imageKey = photo.id,
                isActive = page == pagerState.currentPage,
                modifier = Modifier.fillMaxSize(),
                onScaleChanged = { scale ->
                    if (page == pagerState.currentPage) currentImageScale = scale
                }
            ) { imageModifier ->
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(photo.imageUrl)
                        .setParameter("networkRetry", imageRetryCounts[photo.id] ?: 0)
                        .precision(Precision.INEXACT)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build(),
                    contentDescription = photo.caption.ifBlank { "Photo ${photo.displayNumber}" },
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier,
                    onSuccess = { failedImageIds.remove(photo.id) },
                    onError = { failedImageIds.add(photo.id) },
                    loading = {
                        Box(Modifier.fillMaxSize().background(InkBackground), contentAlignment = Alignment.Center) {
                            if (photo.thumbnailUrl.isNotBlank() && photo.thumbnailUrl != photo.imageUrl) {
                                AsyncImage(
                                    model = photo.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            CircularProgressIndicator(color = MarigoldGold.copy(alpha = 0.5f))
                        }
                    },
                    error = {
                        Box(Modifier.fillMaxSize().background(InkBackground), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MutedGoldBeige, modifier = Modifier.size(44.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Offline — no preview available", color = MutedGoldBeige, fontSize = 13.sp)
                            }
                        }
                    }
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth().height(120.dp).align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
            )
            Box(
                modifier = Modifier.fillMaxWidth().height(180.dp).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
            )

            // Photo reference and optional vendor action, with status bar insets applied once.
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MarigoldGold)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text("#${photo.displayNumber}", color = InkBackground, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                vendorId?.let { VendorContactCardAction(it) }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .fillMaxWidth(0.75f)
            ) {
                if (photo.caption.isNotBlank()) {
                    Text(
                        text = photo.caption,
                        color = IvoryText,
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        maxLines = if (captionExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { captionExpanded = !captionExpanded }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    onClick = {
                        if (!downloading && downloaded) {
                            downloading = true
                            scope.launch {
                                try {
                                    if (LocalImageStore.removeDownloadedImage(context, fileName)) {
                                        downloaded = false
                                        AnalyticsTracker.imageUnsaved(context)
                                        recommendations.record(photo, RecommendationStore.Action.UNSAVE)
                                        Toast.makeText(context, "Removed from Saved", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Couldn't remove saved image", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Couldn't remove saved image", Toast.LENGTH_SHORT).show()
                                } finally {
                                    downloading = false
                                }
                            }
                        } else if (!downloading) {
                            downloading = true
                            scope.launch {
                                try {
                                    LocalImageStore.downloadImage(context, photo.imageUrl, fileName)
                                    downloaded = true
                                    AnalyticsTracker.imageSaved(context)
                                    activity?.let { InAppReviewManager.onUserAction(it) }
                                    recommendations.record(photo, RecommendationStore.Action.SAVE)
                                    Toast.makeText(context, "Saved — open the Saved tab", Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Couldn't save photo, check your connection", Toast.LENGTH_SHORT).show()
                                } finally {
                                    downloading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (downloaded) MarigoldGold else Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    if (downloading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Crossfade(targetState = downloaded, label = "save_icon") { isDownloaded ->
                            Icon(
                                if (isDownloaded) Icons.Filled.Check else Icons.Filled.Save,
                                contentDescription = if (isDownloaded) "Saved in app" else "Save in app",
                                tint = if (isDownloaded) InkBackground else Color.White
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                IconButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            deviceExportPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            exportImageToDevice()
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (exportedToDevice) MarigoldGold else Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    if (exportingToDevice) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (exportedToDevice) Icons.Filled.Check else Icons.Filled.Download,
                            contentDescription = if (exportedToDevice) "Downloaded to device" else "Download to device",
                            tint = if (exportedToDevice) InkBackground else Color.White
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                IconButton(
                    onClick = {
                        if (!sharing) {
                            sharing = true
                            scope.launch {
                                try {
                                    val file = LocalImageStore.getShareableFile(context, photo.imageUrl, photo.id)
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val shareText = buildString {
                                        append("Check out decor #${photo.displayNumber} on Decor Album!\n\n")
                                        append("Don't have the app? Get it here and search #${photo.displayNumber} to see it:\n")
                                        append("https://play.google.com/store/apps/details?id=${BuildConfig.APPLICATION_ID}")
                                    }
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/jpeg"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    shareReturnLauncher.launch(Intent.createChooser(shareIntent, "Share photo"))
                                    AnalyticsTracker.imageShared(context)
                                    recommendations.record(photo, RecommendationStore.Action.SHARE_ATTEMPT)
                                } catch (e: Exception) {
                                    if (BuildConfig.DEBUG) Log.e("ReelsScreen", "Share failed", e)
                                    Toast.makeText(context, "Couldn't share photo, please try again", Toast.LENGTH_LONG).show()
                                } finally {
                                    sharing = false
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                ) {
                    if (sharing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Share, contentDescription = "Share photo", tint = Color.White)
                    }
                }
            }
        }
    }
    if ((loadingMore || loadingBefore) && !nextPageLoadFailed && !beforePageLoadFailed) {
        CircularProgressIndicator(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 22.dp)
                .size(20.dp),
            color = MarigoldGold,
            strokeWidth = 2.dp
        )
    }
    if (beforePageLoadFailed) {
        Button(
            onClick = { scope.launch { loadBeforePage() } },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 82.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)
        ) {
            Text("Couldn't load earlier photos — retry", fontSize = 12.sp)
        }
    }
    if (nextPageLoadFailed) {
        Button(
            onClick = { scope.launch { loadNextPage() } },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)
        ) {
            Text("Couldn't load more photos — retry", fontSize = 12.sp)
        }
    }
    }
}

@Composable
private fun ReelsSkeleton() {
    val infiniteTransition = rememberInfiniteTransition(label = "reel_skeleton")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.12f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "reel_skeleton_alpha"
    )
    Box(
        modifier = Modifier.fillMaxSize().background(InkBackground),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .fillMaxHeight(0.6f)
                .clip(RoundedCornerShape(16.dp))
                .background(MutedGoldBeige.copy(alpha = alpha))
        )
    }
}
