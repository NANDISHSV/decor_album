package com.nandi.srctenthouse.ui

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import coil.compose.AsyncImage
import com.nandi.srctenthouse.BuildConfig
import com.nandi.srctenthouse.DecorApplication
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.data.EventCategory
import com.nandi.srctenthouse.data.RecommendationStore
import com.nandi.srctenthouse.data.CategoryPhotoOrderSession
import com.nandi.srctenthouse.data.NetworkObserver
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.MutedGoldBeige
import com.nandi.srctenthouse.ui.theme.SelectedTabPillBackground
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.Query
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val PREFS_NAME = "decor_album_prefs"
private const val KEY_DISMISSED_UPDATE_VERSION = "dismissed_update_version"
private const val KEY_SELECTED_REGION = "selected_decor_region"
private val indianLanguages = setOf(
    "hi", "mr", "ta", "te", "kn", "ml", "bn", "gu", "pa", "ur", "as",
    "or", "sa", "ks", "ne", "sd", "kok", "mai", "mni", "sat", "doi", "brx"
)
private const val MAX_STAGGER_INDEX = 8
private const val MAX_FEATURED = 5
private const val FEATURED_WORK_PREVIEWS = 4

private data class FeaturedSlide(
    val imageUrl: String,
    val photoOrder: Int? = null,
    val sourceImageUrl: String = imageUrl,
    val previewImageUrl: String = imageUrl
)

private data class FeaturedItem(
    val slides: List<FeaturedSlide>,
    val vendor: EventCategory
)

private val CategoryListSaver = listSaver<List<EventCategory>, ArrayList<Any?>>(
    save = { list ->
        list.map { c ->
            arrayListOf<Any?>(
                c.id,
                c.name,
                c.region,
                c.coverImage,
                c.coverThumbnail,
                c.order,
                c.isVendor,
                c.isPaid,
                c.showOnApp,
                c.locationName,
                c.phoneNumber,
                c.latitude,
                c.longitude,
                c.subscriptionRequired,
                c.subscriptionStatus,
                c.subscriptionExpiresAt,
                c.youtubeVideoId,
                c.youtubeVideoTitle
            )
        }
    },
    restore = { rows ->
        rows.map { r ->
            EventCategory(
                id = r[0] as String,
                name = r[1] as String,
                region = r[2] as String,
                coverImage = r[3] as String,
                coverThumbnail = r[4] as String,
                order = r[5] as Int,
                isVendor = r[6] as Boolean,
                isPaid = r[7] as Boolean,
                showOnApp = r[8] as Boolean,
                locationName = r[9] as String,
                phoneNumber = r[10] as String,
                latitude = r[11] as Double?,
                longitude = r[12] as Double?,
                subscriptionRequired = r[13] as Boolean,
                subscriptionStatus = r[14] as String,
                subscriptionExpiresAt = r[15] as Long,
                youtubeVideoId = r.getOrNull(16) as? String ?: "",
                youtubeVideoTitle = r.getOrNull(17) as? String ?: ""
            )
        }
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListScreen(
    onCategoryClick: (EventCategory) -> Unit,
    onVendorClick: (EventCategory) -> Unit,
    onPhotoFound: (eventId: String, order: Int) -> Unit,
    onFeaturedPhotoClick: (vendorId: String, imageUrl: String) -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { (context.applicationContext as DecorApplication).photoRepository }
    val scope = rememberCoroutineScope()
    val categoryGridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE) }

    var categories by rememberSaveable(stateSaver = CategoryListSaver) { mutableStateOf(emptyList()) }
    val locale = LocalConfiguration.current.locales[0]
    val indianFirst = locale.country.equals("IN", ignoreCase = true) ||
        (locale.country.isBlank() && locale.language in indianLanguages)
    val tabOrder = if (indianFirst) listOf("IN", "INTL") else listOf("INTL", "IN")
    var savedRegion by remember(prefs) { mutableStateOf(prefs.getString(KEY_SELECTED_REGION, null)) }
    val hasInternationalCategories = categories.any { !it.isVendor && it.region == "INTL" }
    val visibleRegion = if (hasInternationalCategories) savedRegion?.takeIf { it in tabOrder } ?: tabOrder.first() else "IN"
    var featuredItems by remember { mutableStateOf<List<FeaturedItem>>(emptyList()) }
    var isLoadingFeatured by remember { mutableStateOf(false) }
    var featuredWorkLoadFailed by remember { mutableStateOf(false) }
    var featuredRetryKey by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(categories.isEmpty()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var isOnline by remember { mutableStateOf<Boolean?>(null) }
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var showLocationPrompt by remember { mutableStateOf(false) }
    var locationPromptHandled by remember { mutableStateOf(false) }
    var searchText by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }
    var mainMenuExpanded by remember { mutableStateOf(false) }
    var showVendorRequest by remember { mutableStateOf(false) }
    var showPrivacyPolicy by remember { mutableStateOf(false) }
    var recommendationRevision by remember { mutableIntStateOf(0) }
    val recommendations = remember(context) { RecommendationStore(context) }

    // Preserve the user's position while featured content loads or refreshes.

    var showUpdateBanner by remember { mutableStateOf(false) }
    var softUpdateMessage by remember { mutableStateOf("") }
    var latestVersionForBanner by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        NetworkObserver.isOnlineFlow(context).collectLatest { online -> isOnline = online }
    }

    suspend fun checkForUpdate() {
        val config = try {
            (context.applicationContext as DecorApplication).appConfigRepository.getUpdateConfig()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return
        val dismissedVersion = prefs.getLong(KEY_DISMISSED_UPDATE_VERSION, 0)
        if (config.latestVersionCode > BuildConfig.VERSION_CODE &&
            config.latestVersionCode > dismissedVersion
        ) {
            softUpdateMessage = config.softMessage
            latestVersionForBanner = config.latestVersionCode
            showUpdateBanner = true
        }
    }

    LaunchedEffect(Unit) { checkForUpdate() }

    var previousOnline by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(isOnline) {
        if (isOnline == true && previousOnline == false) checkForUpdate()
        previousOnline = isOnline
    }

    LaunchedEffect(reloadKey) {
        if (categories.isEmpty()) loading = true else isRefreshing = true
        loadFailed = false
        try {
            repository.getCategoriesFlow(onServerCategories = { fresh ->
                if (savedRegion == "INTL" && fresh.none { !it.isVendor && it.region == "INTL" }) {
                    prefs.edit().remove(KEY_SELECTED_REGION).apply()
                    savedRegion = null
                }
            }).collectLatest { result ->
                if (result != categories) {
                    featuredItems = emptyList()
                    isLoadingFeatured = result.isNotEmpty()
                }
                categories = result
                loading = false
                isRefreshing = false
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            loading = false
            isRefreshing = false
            loadFailed = true
        }
    }

    // Fetch one photo per category (top MAX_FEATURED categories) for the carousel,
    // in parallel, using the existing getPhotosPage(eventId, pageSize=1) method.
    val regionCategories = remember(categories, visibleRegion, recommendationRevision) {
        val interests = recommendations.interests()
        categories.filter { !it.isVendor && it.region == visibleRegion }
            .sortedByDescending { interests["category:${it.id}"] ?: 0.0 }
    }
    val eventCategories = regionCategories
    val vendors = remember(categories, visibleRegion) { categories.filter { it.isVendor && it.showOnApp && it.region == visibleRegion }.sortedBy { it.order } }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            try {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                    .addOnSuccessListener { userLocation = it }
            } catch (_: SecurityException) {
                userLocation = null
            }
        }
    }

    if (showVendorRequest) {
        VendorRequestDialog(onDismiss = { showVendorRequest = false })
    }
    if (showPrivacyPolicy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicy = false })
    }

    val eligibleFeaturedVendors = remember(vendors) {
        vendors.filter { it.showOnApp }
    }
    val locatedFeaturedVendors = remember(eligibleFeaturedVendors) {
        eligibleFeaturedVendors.filter { it.latitude != null && it.longitude != null }
    }
    LaunchedEffect(locatedFeaturedVendors, locationPromptHandled) {
        if (locatedFeaturedVendors.isEmpty() || locationPromptHandled) return@LaunchedEffect
        val hasLocationPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasLocationPermission) {
            try {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                    .addOnSuccessListener { userLocation = it }
            } catch (_: SecurityException) { }
            locationPromptHandled = true
        } else {
            showLocationPrompt = true
        }
    }

    if (showLocationPrompt) {
        AlertDialog(
            onDismissRequest = { showLocationPrompt = false; locationPromptHandled = true },
            title = { Text("Find nearby vendors") },
            text = { Text("Allow location access to prioritize vendors near you in Featured. Your location is used to sort the list on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    showLocationPrompt = false
                    locationPromptHandled = true
                    locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("Allow location") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationPrompt = false; locationPromptHandled = true }) { Text("Not now") }
            }
        )
    }

    LaunchedEffect(eligibleFeaturedVendors, userLocation, featuredRetryKey) {
        if (eligibleFeaturedVendors.isEmpty()) {
            featuredItems = emptyList()
            isLoadingFeatured = false
            featuredWorkLoadFailed = false
            return@LaunchedEffect
        }
        isLoadingFeatured = true
        val sortedVendors = eligibleFeaturedVendors.sortedBy { vendor ->
            val location = userLocation
            if (location == null || vendor.latitude == null || vendor.longitude == null) {
                vendor.order.toDouble()
            } else {
                val vendorLocation = Location("vendor").apply {
                    latitude = vendor.latitude
                    longitude = vendor.longitude
                }
                location.distanceTo(vendorLocation).toDouble()
            }
        }.take(MAX_FEATURED)
        featuredItems = sortedVendors.mapNotNull { vendor ->
            vendor.coverThumbnail.ifBlank { vendor.coverImage }
                .takeIf(String::isNotBlank)
                ?.let { FeaturedItem(listOf(FeaturedSlide(it)), vendor) }
        }
        isLoadingFeatured = false

        val deferred = sortedVendors.map { vendor ->
            async {
                try {
                    val page = repository.getPhotosPage(
                        eventId = vendor.id,
                        pageSize = FEATURED_WORK_PREVIEWS.toLong(),
                        orderDirection = Query.Direction.DESCENDING
                    )
                    val workImages = page.photos.mapNotNull { photo ->
                        photo.imageUrl.takeIf(String::isNotBlank)
                            ?.let {
                                FeaturedSlide(
                                    imageUrl = it,
                                    photoOrder = photo.order,
                                    sourceImageUrl = photo.imageUrl,
                                    previewImageUrl = photo.thumbnailUrl.ifBlank { it }
                                )
                            }
                    }
                    val slides = listOf(FeaturedSlide(vendor.coverThumbnail.ifBlank { vendor.coverImage }))
                        .filter { it.imageUrl.isNotBlank() } + workImages
                    FeaturedItem(slides, vendor) to false
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    FeaturedItem(listOf(FeaturedSlide(vendor.coverThumbnail.ifBlank { vendor.coverImage })).filter { it.imageUrl.isNotBlank() }, vendor) to true
                }
            }
        }
        val results = deferred.map { it.await() }
        featuredItems = results.map { it.first }
        featuredWorkLoadFailed = results.any { it.second }
        isLoadingFeatured = false
    }

    // Live category-name filtering as the user types non-numeric text.
    // Numeric input is left alone here — that's resolved on submit, via photo-number lookup.
    val trimmedSearch = searchText.trim()
    val isNumericSearch = trimmedSearch.removePrefix("#").toLongOrNull() != null
    val isFilteringCategories = trimmedSearch.isNotEmpty() && !isNumericSearch
    val filteredCategories = remember(eventCategories, trimmedSearch, isFilteringCategories) {
        if (isFilteringCategories) {
            eventCategories.filter { it.name.contains(trimmedSearch, ignoreCase = true) }
        } else {
            eventCategories
        }
    }
    val filteredVendors = remember(vendors, trimmedSearch, isFilteringCategories) {
        if (isFilteringCategories) {
            vendors.filter { it.name.contains(trimmedSearch, ignoreCase = true) }
        } else {
            vendors
        }
    }

    fun runSearch() {
        if (searching) return
        if (isFilteringCategories) return // category filtering already happens live; nothing to "submit"

        val number = trimmedSearch.removePrefix("#").toLongOrNull()
        if (number == null) {
            Toast.makeText(context, "Enter a valid number or category name", Toast.LENGTH_SHORT).show()
            return
        }
        if (number < 1) {
            Toast.makeText(context, "Display numbers start at 1", Toast.LENGTH_SHORT).show()
            return
        }
        AnalyticsTracker.photoSearchSubmitted(context)
        searching = true
        scope.launch {
            try {
                val photo = repository.findPhotoByDisplayNumber(number)
                AnalyticsTracker.photoSearchFinished(context, if (photo != null) "found" else "not_found")
                if (photo != null) {
                    searchText = ""
                    onPhotoFound(photo.eventId, photo.order)
                } else {
                    Toast.makeText(context, "No photo found with #$number", Toast.LENGTH_SHORT).show()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AnalyticsTracker.photoSearchFinished(context, "error")
                Toast.makeText(context, "Couldn't search. Check your connection and try again.", Toast.LENGTH_LONG).show()
            } finally {
                searching = false
            }
        }
    }


    Box(modifier = Modifier.fillMaxSize().background(InkBackground)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
        ) {
            AnimatedVisibility(
                visible = showUpdateBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(MarigoldGold).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = InkBackground, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(softUpdateMessage, color = InkBackground, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${BuildConfig.APPLICATION_ID}"))
                        )
                    }) { Text("Update", color = InkBackground, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    IconButton(
                        onClick = {
                            prefs.edit().putLong(KEY_DISMISSED_UPDATE_VERSION, latestVersionForBanner).apply()
                            showUpdateBanner = false
                        },
                        modifier = Modifier.size(28.dp)
                    ) { Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = InkBackground, modifier = Modifier.size(16.dp)) }
                }
            }

                    if (isOnline == false && categories.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(SelectedTabPillBackground).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MutedGoldBeige, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("You're offline — showing saved content", color = MutedGoldBeige, fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = com.nandi.srctenthouse.R.drawable.brand_logo),
                    contentDescription = stringResource(id = com.nandi.srctenthouse.R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                )
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = stringResource(id = com.nandi.srctenthouse.R.string.app_name),
                    color = IvoryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif
                )
                Spacer(modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { mainMenuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = IvoryText)
                    }
                    DropdownMenu(
                        expanded = mainMenuExpanded,
                        onDismissRequest = { mainMenuExpanded = false },
                        modifier = Modifier
                            .widthIn(min = 240.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, MutedGoldBeige.copy(alpha = 0.22f), RoundedCornerShape(18.dp)),
                        shape = RoundedCornerShape(18.dp),
                        containerColor = Color(0xFF1E1E2A),
                        tonalElevation = 0.dp,
                        shadowElevation = 10.dp
                    ) {
                        CompositionLocalProvider(
                            LocalRippleConfiguration provides RippleConfiguration(color = MarigoldGold)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Request to become a vendor", color = IvoryText) },
                                leadingIcon = { Icon(Icons.Filled.Storefront, contentDescription = null, tint = MarigoldGold) },
                                onClick = {
                                    mainMenuExpanded = false
                                    showVendorRequest = true
                                },
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                                colors = MenuDefaults.itemColors(
                                    textColor = IvoryText,
                                    leadingIconColor = MarigoldGold,
                                    trailingIconColor = MarigoldGold
                                )
                            )
                            DropdownMenuItem(
                                text = { Text("Privacy policy", color = IvoryText) },
                                leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null, tint = MarigoldGold) },
                                onClick = {
                                    mainMenuExpanded = false
                                    showPrivacyPolicy = true
                                },
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                                colors = MenuDefaults.itemColors(
                                    textColor = IvoryText,
                                    leadingIconColor = MarigoldGold,
                                    trailingIconColor = MarigoldGold
                                )
                            )
                            DropdownMenuItem(
                                text = { Text("Reset recommendations", color = IvoryText) },
                                onClick = {
                                    mainMenuExpanded = false
                                    recommendations.reset()
                                    CategoryPhotoOrderSession.clear()
                                    recommendationRevision++
                                    Toast.makeText(context, "Preferences reset. Saved photos are kept.", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }

            if (hasInternationalCategories) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    tabOrder.forEach { region ->
                        val label = if (region == "IN") com.nandi.srctenthouse.R.string.region_indian
                                    else com.nandi.srctenthouse.R.string.region_modern
                        FilterChip(
                            selected = visibleRegion == region,
                            onClick = {
                                if (visibleRegion != region) scope.launch { categoryGridState.scrollToItem(0) }
                                savedRegion = region
                                prefs.edit().putString(KEY_SELECTED_REGION, region).apply()
                            },
                            label = { Text(stringResource(label), maxLines = 1, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = { Text("Search vendors, categories or photo #", color = MutedGoldBeige, maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                runSearch()
                            },
                            enabled = !searching && !isFilteringCategories
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", tint = MarigoldGold)
                        }
                    },
                    trailingIcon = {
                        when {
                            searching -> CircularProgressIndicator(
                                color = MarigoldGold,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            searchText.isNotEmpty() -> IconButton(onClick = { searchText = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = MutedGoldBeige)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText,
                        focusedContainerColor = Color(0xFF22212D),
                        unfocusedContainerColor = Color(0xFF22212D),
                        focusedBorderColor = MarigoldGold.copy(alpha = 0.75f),
                        unfocusedBorderColor = MutedGoldBeige.copy(alpha = 0.35f),
                        cursorColor = MarigoldGold
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                when {
                    loading -> BentoSkeleton()
                    loadFailed -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MutedGoldBeige, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("No internet connection", color = IvoryText, fontSize = 16.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Connect to the internet to browse events", color = MutedGoldBeige, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { reloadKey++ }, colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)) {
                                Text("Retry")
                            }
                        }
                    }
                    categories.isEmpty() -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No events yet", color = MutedGoldBeige, fontSize = 15.sp)
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { reloadKey++ }, colors = ButtonDefaults.buttonColors(containerColor = MarigoldGold, contentColor = InkBackground)) {
                                Text("Retry")
                            }
                        }
                    }
                    isFilteringCategories -> {
                        if (filteredCategories.isEmpty() && filteredVendors.isEmpty()) {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("No categories or vendors match \"$trimmedSearch\"", color = MutedGoldBeige, fontSize = 14.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (filteredVendors.isNotEmpty()) {
                                    item(key = "search_vendors_header", span = { GridItemSpan(2) }) {
                                        Text(
                                            text = "Vendors",
                                            color = IvoryText,
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 20.sp,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                                        )
                                    }
                                    items(items = filteredVendors, key = { "search_vendor_${it.id}" }) { vendor ->
                                        TileEventCard(
                                            category = vendor,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onVendorClick(vendor)
                                            }
                                        )
                                    }
                                }
                                if (filteredCategories.isNotEmpty()) {
                                    item(key = "search_categories_header", span = { GridItemSpan(2) }) {
                                        Text(
                                            text = "Categories",
                                            color = IvoryText,
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 20.sp,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                                        )
                                    }
                                    items(items = filteredCategories, key = { "search_category_${it.id}" }) { category ->
                                        TileEventCard(
                                            category = category,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                AnalyticsTracker.categorySearchResultSelected(context)
                                                onCategoryClick(category)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        PullToRefreshBox(
                            isRefreshing = isRefreshing,
                            onRefresh = { reloadKey++ },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                state = categoryGridState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (eligibleFeaturedVendors.isNotEmpty()) {
                                    item(key = "featured_carousel", span = { GridItemSpan(2) }) {
                                        FeaturedCarousel(
                                            featured = featuredItems,
                                            isLoading = isLoadingFeatured,
                                            emptyMessage = when {
                                                featuredWorkLoadFailed -> "Couldn't load vendor work. Try again."
                                                else -> "Vendor photos are being prepared."
                                            },
                                            loadFailed = featuredWorkLoadFailed,
                                            onRetry = { featuredRetryKey++ },
                                            onClick = { item ->
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onVendorClick(item.vendor)
                                            },
                                            onPhotoClick = { vendorId, imageUrl ->
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                scope.launch {
                                                    val categoryId = repository.getCategoryIdForPhoto(imageUrl)
                                                    if (categoryId != null) onFeaturedPhotoClick(vendorId, categoryId)
                                                    else Toast.makeText(context, "This photo isn’t linked to a category yet", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }

                                    if (eventCategories.isNotEmpty()) {
                                        item(key = "categories_header", span = { GridItemSpan(2) }) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Browse by category",
                                                    color = IvoryText,
                                                    fontFamily = FontFamily.Serif,
                                                    fontStyle = FontStyle.Italic,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 20.sp
                                                )
                                                Text(
                                                    text = "${eventCategories.size} ${if (eventCategories.size == 1) "category" else "categories"}",
                                                    color = MutedGoldBeige,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(items = eventCategories, key = { _, item -> item.id }) { index, category ->
                                    var visible by remember(category.id) { mutableStateOf(false) }
                                    LaunchedEffect(category.id) { visible = true }

                                    val staggerDelay = index.coerceAtMost(MAX_STAGGER_INDEX - 1) * 60

                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = visible,
                                        enter = fadeIn(tween(400, delayMillis = staggerDelay)) +
                                                slideInVertically(tween(400, delayMillis = staggerDelay)) { it / 6 }
                                    ) {
                                        TileEventCard(
                                            category = category,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onCategoryClick(category)
                                            }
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

@Composable
private fun FeaturedCarousel(
    featured: List<FeaturedItem>,
    isLoading: Boolean,
    emptyMessage: String,
    loadFailed: Boolean,
    onRetry: () -> Unit,
    onClick: (FeaturedItem) -> Unit,
    onPhotoClick: (vendorId: String, imageUrl: String) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(featured) {
        if (featured.isNotEmpty()) listState.scrollToItem(0)
    }

    LaunchedEffect(featured, listState) {
        if (featured.size < 2) return@LaunchedEffect
        while (true) {
            delay(4_500)
            if (!listState.isScrollInProgress) {
                val nextIndex = (listState.firstVisibleItemIndex + 1) % featured.size
                listState.animateScrollToItem(nextIndex)
            }
        }
    }

    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF20202C))
        )
        return
    }
    if (featured.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF20202C))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(emptyMessage, color = MutedGoldBeige, fontSize = 13.sp)
            }
            if (loadFailed) {
                TextButton(onClick = onRetry) { Text("Retry", color = MarigoldGold) }
            }
        }
        return
    }
    if (loadFailed) {
        TextButton(onClick = onRetry) {
            Text("Couldn't load some vendor work — retry", color = MarigoldGold, fontSize = 12.sp)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cardWidth = maxWidth * 0.88f
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 16.dp)
        ) {
            items(items = featured, key = { it.vendor.id }) { item ->
                FeaturedCard(
                    item = item,
                    width = cardWidth,
                    onVendorClick = { onClick(item) },
                    onPhotoClick = { slide -> onPhotoClick(item.vendor.id, slide.sourceImageUrl) }
                )
            }
        }
    }
}

@Composable
private fun FeaturedCard(
    item: FeaturedItem,
    width: androidx.compose.ui.unit.Dp,
    onVendorClick: () -> Unit,
    onPhotoClick: (slide: FeaturedSlide) -> Unit
) {
    val context = LocalContext.current
    val slides = item.slides.ifEmpty { listOf(FeaturedSlide("")) }
    val pagerState = rememberPagerState(pageCount = { slides.size })
    LaunchedEffect(pagerState, slides.size) {
        if (slides.size < 2) return@LaunchedEffect
        while (true) {
            delay(2_200)
            if (!pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % slides.size)
            }
        }
    }
    Box(
        modifier = Modifier
            .width(width)
            .height(160.dp)
            .shadow(10.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, MutedGoldBeige.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = tween(durationMillis = 150)
            )
        ) { page ->
            val slide = slides[page]
            Box(Modifier.fillMaxSize().clickable {
                if (slide.photoOrder == null) onVendorClick() else onPhotoClick(slide)
            }) {
            if (slide.imageUrl.isNotBlank()) {
                if (slide.previewImageUrl.isNotBlank() && slide.previewImageUrl != slide.imageUrl) {
                    AsyncImage(
                        model = slide.previewImageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                AsyncImage(
                    model = slide.imageUrl,
                    contentDescription = if (page == 0) "${item.vendor.name} cover" else "${item.vendor.name} work",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFF363044)))
            }
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.5f to Color.Black.copy(alpha = 0.55f),
                        1.0f to Color.Black.copy(alpha = 0.85f)
                    )
                )
            )
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MarigoldGold)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                if (pagerState.currentPage == 0) "COVER" else "OUR WORK",
                color = InkBackground,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            )
        }
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                text = item.vendor.name,
                color = IvoryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                maxLines = 1
            )
            if (item.vendor.locationName.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.vendor.locationName,
                    color = IvoryText.copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            GarlandDivider(dotCount = 7)
        }
        if (slides.size > 1) {
            Row(
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slides.indices.forEach { index ->
                    Box(
                        modifier = Modifier
                            .size(if (index == pagerState.currentPage) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(if (index == pagerState.currentPage) MarigoldGold else Color.White.copy(alpha = 0.65f))
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoSkeleton() {
    val infiniteTransition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeleton_alpha"
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(20.dp)).background(MutedGoldBeige.copy(alpha = alpha))
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.weight(1f).aspectRatio(1.0f).clip(RoundedCornerShape(18.dp)).background(MutedGoldBeige.copy(alpha = alpha)))
            Box(modifier = Modifier.weight(1f).aspectRatio(1.0f).clip(RoundedCornerShape(18.dp)).background(MutedGoldBeige.copy(alpha = alpha)))
        }
    }
}

