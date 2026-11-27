package com.nandi.srctenthouse

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.nandi.srctenthouse.ads.BannerAdView
import com.nandi.srctenthouse.ads.InterstitialAdManager
import com.nandi.srctenthouse.ui.CategoryListScreen
import com.nandi.srctenthouse.ui.DownloadDetailScreen
import com.nandi.srctenthouse.ui.DownloadsScreen
import com.nandi.srctenthouse.ui.ReelsScreen
import android.Manifest
import android.os.Build
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.firebase.messaging.FirebaseMessaging
import com.nandi.srctenthouse.BuildConfig
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.data.SeenPhotoSession
import com.nandi.srctenthouse.ui.ForceUpdateScreen
import com.nandi.srctenthouse.ui.VendorCategoriesScreen
import com.nandi.srctenthouse.ui.CategoryPhotosScreen
import com.nandi.srctenthouse.ui.VendorListScreen
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.IvoryText
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import com.nandi.srctenthouse.ui.theme.NavigationBarBackground
import com.nandi.srctenthouse.ui.theme.SelectedTabPillBackground
import com.nandi.srctenthouse.ui.theme.UnselectedTabTint
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {
    private val notificationExtrasState = mutableStateOf<Bundle?>(null)
    private lateinit var consentInformation: ConsentInformation
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private val adsReadyState = mutableStateOf(false)
    private val privacyOptionsRequiredState = mutableStateOf(false)
    private var notificationPermissionRequested = false
    private var mobileAdsInitializationStarted = false
    private var mobileAdsInitializationCompleted = false


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationExtrasState.value = intent?.extras
        SeenPhotoSession.beginSession(this, newLaunch = savedInstanceState == null)

        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { /* no-op either way */ }

        try {
            FirebaseMessaging.getInstance().subscribeToTopic("all_users")
                .addOnFailureListener { error -> Log.w("MainActivity", "Topic subscription failed", error) }
        } catch (error: Exception) {
            Log.w("MainActivity", "Topic subscription could not be started", error)
        }

        setContent {
            val darkColors = darkColorScheme(
                background = InkBackground,
                surface = InkBackground,
                primary = MarigoldGold,
                onPrimary = InkBackground,
                onBackground = IvoryText,
                onSurface = IvoryText
            )

            MaterialTheme(colorScheme = darkColors) {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val adsReady by adsReadyState
                val privacyOptionsRequired by privacyOptionsRequiredState

                var updateRequired by remember { mutableStateOf(false) }
                var updateMessage by remember { mutableStateOf("") }
                var updateCheckComplete by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    try {
                        val config = try {
                            (application as DecorApplication).appConfigRepository.getUpdateConfig()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                        if (config != null && BuildConfig.VERSION_CODE < config.minVersionCode) {
                            updateMessage = config.message
                            updateRequired = true
                        }
                    } finally {
                        updateCheckComplete = true
                    }
                }

                val notificationExtras by notificationExtrasState
                LaunchedEffect(notificationExtras, updateRequired, updateCheckComplete) {
                    if (updateRequired || !updateCheckComplete) return@LaunchedEffect
                    val extras = notificationExtras ?: return@LaunchedEffect
                    val eventId = extras.getString("event_id").orEmpty()
                    if (eventId.isBlank()) return@LaunchedEffect

                    when (extras.getString("notification_destination")) {
                        "category" -> navController.navigate("categoryPhotos/$eventId") {
                            popUpTo("categories") { inclusive = false }
                            launchSingleTop = true
                        }
                        "vendor" -> navController.navigate("vendor/$eventId") {
                            popUpTo("categories") { inclusive = false }
                            launchSingleTop = true
                        }
                        "photo" -> {
                            val order = extras.getString("target_order")?.toIntOrNull()
                            val orderQuery = order?.let { "?targetOrder=$it" }.orEmpty()
                            navController.navigate("photos/$eventId$orderQuery") {
                                popUpTo("categories") { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    }
                    notificationExtrasState.value = null
                }

                if (updateRequired) {
                    ForceUpdateScreen(message = updateMessage)
                    return@MaterialTheme
                }

                Scaffold(
                    containerColor = InkBackground,
                    bottomBar = {
                        Column (modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                            if (currentRoute == "categories" || currentRoute == "vendors" || currentRoute == "downloads") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .background(NavigationBarBackground)
                                        .selectableGroup(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CompactNavigationItem(
                                        selected = currentRoute == "categories",
                                        onClick = {
                                            navController.navigate("categories") {
                                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = Icons.Filled.Home,
                                        label = "Browse",
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactNavigationItem(
                                        selected = currentRoute == "vendors",
                                        onClick = {
                                            navController.navigate("vendors") {
                                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = Icons.Filled.Storefront,
                                        label = "Vendors",
                                        modifier = Modifier.weight(1f)
                                    )
                                    CompactNavigationItem(
                                        selected = currentRoute == "downloads",
                                        onClick = {
                                            navController.navigate("downloads") {
                                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = Icons.Filled.Bookmark,
                                        label = "Saved",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            if (privacyOptionsRequired) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { showPrivacyOptions() }) {
                                        Text("Privacy options", color = MarigoldGold)
                                    }
                                }
                            }

                            // Shared by every NavHost destination, including photo/detail screens.
                            if (adsReady) BannerAdView(modifier = Modifier.fillMaxWidth())
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = "categories",
                        modifier = Modifier.padding(innerPadding).fillMaxSize()
                    ) {
                        composable("categories") {
                            CategoryListScreen(
                                onCategoryClick = { category ->
                                    AnalyticsTracker.categoryOpened(this@MainActivity)
                                    navController.navigate("categoryPhotos/${category.id}")
                                },
                                onVendorClick = { vendor ->
                                    navController.navigate("vendor/${vendor.id}")
                                },
                                onPhotoFound = { eventId, order ->
                                    navController.navigate("photos/$eventId?targetOrder=$order")
                                },
                                onFeaturedPhotoClick = { vendorId, categoryId ->
                                    navController.navigate("categoryPhotos/$categoryId?vendorId=$vendorId")
                                }
                            )
                        }
                        composable("vendors") {
                            VendorListScreen { vendor ->
                                navController.navigate("vendor/${vendor.id}")
                            }
                        }
                        composable(
                            "vendor/{vendorId}",
                            arguments = listOf(navArgument("vendorId") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val vendorId = backStackEntry.arguments?.getString("vendorId") ?: ""
                            VendorCategoriesScreen(vendorId = vendorId) { category ->
                                navController.navigate("categoryPhotos/${category.id}?vendorId=$vendorId")
                            }
                        }
                        composable(
                            "categoryPhotos/{eventId}?vendorId={vendorId}",
                            arguments = listOf(
                                navArgument("eventId") { type = NavType.StringType },
                                navArgument("vendorId") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                }
                            )
                        ) { backStackEntry ->
                            val eventId = backStackEntry.arguments?.getString("eventId") ?: ""
                            val vendorId = backStackEntry.arguments?.getString("vendorId").orEmpty().ifBlank { null }
                            CategoryPhotosScreen(eventId = eventId, vendorId = vendorId, adsEnabled = adsReady) { photo ->
                                val vendorQuery = vendorId?.let { "&vendorId=$it" }.orEmpty()
                                navController.navigate("photos/$eventId?targetOrder=${photo.order}&fromThumbnail=true$vendorQuery")
                            }
                        }
                        composable(
                            "photos/{eventId}?targetOrder={targetOrder}&fromThumbnail={fromThumbnail}&vendorId={vendorId}",
                            arguments = listOf(
                                navArgument("eventId") { type = NavType.StringType },
                                navArgument("targetOrder") {
                                    type = NavType.IntType
                                    defaultValue = -1
                                },
                                navArgument("vendorId") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                                navArgument("fromThumbnail") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                }
                            )
                        ) { backStackEntry ->
                            val eventId = backStackEntry.arguments?.getString("eventId") ?: ""
                            val targetOrderArg = backStackEntry.arguments?.getInt("targetOrder") ?: -1
                            val vendorId = backStackEntry.arguments?.getString("vendorId").orEmpty().ifBlank { null }
                            val fromThumbnail = backStackEntry.arguments?.getBoolean("fromThumbnail") ?: false
                            ReelsScreen(
                                eventId = eventId,
                                targetOrder = if (targetOrderArg >= 0) targetOrderArg else null,
                                vendorId = vendorId,
                                startWithSelectedPhoto = fromThumbnail
                            )
                        }
                        composable("downloads") {
                            DownloadsScreen(onBrowseClick = {
                                navController.navigate("categories") {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }, onImageClick = { file ->
                                navController.navigate("downloadDetail/${Uri.encode(file.name)}")
                            }, adsEnabled = adsReady)
                        }
                        composable(
                            "downloadDetail/{fileName}",
                            arguments = listOf(navArgument("fileName") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val fileName = backStackEntry.arguments?.getString("fileName").orEmpty()
                            DownloadDetailScreen(startFileName = fileName, onBack = { navController.popBackStack() })
                        }
                    }
                }
            }
        }

        requestConsentAndInitializeAds()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationExtrasState.value = intent.extras
    }

    private fun requestConsentAndInitializeAds() {
        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val requestParameters = ConsentRequestParameters.Builder().build()

        consentInformation.requestConsentInfoUpdate(
            this,
            requestParameters,
            {
                updatePrivacyOptionsRequirement()
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { formError ->
                    if (formError != null) {
                        Log.w("Consent", "Consent form could not be shown: ${formError.message}")
                    }
                    updatePrivacyOptionsRequirement()
                    updateAdRequestPermission()
                    requestNotificationPermissionIfNeeded()
                }
            },
            { requestError ->
                Log.w("Consent", "Consent info update failed: ${requestError.message}")
                updatePrivacyOptionsRequirement()
                updateAdRequestPermission()
                requestNotificationPermissionIfNeeded()
            }
        )
        // UMP may already permit ads based on a previous session. Do not wait for
        // the network callback in that case; initialization is guarded against duplicates.
        updatePrivacyOptionsRequirement()
        updateAdRequestPermission()
    }

    private fun updatePrivacyOptionsRequirement() {
        privacyOptionsRequiredState.value =
            ::consentInformation.isInitialized &&
                consentInformation.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    private fun updateAdRequestPermission() {
        val canRequestAds = ::consentInformation.isInitialized && consentInformation.canRequestAds()
        InterstitialAdManager.setAdsAllowed(canRequestAds)
        if (!canRequestAds) {
            Log.d("DecorAds", "Waiting for UMP permission before requesting ads")
            adsReadyState.value = false
            return
        }

        if (mobileAdsInitializationCompleted) {
            adsReadyState.value = true
            InterstitialAdManager.preload(this)
            return
        }
        if (mobileAdsInitializationStarted) return

        mobileAdsInitializationStarted = true
        MobileAds.initialize(this) {
            runOnUiThread {
                mobileAdsInitializationCompleted = true
                val stillAllowed = consentInformation.canRequestAds()
                InterstitialAdManager.setAdsAllowed(stillAllowed)
                adsReadyState.value = stillAllowed
                if (stillAllowed) InterstitialAdManager.preload(this)
            }
        }
    }

    private fun showPrivacyOptions() {
        UserMessagingPlatform.showPrivacyOptionsForm(this) { formError ->
            if (formError != null) {
                Log.w("Consent", "Privacy options form could not be shown: ${formError.message}")
            }
            updatePrivacyOptionsRequirement()
            updateAdRequestPermission()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (notificationPermissionRequested || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return

        notificationPermissionRequested = true
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun CompactNavigationItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (selected) SelectedTabPillBackground else Color.Transparent)
                .padding(horizontal = 14.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MarigoldGold else UnselectedTabTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            color = if (selected) MarigoldGold else UnselectedTabTint,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1
        )
    }
}
