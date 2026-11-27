package com.nandi.srctenthouse.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.util.UUID
import kotlin.math.max

object LocalImageStore {
    private const val FOLDER_NAME = "downloads"
    private const val SHARE_FOLDER_NAME = "shared_images"
    private const val DEVICE_FOLDER_NAME = "Decor Album"
    private const val CONNECT_TIMEOUT_MILLIS = 15_000
    private const val READ_TIMEOUT_MILLIS = 30_000
    private const val COPY_BUFFER_SIZE = 32 * 1024
    private const val TEMP_FILE_SUFFIX = ".part"
    private const val SHARE_MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    private const val SHARE_MAX_SIZE_BYTES = 50L * 1024 * 1024

    private data class DownloadResult(val file: File, val mimeType: String)
    private class FileLock(val mutex: Mutex = Mutex(), var users: Int = 0)

    private val lockMapGuard = Any()
    private val fileLocks = mutableMapOf<String, FileLock>()

    internal var connectionFactory: (URL) -> URLConnection = { it.openConnection() }
    internal var downloadsDirectoryOverride: File? = null
    internal var shareDirectoryOverride: File? = null

    private fun downloadsDir(context: Context): File =
        (downloadsDirectoryOverride ?: File(context.filesDir, FOLDER_NAME)).apply { mkdirs() }

    private fun shareDir(context: Context): File =
        (shareDirectoryOverride ?: File(context.cacheDir, SHARE_FOLDER_NAME)).apply { mkdirs() }

    private fun sanitizeFileName(fileName: String): String {
        require(fileName.isNotBlank() && ".." !in fileName) { "Invalid file name" }
        val sanitized = fileName.replace("/", "").replace("\\", "")
        require(sanitized.isNotBlank()) { "Invalid file name" }
        return sanitized
    }

    private suspend fun <T> withFileLock(file: File, block: suspend () -> T): T {
        val key = file.absoluteFile.normalize().path
        val entry = synchronized(lockMapGuard) {
            fileLocks.getOrPut(key) { FileLock() }.also { it.users++ }
        }
        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(lockMapGuard) {
                entry.users--
                if (entry.users == 0 && fileLocks[key] === entry) fileLocks.remove(key)
            }
        }
    }

    private suspend fun copyCancellable(input: InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        output.flush()
    }

    private fun mimeType(contentType: String?, fileName: String): String {
        contentType?.substringBefore(';')?.trim()?.takeIf { it.startsWith("image/", ignoreCase = true) }
            ?.let { return it.lowercase() }
        return when (File(fileName).extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "avif" -> "image/avif"
            "heic", "heif" -> "image/heic"
            "jpeg", "jpg" -> "image/jpeg"
            else -> "image/jpeg"
        }
    }

    private fun mimeTypeForFile(file: File): String {
        val detectedType = try {
            file.inputStream().buffered().use { URLConnection.guessContentTypeFromStream(it) }
        } catch (_: IOException) {
            null
        }
        return mimeType(detectedType, file.name)
    }

    private suspend fun fetchToFile(url: String, target: File): DownloadResult = withFileLock(target) {
        if (target.isFile) return@withFileLock DownloadResult(target, mimeType(null, target.name))

        val temporaryFile = File(target.parentFile, target.name + TEMP_FILE_SUFFIX)
        var connection: URLConnection? = null
        try {
            target.parentFile?.mkdirs()
            temporaryFile.delete()
            connection = connectionFactory(URL(url)).apply {
                connectTimeout = CONNECT_TIMEOUT_MILLIS
                readTimeout = READ_TIMEOUT_MILLIS
                useCaches = true
            }
            if (connection is HttpURLConnection) {
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) throw IOException("Image request failed with HTTP $responseCode")
            }
            val resolvedMimeType = mimeType(connection.contentType, target.name)
            connection.getInputStream().use { input ->
                temporaryFile.outputStream().buffered(COPY_BUFFER_SIZE).use { output ->
                    copyCancellable(input, output)
                }
            }
            currentCoroutineContext().ensureActive()
            if (!temporaryFile.renameTo(target)) throw IOException("Couldn't finalize image download")
            DownloadResult(target, resolvedMimeType)
        } catch (error: Throwable) {
            temporaryFile.delete()
            throw error
        } finally {
            (connection as? HttpURLConnection)?.disconnect()
        }
    }

    suspend fun downloadImage(context: Context, url: String, fileName: String): File =
        withContext(Dispatchers.IO) {
            val safeName = sanitizeFileName(fileName)
            fetchToFile(url, File(downloadsDir(context), safeName)).file
        }

    suspend fun exportToDeviceDownloads(context: Context, url: String, fileName: String): Uri =
        withContext(Dispatchers.IO) {
            val safeName = sanitizeFileName(fileName)
            val downloadedFile = File(downloadsDir(context), safeName)
            if (downloadedFile.isFile) {
                exportFileToDeviceDownloads(context, downloadedFile, safeName, mimeTypeForFile(downloadedFile))
            } else {
                val temporaryExportFile = File(shareDir(context), "export_${UUID.randomUUID()}.jpg")
                try {
                    val result = fetchToFile(url, temporaryExportFile)
                    exportFileToDeviceDownloads(context, result.file, safeName, result.mimeType)
                } finally {
                    temporaryExportFile.delete()
                }
            }
        }

    suspend fun exportSavedFileToDeviceDownloads(context: Context, file: File): Uri =
        withContext(Dispatchers.IO) {
            val safeName = sanitizeFileName(file.name)
            exportFileToDeviceDownloads(context, file, safeName, mimeTypeForFile(file))
        }

    private suspend fun exportFileToDeviceDownloads(
        context: Context,
        sourceFile: File,
        fileName: String,
        contentMimeType: String
    ): Uri {
        val source = sourceFile.inputStream().buffered()
        try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, contentMimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/$DEVICE_FOLDER_NAME"
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                } else {
                    @Suppress("DEPRECATION")
                    val directory = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        DEVICE_FOLDER_NAME
                    ).apply { mkdirs() }
                    put(MediaStore.MediaColumns.DATA, File(directory, fileName).absolutePath)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Couldn't create a file in Downloads")

            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IOException("Couldn't open the destination file")
                output.buffered(COPY_BUFFER_SIZE).use { copyCancellable(source, it) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    resolver.update(uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null)
                }
                return uri
            } catch (error: Throwable) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                throw error
            }
        } finally {
            source.close()
        }
    }

    suspend fun listDownloadedImages(context: Context): List<File> = withContext(Dispatchers.IO) {
        downloadsDir(context).listFiles()
            ?.asSequence()
            ?.filter { it.isFile && !it.name.endsWith(TEMP_FILE_SUFFIX, ignoreCase = true) }
            ?.filter { it.extension.lowercase() in IMAGE_EXTENSIONS }
            ?.map { it to it.lastModified() }
            ?.sortedWith(compareByDescending<Pair<File, Long>> { it.second }.thenBy { it.first.name })
            ?.map { it.first }
            ?.toList()
            ?: emptyList()
    }

    suspend fun isDownloaded(context: Context, fileName: String): Boolean = withContext(Dispatchers.IO) {
        File(downloadsDir(context), sanitizeFileName(fileName)).isFile
    }

    suspend fun removeDownloadedImage(context: Context, fileName: String): Boolean = withContext(Dispatchers.IO) {
        File(downloadsDir(context), sanitizeFileName(fileName)).delete()
    }

    suspend fun deleteImage(file: File): Boolean = withContext(Dispatchers.IO) {
        file.delete()
    }

    // Reuses a saved copy when available; otherwise it stores a temporary share copy outside the Saved tab.
    suspend fun getShareableFile(context: Context, imageUrl: String, photoId: String): File =
        withContext(Dispatchers.IO) {
            val safePhotoId = sanitizeFileName(photoId)
            val downloadedFileName = sanitizeFileName("decor_${safePhotoId}.jpg")
            val alreadyDownloaded = File(downloadsDir(context), downloadedFileName)
            if (alreadyDownloaded.isFile) return@withContext alreadyDownloaded

            val file = File(shareDir(context), sanitizeFileName("share_${safePhotoId}.jpg"))
            fetchToFile(imageUrl, file)
            file.setLastModified(System.currentTimeMillis())
            cleanupShareCache(file.parentFile, file)
            file
        }

    private fun cleanupShareCache(directory: File?, keepFile: File) {
        try {
            val files = directory?.listFiles()?.filter { it.isFile && !it.name.endsWith(TEMP_FILE_SUFFIX) }
                ?: return
            val now = System.currentTimeMillis()
            files.filter { it != keepFile && now - it.lastModified() > SHARE_MAX_AGE_MILLIS }.forEach { it.delete() }
            val remaining = directory.listFiles()?.filter { it.isFile && !it.name.endsWith(TEMP_FILE_SUFFIX) }
                .orEmpty().sortedBy { it.lastModified() }
            var totalBytes = remaining.sumOf { it.length() }
            for (file in remaining.filter { it != keepFile }) {
                if (totalBytes <= SHARE_MAX_SIZE_BYTES) break
                val size = file.length()
                if (file.delete()) totalBytes = max(0L, totalBytes - size)
            }
        } catch (_: Exception) {
        }
    }

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic", "heif")
}
