package com.nandi.srctenthouse.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.nandi.srctenthouse.analytics.AnalyticsTracker
import com.nandi.srctenthouse.ads.InterstitialAdManager
import com.nandi.srctenthouse.ads.InAppReviewManager
import com.nandi.srctenthouse.data.LocalImageStore
import com.nandi.srctenthouse.ui.theme.InkBackground
import com.nandi.srctenthouse.ui.theme.MarigoldGold
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import java.io.File

private val DestructiveCoral = Color(0xFFE57373)

@Composable
fun DownloadDetailScreen(startFileName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    var files by remember { mutableStateOf(emptyList<File>()) }
    var filesLoaded by remember { mutableStateOf(false) }
    var fileToDeletePath by rememberSaveable { mutableStateOf<String?>(null) }
    var currentImageScale by rememberSaveable { mutableFloatStateOf(1f) }
    var exportingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var exportedPaths by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var pendingExportPath by rememberSaveable { mutableStateOf<String?>(null) }
    val permissionPrefs = remember(context) {
        context.getSharedPreferences("download_permission_state", Activity.MODE_PRIVATE)
    }
    val scope = rememberCoroutineScope()

    LaunchedEffect(context) {
        files = LocalImageStore.listDownloadedImages(context)
        filesLoaded = true
    }

    if (!filesLoaded) {
        Box(Modifier.fillMaxSize().background(InkBackground), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MarigoldGold)
        }
        return
    }

    var legacyPermissionRequested by rememberSaveable {
        mutableStateOf(permissionPrefs.getBoolean("write_external_storage_requested", false))
    }

    if (files.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = files.indexOfFirst { it.name == startFileName }
            .takeIf { it >= 0 }
            ?.coerceIn(0, files.size - 1)
            ?: 0,
        pageCount = { files.size }
    )
    val shareReturnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        activity?.let {
            InterstitialAdManager.onShareReturned(it)
            InAppReviewManager.onUserAction(it)
        }
    }

    fun exportFile(file: File) {
        if (exportingPath == file.absolutePath || file.absolutePath in exportedPaths) return
        exportingPath = file.absolutePath
        Toast.makeText(context, "Saving your photo…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val resultMessage = try {
                LocalImageStore.exportSavedFileToDeviceDownloads(context, file)
                exportedPaths = exportedPaths + file.absolutePath
                AnalyticsTracker.imageDownloaded(context)
                activity?.let { InAppReviewManager.onUserAction(it) }
                "Image downloaded to your device"
            } catch (e: Exception) {
                Log.e("DownloadDetailScreen", "Failed to export saved image ${file.absolutePath}", e)
                "Couldn't download image to device"
            } finally {
                exportingPath = null
            }
            val adDismissed = CompletableDeferred<Unit>()
            activity?.let { adActivity ->
                InterstitialAdManager.showIfAvailable(adActivity) { adDismissed.complete(Unit) }
            } ?: adDismissed.complete(Unit)
            adDismissed.await()
            Toast.makeText(context, resultMessage, Toast.LENGTH_SHORT).show()
        }
    }

    val deviceExportPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingExportPath?.let { path ->
            if (granted) {
                exportFile(File(path))
            } else if (
                legacyPermissionRequested && activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            ) {
                Toast.makeText(context, "Enable storage permission in app settings to save to Downloads.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "Storage permission is needed to save to device Downloads", Toast.LENGTH_SHORT).show()
            }
        }
        pendingExportPath = null
    }

    fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT,
                    "Found this decoration idea on Decor Album! Browse and save ideas for your next event:\n" +
                        "https://play.google.com/store/apps/details?id=${context.packageName}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            shareReturnLauncher.launch(Intent.createChooser(shareIntent, "Share photo"))
            AnalyticsTracker.imageShared(context)
        } catch (e: Exception) {
            Log.e("DownloadDetailScreen", "Failed to share saved image ${file.absolutePath}", e)
            Toast.makeText(context, "Couldn't share image", Toast.LENGTH_SHORT).show()
        }
    }

    files.firstOrNull { it.absolutePath == fileToDeletePath }?.let { file ->
        AlertDialog(
            onDismissRequest = { fileToDeletePath = null },
            title = { Text("Remove from Saved?") },
            text = { Text("This only removes it from your device, not from the app's photo collection.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        LocalImageStore.deleteImage(file)
                        val currentPage = pagerState.currentPage
                        val updatedFiles = LocalImageStore.listDownloadedImages(context)
                        val targetPage = currentPage.coerceIn(0, updatedFiles.lastIndex.coerceAtLeast(0))
                        pagerState.requestScrollToPage(targetPage)
                        files = updatedFiles
                        fileToDeletePath = null
                        if (updatedFiles.isEmpty()) {
                            onBack()
                        }
                    }
                }) { Text("Remove", color = DestructiveCoral) }
            },
            dismissButton = {
                TextButton(onClick = { fileToDeletePath = null }) { Text("Cancel") }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(InkBackground)) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = currentImageScale <= 1.01f
        ) { page ->
            val file = files.getOrNull(page) ?: return@VerticalPager
            InteractiveImage(
                imageKey = file.absolutePath,
                isActive = page == pagerState.currentPage,
                modifier = Modifier.fillMaxSize(),
                onScaleChanged = { scale ->
                    if (page == pagerState.currentPage) currentImageScale = scale
                }
            ) { imageModifier ->
                AsyncImage(
                    model = file,
                    contentDescription = "Photo ${page + 1} of ${files.size}",
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier
                )
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(20.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 20.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(
                text = "${pagerState.currentPage + 1} of ${files.size}",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val selectedFile = files.getOrNull(pagerState.currentPage)
            IconButton(
                onClick = {
                    selectedFile?.let { file ->
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pendingExportPath = file.absolutePath
                            legacyPermissionRequested = true
                            permissionPrefs.edit().putBoolean("write_external_storage_requested", true).apply()
                            deviceExportPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            exportFile(file)
                        }
                    }
                },
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            ) {
                when {
                    selectedFile != null && selectedFile.absolutePath == exportingPath ->
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    selectedFile != null && selectedFile.absolutePath in exportedPaths ->
                        Icon(Icons.Filled.Check, contentDescription = "Downloaded to device", tint = MarigoldGold)
                    else -> Icon(Icons.Filled.Download, contentDescription = "Download to device", tint = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            IconButton(
                onClick = { selectedFile?.let { shareFile(it) } },
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Filled.Share, contentDescription = "Share photo", tint = Color.White)
            }
            Spacer(modifier = Modifier.height(10.dp))
            IconButton(
                onClick = { selectedFile?.let { fileToDeletePath = it.absolutePath } },
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove from Saved", tint = DestructiveCoral)
            }
        }
    }
}
