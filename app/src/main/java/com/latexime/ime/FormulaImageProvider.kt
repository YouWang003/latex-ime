package com.latexime.ime

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * 极小的只读 ContentProvider，只服务于 [FormulaImageStore] 写进缓存目录的 PNG。
 *
 * 不依赖 androidx 的 FileProvider，所以整个工程零第三方运行时依赖。
 */
class FormulaImageProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val lowerMode = mode.lowercase()
        if ('w' in lowerMode || 't' in lowerMode || 'a' in lowerMode) {
            throw SecurityException("Read-only provider")
        }
        val file = resolveSafeFile(uri) ?: throw FileNotFoundException(uri.toString())
        if (!file.exists()) throw FileNotFoundException(file.name)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/png"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = resolveSafeFile(uri) ?: return null
        if (!file.exists()) return null

        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val resultCols = ArrayList<String>(cols.size)
        val resultValues = ArrayList<Any?>(cols.size)

        for (col in cols) {
            when (col) {
                OpenableColumns.DISPLAY_NAME -> {
                    resultCols.add(OpenableColumns.DISPLAY_NAME)
                    resultValues.add(file.name)
                }
                OpenableColumns.SIZE -> {
                    resultCols.add(OpenableColumns.SIZE)
                    resultValues.add(file.length())
                }
            }
        }

        val cursor = MatrixCursor(resultCols.toTypedArray(), 1)
        cursor.addRow(resultValues.toTypedArray())
        return cursor
    }

    private fun resolveSafeFile(uri: Uri): File? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (name.isEmpty() ||
            !name.endsWith(".png", ignoreCase = true) ||
            name.contains('/') ||
            name.contains('\\') ||
            name.contains("..")
        ) {
            return null
        }
        return try {
            val dir = File(ctx.cacheDir, FormulaImageStore.CACHE_DIR).canonicalFile
            val target = File(dir, name).canonicalFile
            val dirPrefix = dir.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
            if (target.path.startsWith(dirPrefix)) target else null
        } catch (_: Throwable) {
            null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
