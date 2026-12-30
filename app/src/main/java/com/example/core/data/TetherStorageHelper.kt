package com.example.core.data

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class TetherSaveResult(
    val localFile: File,
    val displayName: String,
    val width: Int,
    val height: Int,
    val sizeKb: Int,
    val mimeType: String,
    val savedToGallery: Boolean,
    val isRaw: Boolean,
)

/**
 * Crash-proof, zero-permission Scoped Storage helper for tethered camera photos.
 * Always writes safely to app cache first, then optionally exports to MediaStore (API 29+)
 * using explicit try/catch so storage errors can NEVER crash the app or kill USB streaming.
 */
object TetherStorageHelper {

    fun getTetherCacheDir(context: Context): File =
        File(context.filesDir, "tether").apply { mkdirs() }

    /**
     * Step 1 (fast, local): Move/copy temp transfer file into persistent app cache
     * and inspect image bounds without decoding the full 33–61MP bitmap into RAM.
     */
    fun persistToLocalCache(
        context: Context,
        tempFile: File,
        originalFileName: String,
        objectFormat: Int,
    ): TetherSaveResult? {
        return try {
            if (!tempFile.exists() || tempFile.length() <= 0L) return null
            val cleanName = sanitizeFileName(originalFileName, objectFormat)
            val ext = cleanName.substringAfterLast('.', "jpg").lowercase()
            val isRaw = ext in setOf("arw", "sr2", "srf", "cr2", "cr3", "nef", "dng", "raw")
            val mimeType = when (ext) {
                "png" -> "image/png"
                "heic", "heif", "hif" -> "image/heif"
                "arw", "sr2", "srf" -> "image/x-sony-arw"
                "cr2", "cr3", "nef", "dng", "raw" -> "application/octet-stream"
                else -> "image/jpeg"
            }

            val dir = getTetherCacheDir(context)
            val uniqueLocalName = "${System.currentTimeMillis()}_$cleanName"
            val destFile = File(dir, uniqueLocalName)
            val moved = tempFile.renameTo(destFile)
            if (!moved) {
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                runCatching { tempFile.delete() }
            }

            if (!destFile.exists() || destFile.length() <= 0L) return null

            var width = 0
            var height = 0
            if (!isRaw) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(destFile.absolutePath, opts)
                    width = opts.outWidth.coerceAtLeast(0)
                    height = opts.outHeight.coerceAtLeast(0)
                }
            }

            val sizeKb = ((destFile.length() + 512L) / 1024L).toInt().coerceAtLeast(1)
            TetherSaveResult(
                localFile = destFile,
                displayName = cleanName,
                width = width,
                height = height,
                sizeKb = sizeKb,
                mimeType = mimeType,
                savedToGallery = false,
                isRaw = isRaw,
            )
        } catch (_: Throwable) {
            runCatching { tempFile.delete() }
            null
        }
    }

    /**
     * Step 2 (async background): Export cached file into phone Gallery / Downloads via MediaStore.
     */
    fun exportToGallery(context: Context, cached: TetherSaveResult): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (!cached.localFile.exists() || cached.localFile.length() <= 0L) return false
        return try {
            val resolver = context.contentResolver
            val (collection, relPath) = if (cached.isRaw) {
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_DOWNLOADS}/CineLink Tether"
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                    "${Environment.DIRECTORY_PICTURES}/CineLink Tether"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, cached.displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, cached.mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val uri = resolver.insert(collection, values) ?: return false
            try {
                val out = resolver.openOutputStream(uri) ?: run {
                    runCatching { resolver.delete(uri, null, null) }
                    return false
                }
                out.use { output ->
                    FileInputStream(cached.localFile).use { input ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                true
            } catch (_: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun sanitizeFileName(raw: String, format: Int): String {
        val cleaned = raw.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")
        if (cleaned.isNotEmpty() && cleaned.contains('.')) return cleaned
        val ext = when (format) {
            0xB101 -> "ARW"
            0x3812 -> "HIF"
            0x380B -> "PNG"
            else -> "JPG"
        }
        val base = cleaned.ifEmpty { "DSC_${System.currentTimeMillis() % 100000}" }
        return "$base.$ext"
    }
}
