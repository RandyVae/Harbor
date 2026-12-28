package com.junkfood.seal.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.annotation.CheckResult
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import java.io.File
import okhttp3.internal.closeQuietly

const val AUDIO_REGEX = "\\.(mp3|aac|opus|m4a|flac|wav|ogg|oga)$"
const val IMAGE_REGEX = "\\.(jpg|jpeg|png|webp|avif|heic|heif)$"
const val GIF_REGEX = "\\.gif$"
const val THUMBNAIL_REGEX = "\\.(jpg|png)$"
const val SUBTITLE_REGEX = "\\.(lrc|vtt|srt|ass|json3|srv.|ttml)$"
private const val PRIVATE_DIRECTORY_SUFFIX = ".Harbor"

object FileUtil {
    enum class MediaCategory {
        VIDEO,
        AUDIO,
        IMAGE,
        GIF,
    }

    private val AUDIO_EXT_REGEX = Regex(AUDIO_REGEX, RegexOption.IGNORE_CASE)
    private val IMAGE_EXT_REGEX = Regex(IMAGE_REGEX, RegexOption.IGNORE_CASE)
    private val GIF_EXT_REGEX = Regex(GIF_REGEX, RegexOption.IGNORE_CASE)

    private val EXTENSION_MIME_TYPES =
        mapOf(
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "png" to "image/png",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "avif" to "image/avif",
            "heic" to "image/heic",
            "heif" to "image/heic",
            "mp4" to "video/mp4",
            "m4v" to "video/mp4",
            "mkv" to "video/x-matroska",
            "webm" to "video/webm",
            "mov" to "video/quicktime",
            "avi" to "video/x-msvideo",
            "ts" to "video/mp2t",
            "3gp" to "video/3gpp",
            "mp3" to "audio/mpeg",
            "m4a" to "audio/mp4",
            "aac" to "audio/aac",
            "opus" to "audio/ogg",
            "ogg" to "audio/ogg",
            "oga" to "audio/ogg",
            "flac" to "audio/flac",
            "wav" to "audio/wav",
        )

    fun classifyMediaPath(path: String): MediaCategory {
        val clean = path.substringBefore('?').substringBefore('#')
        return when {
            GIF_EXT_REGEX.containsMatchIn(clean) -> MediaCategory.GIF
            IMAGE_EXT_REGEX.containsMatchIn(clean) -> MediaCategory.IMAGE
            AUDIO_EXT_REGEX.containsMatchIn(clean) -> MediaCategory.AUDIO
            else -> MediaCategory.VIDEO
        }
    }

    internal fun resolveMimeTypeForPath(path: String, fallbackResolverType: String? = null): String {
        val fileName = path.substringBefore('?').substringBefore('#').substringAfterLast('/', path)
        val ext = fileName.substringAfterLast('.', "").lowercase()
        EXTENSION_MIME_TYPES[ext]?.let { return it }
        if (ext.isNotEmpty()) {
            runCatching { MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext) }
                .getOrNull()
                ?.let { return it }
        }
        return fallbackResolverType
            ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: "*/*"
    }

    fun openFileFromResult(downloadResult: Result<List<String>>) {
        val filePaths = downloadResult.getOrNull()
        if (filePaths.isNullOrEmpty()) return
        openFile(filePaths.first()) {
            ToastUtil.makeToastSuspend(context.getString(R.string.file_unavailable))
        }
    }

    inline fun openFile(path: String, onFailureCallback: (Throwable) -> Unit) =
        path
            .runCatching {
                createIntentForOpeningFile(this)?.run { context.startActivity(this) }
                    ?: throw Exception()
            }
            .onFailure { onFailureCallback(it) }

    private fun resolveFileUri(path: String?): Uri? {
        if (path.isNullOrBlank()) return null

        return path
            .runCatching {
                DocumentFile.fromSingleUri(context, Uri.parse(path)).run {
                    if (this?.exists() == true) {
                        this.uri
                    } else if (File(this@runCatching).exists()) {
                        FileProvider.getUriForFile(
                            context,
                            context.getFileProvider(),
                            File(this@runCatching),
                        )
                    } else null
                }
            }
            .getOrNull()
    }

    private fun resolveMimeType(path: String, uri: Uri): String {
        val resolverType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val displayName =
            if (path.startsWith("content://")) {
                runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull() ?: path
            } else {
                path
            }
        return resolveMimeTypeForPath(displayName, resolverType)
    }

    fun createIntentForOpeningFile(path: String?): Intent? {
        val uri = resolveFileUri(path) ?: return null
        val mimeType = resolveMimeType(path!!, uri)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createIntentForSharingFile(path: String?): Intent? {
        val uri = resolveFileUri(path) ?: return null
        val mimeType = resolveMimeType(path!!, uri)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun Context.getFileProvider() = "$packageName.provider"

    fun String.getFileSize(): Long =
        this.run {
            val length = File(this).length()
            if (length == 0L) DocumentFile.fromSingleUri(context, Uri.parse(this))?.length() ?: 0L
            else length
        }

    fun String.getFileName(): String =
        this.run {
            File(this).nameWithoutExtension.ifEmpty {
                DocumentFile.fromSingleUri(context, Uri.parse(this))?.name ?: "video"
            }
        }

    fun deleteFile(path: String) =
        path.runCatching {
            if (!File(path).delete()) DocumentFile.fromSingleUri(context, Uri.parse(this))?.delete()
        }

    @CheckResult
    fun scanFileToMediaLibraryPostDownload(title: String, downloadDir: String): List<String> =
        File(downloadDir)
            .walkTopDown()
            .filter { it.isFile && it.absolutePath.contains(title) }
            .map { it.absolutePath }
            .toMutableList()
            .apply {
                MediaScannerConnection.scanFile(context, this.toList().toTypedArray(), null, null)
                removeAll {
                    it.contains(Regex(THUMBNAIL_REGEX)) || it.contains(Regex(SUBTITLE_REGEX))
                }
            }

    fun scanDownloadDirectoryToMediaLibrary(downloadDir: String) =
        File(downloadDir)
            .walkTopDown()
            .filter { it.isFile }
            .map { it.absolutePath }
            .run {
                MediaScannerConnection.scanFile(context, this.toList().toTypedArray(), null, null)
            }

    @CheckResult
    fun moveFilesToSdcard(tempPath: File, sdcardUri: String): Result<List<String>> {
        val uriList = mutableListOf<String>()
        val destDir =
            Uri.parse(sdcardUri).run {
                DocumentsContract.buildDocumentUriUsingTree(
                    this,
                    DocumentsContract.getTreeDocumentId(this),
                )
            }
        var allCopied = true
        val res =
            tempPath.runCatching {
                walkTopDown().forEach {
                    if (it.isDirectory) return@forEach
                    val mimeType =
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension) ?: "*/*"

                    val destUri =
                        DocumentsContract.createDocument(
                            context.contentResolver,
                            destDir,
                            mimeType,
                            it.name,
                        )
                    if (destUri == null) {
                        allCopied = false
                        return@forEach
                    }

                    val outputStream = context.contentResolver.openOutputStream(destUri)
                    if (outputStream == null) {
                        allCopied = false
                        return@forEach
                    }
                    it.inputStream().use { input ->
                        outputStream.use { output -> input.copyTo(output) }
                    }
                    uriList.add(destUri.toString())
                }
                check(allCopied && uriList.isNotEmpty()) {
                    "Could not copy all downloaded files to the SD card."
                }
                uriList
            }
        if (res.isSuccess) {
            tempPath.deleteRecursively()
        }
        return res
    }

    fun clearStagingDir(downloadDir: File): Int {
        var count = 0
        val stagingDir = File(downloadDir, ".harbor-x-staging")
        if (stagingDir.exists()) {
            stagingDir.walkBottomUp().forEach {
                if (it.isFile && it.delete()) count++ else if (it.isDirectory) it.delete()
            }
        }
        return count
    }

    fun clearConfigTempFiles(configDir: File): Int {
        var count = 0
        configDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("config") && file.name.endsWith(".txt")) {
                if (file.delete()) count++
            }
        }
        return count
    }

    fun clearTempFiles(downloadDir: File): Int {
        var count = clearStagingDir(downloadDir)
        downloadDir.walkTopDown().forEach {
            if (it.isFile && !it.isHidden) {
                if (it.delete()) count++
            }
        }
        return count
    }

    fun Context.getConfigDirectory(): File = cacheDir

    fun Context.getConfigFile(suffix: String = "") = File(getConfigDirectory(), "config$suffix.txt")

    fun Context.getCookiesFile(): File =
        File(filesDir, "cookies").apply { mkdirs() }.let { File(it, "cookies.txt") }

    fun getExternalTempDir() =
        File(getExternalDownloadDirectory(), "tmp").apply {
            mkdirs()
            createEmptyFile(".nomedia")
        }

    fun Context.getSdcardTempDir(child: String?): File =
        getExternalTempDir().run { child?.let { resolve(it) } ?: this }

    fun Context.getArchiveFile(): File = filesDir.createEmptyFile("archive.txt").getOrThrow()

    fun Context.getInternalTempDir() = File(filesDir, "tmp")

    internal fun getExternalDownloadDirectoryPath(): String =
        File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Harbor",
            )
            .absolutePath

    internal fun getExternalDownloadDirectory() =
        File(getExternalDownloadDirectoryPath()).also { it.mkdirs() }

    internal fun getExternalPrivateDownloadDirectory() =
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            PRIVATE_DIRECTORY_SUFFIX,
        )

    fun File.createEmptyFile(fileName: String): Result<File> =
        this.runCatching {
                mkdirs()
                resolve(fileName).apply { this@apply.createNewFile() }
            }
            .onFailure { it.printStackTrace() }

    fun writeContentToFile(content: String, file: File): File = file.apply { writeText(content) }

    fun getRealPath(treeUri: Uri): String {
        val path: String = treeUri.path.toString()
        Log.d(TAG, path)
        if (!path.contains("primary:")) {
            ToastUtil.makeToast("This directory is not supported")
            return getExternalDownloadDirectory().absolutePath
        }
        val last: String = path.split("primary:").last()
        return Environment.getExternalStorageDirectory().absolutePath + "/$last"
    }

    private const val TAG = "FileUtil"
}
