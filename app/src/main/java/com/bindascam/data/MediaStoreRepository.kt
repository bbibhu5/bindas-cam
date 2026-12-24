package com.bindascam.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.bindascam.domain.model.ColorGradeConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves JPEGs, PNG depth sidecars, non-destructive JSON grading recipes, and exported `.cube`
 * LUT files into Android MediaStore (`DCIM/BindasCam` & `Documents/BindasCam`).
 */
@Singleton
class MediaStoreRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Saves a final JPEG photo to `DCIM/BindasCam` and optionally writes a JSON edit recipe sidecar. */
    suspend fun saveJpegPhoto(
        bitmap: Bitmap,
        modeTag: String,
        recipe: ColorGradeConfig? = null,
        quality: Int = 95
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "BINDAS_${modeTag.uppercase(Locale.US)}_$stamp.jpg"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/BindasCam")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed for $fileName")

            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            } ?: error("Cannot open MediaStore stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }

            if (recipe != null) {
                runCatching {
                    val sidecarDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "recipes")
                    sidecarDir.mkdirs()
                    File(sidecarDir, "${fileName.removeSuffix(".jpg")}.bindas.json").writeText(recipe.toJson())
                }
            }
            uri
        }
    }

    /** Saves a Portrait depth map sidecar PNG alongside captured photos. */
    suspend fun saveDepthSidecarPng(depthBitmap: Bitmap, baseTag: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val fileName = "BINDAS_${baseTag}_DEPTH_$stamp.png"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/BindasCam/Depth")
                    }
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Depth sidecar insert failed")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    depthBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                uri
            }
        }

    /** Exports a `.cube` LUT file to app external documents (`BindasCam/LUTs`). */
    suspend fun exportCubeLutFile(name: String, cubeContent: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "LUTs")
                dir.mkdirs()
                val safe = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val file = File(dir, "$safe.cube")
                FileOutputStream(file).use { it.write(cubeContent.toByteArray(Charsets.UTF_8)) }
                file
            }
        }
}
