package com.smarttech.socialvideodownloader.downloader.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.smarttech.socialvideodownloader.domain.model.MediaDestination
import com.smarttech.socialvideodownloader.utils.FilenameSanitizer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class SavedMediaResult(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

/**
 * Android Scoped Storage manager backed by MediaStore.
 *
 * Guarantees:
 * - No MANAGE_EXTERNAL_STORAGE or broad READ_MEDIA_* permissions.
 * - Uses IS_PENDING=1 on Android 10+ so incomplete files are never exposed in Gallery/Music.
 * - Verifies written byte count before committing and cleans up failed entries.
 * - Prevents filename collisions via safe unique naming.
 */
class MediaStorageManager(context: Context) {

    private val appContext = context.applicationContext

    val tempRootDir: File
        get() = File(appContext.cacheDir, "downloads_tmp").apply { mkdirs() }

    data class PartialFileStatus(
        val totalBytes: Long,
        val hasPartialFiles: Boolean
    )

    private fun resolveSafeChild(baseDir: File, childName: String): File {
        val baseCanonical = baseDir.canonicalFile
        val candidate = File(baseCanonical, childName).canonicalFile
        val basePrefix = baseCanonical.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        require(candidate.path.startsWith(basePrefix)) {
            "Path escapes allowed directory"
        }
        return candidate
    }

    fun getTaskTempDir(taskId: String): File {
        val safeName = "task_${taskId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        return resolveSafeChild(tempRootDir, safeName).apply { mkdirs() }
    }

    fun inspectTaskTempDir(taskId: String): PartialFileStatus {
        val safeName = "task_${taskId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        val dir = runCatching { resolveSafeChild(tempRootDir, safeName) }.getOrNull()
            ?: return PartialFileStatus(totalBytes = 0L, hasPartialFiles = false)
        if (!dir.isDirectory) return PartialFileStatus(totalBytes = 0L, hasPartialFiles = false)

        var totalBytes = 0L
        var hasPartials = false
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val len = file.length()
                if (len > 0L) {
                    totalBytes += len
                    hasPartials = true
                } else if (file.name.endsWith(".part") || file.name.endsWith(".ytdl")) {
                    hasPartials = true
                }
            }
        }
        return PartialFileStatus(totalBytes = totalBytes, hasPartialFiles = hasPartials)
    }

    fun deleteTaskTempDir(taskId: String) {
        val safeName = "task_${taskId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        val dir = runCatching { resolveSafeChild(tempRootDir, safeName) }.getOrNull() ?: return
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }

    fun getAvailableBytes(): Long {
        return try {
            val stat = StatFs(tempRootDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    fun hasSufficientStorage(estimatedBytes: Long?): Boolean {
        val safetyBuffer = 32L * 1024L * 1024L // 32 MB safety cushion
        val required = if (estimatedBytes != null && estimatedBytes > 0L) {
            // Double cushion if merging streams temporarily
            (estimatedBytes * 1.5).toLong() + safetyBuffer
        } else {
            safetyBuffer
        }
        return getAvailableBytes() >= required
    }

    fun saveToMediaStore(
        sourceFile: File,
        rawTitle: String,
        extension: String,
        qualityTag: String?,
        destination: MediaDestination
    ): Result<SavedMediaResult> = runCatching {
        require(sourceFile.isFile && sourceFile.length() > 0L) {
            "Source file missing or empty"
        }

        val mimeType = FilenameSanitizer.mimeTypeForExtension(extension)
        val fallbackPrefix = if (destination == MediaDestination.MUSIC) "audio" else "video"
        val desiredName = FilenameSanitizer.buildFileName(
            rawTitle = rawTitle,
            extension = extension,
            qualityTag = qualityTag,
            fallbackPrefix = fallbackPrefix
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveScopedMediaStore(sourceFile, desiredName, mimeType, destination)
        } else {
            saveLegacyAppMediaDir(sourceFile, desiredName, mimeType, destination)
        }
    }

    private fun saveScopedMediaStore(
        sourceFile: File,
        desiredName: String,
        mimeType: String,
        destination: MediaDestination
    ): SavedMediaResult {
        val resolver = appContext.contentResolver
        val collection = if (destination == MediaDestination.MUSIC) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativePath = if (destination == MediaDestination.MUSIC) {
            "${Environment.DIRECTORY_MUSIC}/$APP_FOLDER_NAME"
        } else {
            "${Environment.DIRECTORY_MOVIES}/$APP_FOLDER_NAME"
        }

        val existingNames = queryExistingNames(collection, relativePath)
        val finalDisplayName = FilenameSanitizer.resolveUniqueName(desiredName, existingNames)

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, finalDisplayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val insertedUri = resolver.insert(collection, values)
            ?: error("MediaStore failed to allocate destination URI")

        try {
            val expectedSize = sourceFile.length()
            var copiedBytes = 0L
            resolver.openOutputStream(insertedUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(DEFAULT_COPY_BUFFER)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        copiedBytes += read
                    }
                    out.flush()
                }
            } ?: error("Failed to open MediaStore output stream")

            check(copiedBytes > 0L && copiedBytes == expectedSize) {
                "Written byte count mismatch ($copiedBytes != $expectedSize)"
            }

            val commitValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(insertedUri, commitValues, null, null)

            return SavedMediaResult(
                uriString = insertedUri.toString(),
                displayName = finalDisplayName,
                mimeType = mimeType,
                sizeBytes = copiedBytes
            )
        } catch (t: Throwable) {
            // Never leave an incomplete entry behind in MediaStore
            runCatching { resolver.delete(insertedUri, null, null) }
            throw t
        }
    }

    private fun saveLegacyAppMediaDir(
        sourceFile: File,
        desiredName: String,
        mimeType: String,
        destination: MediaDestination
    ): SavedMediaResult {
        val envDir = if (destination == MediaDestination.MUSIC) {
            Environment.DIRECTORY_MUSIC
        } else {
            Environment.DIRECTORY_MOVIES
        }
        val targetDir = File(appContext.getExternalFilesDir(envDir), APP_FOLDER_NAME).apply { mkdirs() }
        val existing = targetDir.list()?.toSet().orEmpty()
        val finalName = FilenameSanitizer.resolveUniqueName(desiredName, existing)
        val outFile = File(targetDir, finalName)

        try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(outFile).use { out ->
                    input.copyTo(out, DEFAULT_COPY_BUFFER)
                    out.flush()
                }
            }
            check(outFile.isFile && outFile.length() == sourceFile.length()) {
                "Legacy copy size mismatch"
            }
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                outFile
            )
            return SavedMediaResult(
                uriString = uri.toString(),
                displayName = finalName,
                mimeType = mimeType,
                sizeBytes = outFile.length()
            )
        } catch (t: Throwable) {
            outFile.delete()
            throw t
        }
    }

    private fun queryExistingNames(collection: Uri, relativePath: String): Set<String> {
        val names = mutableSetOf<String>()
        val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("$relativePath%")
        runCatching {
            appContext.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    while (cursor.moveToNext()) {
                        cursor.getString(idx)?.let { names.add(it) }
                    }
                }
            }
        }
        return names
    }

    data class MediaUriCheckResult(
        val exists: Boolean,
        val sizeBytes: Long? = null,
        val displayName: String? = null
    )

    sealed class MediaRenameOutcome {
        data class Success(val newDisplayName: String, val newUriString: String) : MediaRenameOutcome()
        data class Failure(val reason: String) : MediaRenameOutcome()
    }

    fun verifyMediaUriExists(uriString: String?): MediaUriCheckResult {
        if (uriString.isNullOrBlank()) return MediaUriCheckResult(exists = false)
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme != "content") {
                return MediaUriCheckResult(exists = false)
            }
            val resolver = appContext.contentResolver
            var displayName: String? = null
            var sizeBytes: Long? = null
            var foundRow = false
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    foundRow = true
                    val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).takeIf { it > 0L }
                    }
                }
            }
            if (!foundRow) {
                return MediaUriCheckResult(exists = false)
            }
            // Confirm underlying descriptor can actually be opened (catches orphaned MediaStore entries)
            val canOpen = resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (sizeBytes == null && afd.length > 0L) sizeBytes = afd.length
                true
            } ?: false
            MediaUriCheckResult(
                exists = canOpen,
                sizeBytes = sizeBytes,
                displayName = displayName
            )
        } catch (_: Exception) {
            MediaUriCheckResult(exists = false)
        }
    }

    fun renameSavedMedia(
        uriString: String?,
        newBaseTitle: String,
        extension: String,
        destination: MediaDestination
    ): MediaRenameOutcome {
        if (uriString.isNullOrBlank()) {
            return MediaRenameOutcome.Failure("Missing media URI")
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return MediaRenameOutcome.Failure("Invalid media URI")
        if (uri.scheme != "content") {
            return MediaRenameOutcome.Failure("Unsupported URI scheme")
        }

        val cleanBase = FilenameSanitizer.sanitizeBaseName(
            newBaseTitle,
            fallbackPrefix = if (destination == MediaDestination.MUSIC) "audio" else "video"
        )
        val cleanExt = extension.trim().lowercase().trimStart('.').filter { it.isLetterOrDigit() }
            .ifEmpty { if (destination == MediaDestination.MUSIC) "m4a" else "mp4" }
        val desiredName = "$cleanBase.$cleanExt"

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                uri.authority == MediaStore.AUTHORITY
            ) {
                val relativePath = if (destination == MediaDestination.MUSIC) {
                    "${Environment.DIRECTORY_MUSIC}/$APP_FOLDER_NAME"
                } else {
                    "${Environment.DIRECTORY_MOVIES}/$APP_FOLDER_NAME"
                }
                val collection = if (destination == MediaDestination.MUSIC) {
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val existing = queryExistingNames(collection, relativePath)
                val finalName = FilenameSanitizer.resolveUniqueName(desiredName, existing)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                }
                val updated = appContext.contentResolver.update(uri, values, null, null)
                if (updated > 0) {
                    MediaRenameOutcome.Success(finalName, uri.toString())
                } else {
                    MediaRenameOutcome.Failure("MediaStore rejected rename")
                }
            } else {
                // FileProvider legacy app-private media directory
                val envDir = if (destination == MediaDestination.MUSIC) {
                    Environment.DIRECTORY_MUSIC
                } else {
                    Environment.DIRECTORY_MOVIES
                }
                val targetDir = File(appContext.getExternalFilesDir(envDir), APP_FOLDER_NAME)
                val currentName = uri.lastPathSegment?.substringAfterLast('/')
                    ?: return MediaRenameOutcome.Failure("Cannot resolve filename")
                val currentFile = runCatching { resolveSafeChild(targetDir, currentName) }
                    .getOrNull() ?: return MediaRenameOutcome.Failure("Invalid media path")
                if (!currentFile.exists()) {
                    return MediaRenameOutcome.Failure("File does not exist")
                }
                val existing = targetDir.list()?.toSet().orEmpty() - currentName
                val finalName = FilenameSanitizer.resolveUniqueName(desiredName, existing)
                val targetFile = runCatching { resolveSafeChild(targetDir, finalName) }
                    .getOrNull() ?: return MediaRenameOutcome.Failure("Invalid target path")
                if (currentFile.renameTo(targetFile)) {
                    val newUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        targetFile
                    )
                    MediaRenameOutcome.Success(finalName, newUri.toString())
                } else {
                    MediaRenameOutcome.Failure("Rename failed")
                }
            }
        } catch (e: Exception) {
            MediaRenameOutcome.Failure(e::class.java.simpleName)
        }
    }

    fun deleteSavedMedia(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(uriString)
            if (uri.scheme != "content") return false
            appContext.contentResolver.delete(uri, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    fun createOpenIntent(uriString: String, mimeType: String?): Intent? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if (uri.scheme != "content") return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createShareIntent(uriString: String, mimeType: String?, title: String): Intent? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if (uri.scheme != "content") return null
        val share = Intent(Intent.ACTION_SEND).apply {
            type = mimeType ?: "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(share, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun cleanupOrphanTempDirs(activeTaskIds: Set<String>, maxAgeMs: Long = 24L * 60L * 60L * 1000L): Int {
        val now = System.currentTimeMillis()
        var deletedCount = 0
        tempRootDir.listFiles()?.forEach { file ->
            if (!file.isDirectory || !file.name.startsWith("task_")) return@forEach
            val rawId = file.name.removePrefix("task_")
            val isActive = activeTaskIds.any { it.replace(Regex("[^a-zA-Z0-9_-]"), "_") == rawId }
            if (!isActive && (now - file.lastModified()) > maxAgeMs) {
                if (file.deleteRecursively()) deletedCount++
            }
        }
        return deletedCount
    }

    companion object {
        const val APP_FOLDER_NAME = "SocialVideoDownloader"
        private const val DEFAULT_COPY_BUFFER = 64 * 1024
    }
}
