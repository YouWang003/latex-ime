package com.latexime.ime

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * 把公式 PNG 落地，并返回一个可以放进剪贴板或分享 Intent 的 content:// URI。
 *
 * 优先写进系统相册（MediaStore），这样微信 / QQ 从剪贴板取图时一定能读到；
 * Android 10 以下或相册写入失败时，回退到应用缓存目录 + 自带的
 * [FormulaImageProvider]。
 */
object FormulaImageStore {

    const val CACHE_DIR = "formula_clipboard"
    private const val MAX_MEDIA_KEEP = 10
    private val fileSeq = AtomicInteger(0)

    fun publish(
        context: Context,
        bitmap: Bitmap,
        keepGalleryHistory: Boolean = false
    ): Uri? {
        val name = "latex_${System.currentTimeMillis()}_${fileSeq.incrementAndGet()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mediaStore(context, bitmap, name, keepGalleryHistory)?.let { return it }
        }
        return cacheFile(context, bitmap, name)
    }

    private fun mediaStore(
        context: Context,
        bitmap: Bitmap,
        name: String,
        keepGalleryHistory: Boolean
    ): Uri? {
        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/LaTeXIme"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            insertedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            val out = resolver.openOutputStream(insertedUri)
            if (out == null) {
                runCatching { resolver.delete(insertedUri, null, null) }
                return null
            }
            out.use { stream ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                if (!ok) {
                    runCatching { resolver.delete(insertedUri, null, null) }
                    return null
                }
            }
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(insertedUri, done, null, null)
            if (!keepGalleryHistory) {
                pruneOldMediaStoreEntries(resolver, insertedUri)
            }
            insertedUri
        } catch (_: Throwable) {
            insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
            null
        }
    }

    private fun pruneOldMediaStoreEntries(
        resolver: android.content.ContentResolver,
        latestUri: Uri
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val latestId = runCatching { ContentUris.parseId(latestUri) }.getOrNull()
            val projection = arrayOf(MediaStore.Images.Media._ID)
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? AND " +
                "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("${Environment.DIRECTORY_PICTURES}/LaTeXIme%", "latex_%")
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"

            val staleIds = ArrayList<Long>()
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                var kept = 0
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    if (kept < MAX_MEDIA_KEEP) {
                        kept++
                    } else if (latestId == null || id != latestId) {
                        staleIds.add(id)
                    }
                }
            }

            for (id in staleIds) {
                val target = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                runCatching { resolver.delete(target, null, null) }
            }
        }
    }

    private fun cacheFile(context: Context, bitmap: Bitmap, name: String): Uri? {
        var file: File? = null
        return try {
            val dir = File(context.cacheDir, CACHE_DIR)
            if (!dir.exists() && !dir.mkdirs()) return null
            val target = File(dir, name)
            file = target
            val ok = FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!ok) {
                runCatching { target.delete() }
                return null
            }
            // 只保留最近 8 张，避免缓存无限增长
            dir.listFiles()
                ?.filter { it != target }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(7)
                ?.forEach { it.delete() }
            Uri.parse("content://${context.packageName}.formula/$name")
        } catch (_: Throwable) {
            runCatching { file?.delete() }
            null
        }
    }
}
