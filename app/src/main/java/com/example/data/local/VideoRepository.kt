package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private val Context.settingsDataStore by preferencesDataStore(name = "facevoice_prefs")

class VideoRepository(
    private val context: Context,
    private val dao: VideoProjectDao
) {
    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("app_language")
    }

    val allVideos: Flow<List<VideoProjectEntity>> = dao.getAllProjects()

    val languageCode: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_LANGUAGE] ?: "bn"
    }

    suspend fun setLanguageCode(code: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_LANGUAGE] = code
        }
    }

    suspend fun getVideoById(id: Long): VideoProjectEntity? = dao.getById(id)

    suspend fun saveVideoProject(
        title: String,
        videoFile: File,
        sourceBitmap: Bitmap,
        durationMs: Long,
        aspectRatio: String
    ): Long = withContext(Dispatchers.IO) {
        val thumbDir = File(context.filesDir, "thumbs").apply { mkdirs() }
        val thumbFile = File(thumbDir, "thumb_${System.currentTimeMillis()}.jpg")
        val maxDim = 420f
        val scale = minOf(maxDim / sourceBitmap.width.coerceAtLeast(1), maxDim / sourceBitmap.height.coerceAtLeast(1), 1f)
        val tw = (sourceBitmap.width * scale).toInt().coerceAtLeast(1)
        val th = (sourceBitmap.height * scale).toInt().coerceAtLeast(1)
        val thumbBmp = Bitmap.createScaledBitmap(sourceBitmap, tw, th, true)
        FileOutputStream(thumbFile).use { out ->
            thumbBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        if (thumbBmp !== sourceBitmap) thumbBmp.recycle()

        dao.insert(
            VideoProjectEntity(
                title = title,
                videoPath = videoFile.absolutePath,
                thumbnailPath = thumbFile.absolutePath,
                durationMs = durationMs,
                aspectRatio = aspectRatio
            )
        )
    }

    suspend fun deleteVideoProject(project: VideoProjectEntity) = withContext(Dispatchers.IO) {
        runCatching { File(project.videoPath).delete() }
        runCatching { File(project.thumbnailPath).delete() }
        dao.deleteById(project.id)
    }

    suspend fun saveVideoToDeviceGallery(videoPath: String): Boolean = withContext(Dispatchers.IO) {
        val src = File(videoPath)
        if (!src.exists()) return@withContext false

        return@withContext runCatching {
            val resolver = context.contentResolver
            val fileName = "KAJOLKHAN_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/KAJOLKHAN")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val destUri = resolver.insert(collection, values) ?: return@runCatching false
            resolver.openOutputStream(destUri)?.use { out ->
                src.inputStream().use { inp -> inp.copyTo(out) }
            } ?: return@runCatching false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(destUri, doneValues, null, null)
            }
            true
        }.getOrDefault(false)
    }

    fun buildShareIntent(videoPath: String): Intent? {
        val file = File(videoPath)
        if (!file.exists()) return null
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
