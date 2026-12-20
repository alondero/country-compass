package com.countrycompass.app.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Serves the downloaded update APK to Android's package installer through a content URI.
 * The provider is private; access is granted per-URI with FLAG_GRANT_READ_URI_PERMISSION.
 */
class UpdateApkProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = ApkInstaller.APK_MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Updates are read-only")
        val context = context ?: throw FileNotFoundException("No context")
        val file = fileForUri(context, uri)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val context = context ?: return null
        val file = try {
            fileForUri(context, uri)
        } catch (e: FileNotFoundException) {
            return null
        }
        val columns: Array<String> = if (projection.isNullOrEmpty()) {
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        } else {
            Array(projection.size) { projection[it] }
        }
        return MatrixCursor(columns).apply {
            addRow(
                columns.map { column ->
                    when (column) {
                        OpenableColumns.DISPLAY_NAME -> file.name
                        OpenableColumns.SIZE -> file.length()
                        else -> null
                    }
                },
            )
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val DIR_NAME = "updates"
        private const val AUTHORITY_SUFFIX = ".updates"

        fun updateDir(context: Context): File = File(context.cacheDir, DIR_NAME)

        fun uriForFile(context: Context, file: File): Uri {
            val canonicalFile = file.canonicalFile
            val root = updateDir(context).canonicalFile
            if (canonicalFile.parentFile != root) {
                throw IllegalArgumentException("Update APK must be inside ${root.path}")
            }
            return Uri.Builder()
                .scheme("content")
                .authority(context.packageName + AUTHORITY_SUFFIX)
                .appendPath(canonicalFile.name)
                .build()
        }

        private fun fileForUri(context: Context, uri: Uri): File {
            val segments = uri.pathSegments
            if (segments.size != 1) throw FileNotFoundException("Invalid update URI")
            val name = segments.single()
            if (name == "." || name == ".." || name.contains('/') || name.contains('\\')) {
                throw FileNotFoundException("Invalid update file name")
            }
            val root = updateDir(context).canonicalFile
            val file = File(root, name).canonicalFile
            if (file.parentFile != root || !file.isFile) {
                throw FileNotFoundException("Update APK not found")
            }
            return file
        }
    }
}
