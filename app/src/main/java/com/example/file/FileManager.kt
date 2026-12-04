package com.example.file

import android.content.ContentUris
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.FileCategory
import com.example.model.ShareableFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class FileManager(private val context: Context) {

    suspend fun getFilesForCategory(category: FileCategory, query: String = ""): List<ShareableFile> =
        withContext(Dispatchers.IO) {
            val list = when (category) {
                FileCategory.ALL -> getAllCategorizedFiles()
                FileCategory.APP -> getInstalledApps()
                FileCategory.PHOTO -> getPhotos()
                FileCategory.VIDEO -> getVideos()
                FileCategory.AUDIO -> getAudioFiles()
                FileCategory.DOCUMENT -> getDocuments()
                FileCategory.DOWNLOAD -> getDownloads()
                FileCategory.ARCHIVE -> getArchives()
            }

            if (query.isBlank()) {
                list
            } else {
                list.filter { it.name.contains(query, ignoreCase = true) }
            }
        }

    suspend fun getCategoryCounts(): Map<FileCategory, Int> = withContext(Dispatchers.IO) {
        val photos = getPhotos().size
        val videos = getVideos().size
        val audio = getAudioFiles().size
        val apps = getInstalledApps().size
        val docs = getDocuments().size
        val downloads = getDownloads().size

        mapOf(
            FileCategory.PHOTO to photos,
            FileCategory.VIDEO to videos,
            FileCategory.AUDIO to audio,
            FileCategory.APP to apps,
            FileCategory.DOCUMENT to docs,
            FileCategory.DOWNLOAD to downloads
        )
    }

    private fun getAllCategorizedFiles(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        result.addAll(getPhotos().take(20))
        result.addAll(getVideos().take(15))
        result.addAll(getAudioFiles().take(20))
        result.addAll(getInstalledApps().take(20))
        result.addAll(getDocuments().take(20))
        return result.sortedByDescending { it.dateModified }
    }

    private fun getPhotos(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_MODIFIED
        )

        try {
            val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )

            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val name = it.getString(nameCol) ?: "Photo_$id.jpg"
                    val size = it.getLong(sizeCol)
                    val mime = it.getString(mimeCol) ?: "image/jpeg"
                    val date = it.getLong(dateCol) * 1000
                    val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                    if (size > 0) {
                        result.add(
                            ShareableFile(
                                id = "photo_$id",
                                name = name,
                                size = size,
                                mimeType = mime,
                                category = FileCategory.PHOTO,
                                uri = contentUri,
                                dateModified = date
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            // fallback
        }
        return result
    }

    private fun getVideos(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_MODIFIED
        )

        try {
            val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )

            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val name = it.getString(nameCol) ?: "Video_$id.mp4"
                    val size = it.getLong(sizeCol)
                    val mime = it.getString(mimeCol) ?: "video/mp4"
                    val date = it.getLong(dateCol) * 1000
                    val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

                    if (size > 0) {
                        result.add(
                            ShareableFile(
                                id = "video_$id",
                                name = name,
                                size = size,
                                mimeType = mime,
                                category = FileCategory.VIDEO,
                                uri = contentUri,
                                dateModified = date
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {}
        return result
    }

    private fun getAudioFiles(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED
        )

        try {
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )

            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val name = it.getString(nameCol) ?: "Audio_$id.mp3"
                    val size = it.getLong(sizeCol)
                    val mime = it.getString(mimeCol) ?: "audio/mpeg"
                    val date = it.getLong(dateCol) * 1000
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

                    if (size > 0) {
                        result.add(
                            ShareableFile(
                                id = "audio_$id",
                                name = name,
                                size = size,
                                mimeType = mime,
                                category = FileCategory.AUDIO,
                                uri = contentUri,
                                dateModified = date
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {}
        return result
    }

    private fun getInstalledApps(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        try {
            val pm = context.packageManager
            val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)

            for (pkg in packages) {
                val appInfo = pkg.applicationInfo ?: continue
                // Include user installed and updated system apps
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

                val sourceDir = appInfo.sourceDir
                if (!sourceDir.isNullOrEmpty()) {
                    val apkFile = File(sourceDir)
                    if (apkFile.exists()) {
                        val appLabel = pm.getApplicationLabel(appInfo).toString()
                        val size = apkFile.length()

                        result.add(
                            ShareableFile(
                                id = "app_${pkg.packageName}",
                                name = "$appLabel.apk",
                                size = size,
                                mimeType = "application/vnd.android.package-archive",
                                category = FileCategory.APP,
                                path = sourceDir,
                                packageName = pkg.packageName,
                                versionName = pkg.versionName ?: "1.0",
                                dateModified = apkFile.lastModified()
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {}
        return result.sortedBy { it.name.lowercase() }
    }

    private fun getDocuments(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )

        val selectionMimes = arrayOf(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain",
            "text/csv"
        )

        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} IN (${selectionMimes.joinToString(",") { "?" }})"

        try {
            val uri = MediaStore.Files.getContentUri("external")
            val cursor = context.contentResolver.query(
                uri,
                projection,
                selection,
                selectionMimes,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )

            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val name = it.getString(nameCol) ?: "Document_$id"
                    val size = it.getLong(sizeCol)
                    val mime = it.getString(mimeCol) ?: "application/pdf"
                    val date = it.getLong(dateCol) * 1000
                    val contentUri = ContentUris.withAppendedId(uri, id)

                    if (size > 0) {
                        result.add(
                            ShareableFile(
                                id = "doc_$id",
                                name = name,
                                size = size,
                                mimeType = mime,
                                category = FileCategory.DOCUMENT,
                                uri = contentUri,
                                dateModified = date
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {}
        return result
    }

    private fun getDownloads(): List<ShareableFile> {
        val result = mutableListOf<ShareableFile>()
        try {
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloadDir.exists() && downloadDir.isDirectory) {
                downloadDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.length() > 0) {
                        result.add(
                            ShareableFile(
                                id = "download_${file.name.hashCode()}",
                                name = file.name,
                                size = file.length(),
                                mimeType = getMimeTypeFromExtension(file.extension),
                                category = FileCategory.DOWNLOAD,
                                path = file.absolutePath,
                                dateModified = file.lastModified()
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {}
        return result.sortedByDescending { it.dateModified }
    }

    private fun getArchives(): List<ShareableFile> {
        return getDownloads().filter {
            it.name.endsWith(".zip", true) || it.name.endsWith(".rar", true) ||
                    it.name.endsWith(".7z", true) || it.name.endsWith(".tar.gz", true)
        }
    }

    private fun getMimeTypeFromExtension(ext: String): String {
        return when (ext.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "mp4", "mkv" -> "video/mp4"
            "mp3", "m4a", "wav" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> "application/octet-stream"
        }
    }
}
