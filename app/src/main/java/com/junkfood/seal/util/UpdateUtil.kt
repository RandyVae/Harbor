package com.junkfood.seal.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import com.junkfood.seal.util.FileUtil.getFileProvider
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.updateLong
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import java.io.IOException
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

object UpdateUtil {

    const val isReleaseChannelConfigured = true

    private const val OWNER = "RandyVae"
    private const val REPO = "Harbor"
    private const val ARM64 = "arm64-v8a"
    private const val ARM32 = "armeabi-v7a"
    private const val X86 = "x86"
    private const val X64 = "x86_64"
    private const val TAG = "UpdateUtil"
    private val KNOWN_ABIS = listOf(ARM64, ARM32, X64, X86)

    private val client = NetworkUtil.sharedClient
    private val requestForLatestRelease =
        Request.Builder()
            .url("https://api.github.com/repos/${OWNER}/${REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Harbor-Android")
            .build()

    private val requestForReleases =
        Request.Builder()
            .url("https://api.github.com/repos/${OWNER}/${REPO}/releases")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Harbor-Android")
            .build()

    private const val ytdlpNightlyBuildRelease =
        "https://api.github.com/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"

    private val jsonFormat = Json { ignoreUnknownKeys = true }

    suspend fun updateYtDlp(): YoutubeDL.UpdateStatus? =
        withContext(Dispatchers.IO) {
            val channel =
                when (YT_DLP_UPDATE_CHANNEL.getInt()) {
                    YT_DLP_NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
                    else -> YoutubeDL.UpdateChannel.STABLE
                }

            App.ensureRuntimeReady()
            App.withYtDlpWriteLock {
                YoutubeDL.getInstance()
                    .updateYoutubeDL(appContext = context, updateChannel = channel)
                    .also {
                        if (it == YoutubeDL.UpdateStatus.DONE) {
                            YoutubeDL.getInstance().version(context)?.let {
                                PreferenceUtil.encodeString(YT_DLP_VERSION, it)
                            }
                        }
                        val now = System.currentTimeMillis()
                        YT_DLP_UPDATE_TIME.updateLong(now)
                    }
            }
        }

    internal fun Release.parsedVersion(): Version {
        val fromTag = tagName.toVersion()
        return if (fromTag != EMPTY_VERSION) fromTag else name.toVersion()
    }

    internal fun selectLatestRelease(releases: List<Release>, stableOnly: Boolean): Release? =
        releases
            .asSequence()
            .filter { it.draft != true }
            .filter { !stableOnly || (it.preRelease != true && it.parsedVersion() is Version.Stable) }
            .filter { it.parsedVersion() != EMPTY_VERSION }
            .filter { release ->
                release.assets?.any { asset ->
                    asset.name?.endsWith(".apk", ignoreCase = true) == true &&
                        !asset.browserDownloadUrl.isNullOrBlank()
                } == true
            }
            .maxByOrNull { it.parsedVersion() }

    private fun String.containsAbiToken(abi: String): Boolean =
        Regex("(^|[-.])${Regex.escape(abi)}([-.]|$)", RegexOption.IGNORE_CASE).containsMatchIn(this)

    internal fun selectReleaseAsset(release: Release, supportedAbis: List<String>): AssetsItem? {
        val apkAssets =
            release.assets.orEmpty().filter {
                it.name?.endsWith(".apk", ignoreCase = true) == true &&
                    !it.browserDownloadUrl.isNullOrBlank()
            }
        if (apkAssets.isEmpty()) return null
        for (abi in supportedAbis) {
            apkAssets.firstOrNull { it.name!!.containsAbiToken(abi) }?.let { return it }
        }
        return apkAssets.firstOrNull { asset ->
            KNOWN_ABIS.none { abi -> asset.name!!.containsAbiToken(abi) }
        }
    }

    private fun getLatestRelease(): Release =
        client.newCall(requestForReleases).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("GitHub API HTTP ${response.code}")
            }
            val bodyString = response.body.string()
            val releaseList = jsonFormat.decodeFromString<List<Release>>(bodyString)
            val stableOnly = UPDATE_CHANNEL.getInt() == STABLE
            selectLatestRelease(releaseList, stableOnly = stableOnly)
                ?: throw IOException("No matching Harbor release found")
        }

    fun checkForUpdate(context: Context = App.context): Release? {
        if (!isReleaseChannelConfigured) return null
        val currentVersion = context.getCurrentVersion()
        val latestRelease = getLatestRelease()
        val latestVersion = latestRelease.parsedVersion()
        return if (currentVersion < latestVersion) latestRelease else null
    }

    private fun Context.getCurrentVersion(): Version =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager
                .getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                .versionName
                .toVersion()
        } else {
            packageManager.getPackageInfo(packageName, 0).versionName.toVersion()
        }

    private fun Context.getLatestApk() = File(getExternalFilesDir("apk"), "latest.apk")

    fun installLatestApk(context: Context = App.context) =
        context.run {
            kotlin
                .runCatching {
                    val contentUri =
                        FileProvider.getUriForFile(this, getFileProvider(), getLatestApk())
                    val intent =
                        Intent(Intent.ACTION_VIEW).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            setDataAndType(contentUri, "application/vnd.android.package-archive")
                        }
                    startActivity(intent)
                }
                .onFailure { throwable: Throwable ->
                    throwable.printStackTrace()
                    ToastUtil.makeToast(R.string.app_update_failed)
                }
        }

    suspend fun deleteOutdatedApk(context: Context = App.context) =
        context.runCatching {
            val apkFile = getLatestApk()
            if (apkFile.exists()) {
                val apkVersion =
                    context.packageManager
                        .getPackageArchiveInfo(apkFile.absolutePath, 0)
                        ?.versionName
                        .toVersion()
                if (apkVersion <= context.getCurrentVersion()) {
                    apkFile.delete()
                }
            }
        }

    suspend fun downloadApk(
        context: Context = App.context,
        release: Release,
    ): Flow<DownloadStatus> =
        withContext(Dispatchers.IO) {
            val destFile = context.getLatestApk()
            if (destFile.exists()) {
                val apkVersion =
                    context.packageManager
                        .getPackageArchiveInfo(destFile.absolutePath, 0)
                        ?.versionName
                        .toVersion()

                Log.d(TAG, apkVersion.toString())

                if (apkVersion >= release.parsedVersion()) {
                    return@withContext flow<DownloadStatus> {
                        emit(DownloadStatus.Finished(destFile))
                    }
                }
            }

            val targetUrl =
                selectReleaseAsset(release, Build.SUPPORTED_ABIS.toList())?.browserDownloadUrl
                    ?: return@withContext emptyFlow()
            destFile.parentFile?.mkdirs()
            val request =
                Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Harbor-Android")
                    .build()
            downloadFileWithProgress(context, request, destFile)
        }

    private fun downloadFileWithProgress(
        context: Context,
        request: Request,
        saveFile: File,
    ): Flow<DownloadStatus> =
        flow {
                emit(DownloadStatus.Progress(0))
                val partFile = File(saveFile.parentFile, "${saveFile.name}.part")
                var finished = false
                try {
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code}")
                        }
                        val body = response.body
                        val totalBytes = body.contentLength()
                        body.byteStream().use { inputStream ->
                            partFile.outputStream().use { outputStream ->
                                val data = ByteArray(64 * 1024)
                                var progressBytes = 0L

                                while (true) {
                                    val bytes = inputStream.read(data)
                                    if (bytes == -1) break
                                    outputStream.write(data, 0, bytes)
                                    progressBytes += bytes
                                    if (totalBytes > 0L) {
                                        emit(
                                            DownloadStatus.Progress(
                                                percent =
                                                    ((progressBytes * 100L) / totalBytes)
                                                        .toInt()
                                                        .coerceIn(0, 100)
                                            )
                                        )
                                    }
                                }

                                if (totalBytes > 0L) {
                                    check(progressBytes == totalBytes) {
                                        "Incomplete APK download ($progressBytes / $totalBytes)"
                                    }
                                } else {
                                    check(progressBytes > 0L) { "Empty APK response" }
                                }
                            }
                        }
                    }

                    check(
                        context.packageManager.getPackageArchiveInfo(partFile.absolutePath, 0) !=
                            null
                    ) {
                        "Downloaded file is not a valid APK"
                    }
                    if (saveFile.exists()) saveFile.delete()
                    check(partFile.renameTo(saveFile)) { "Failed to finalize APK file" }
                    finished = true
                    emit(DownloadStatus.Finished(saveFile))
                } finally {
                    if (!finished) {
                        partFile.delete()
                    }
                }
            }
            .flowOn(Dispatchers.IO)
            .distinctUntilChanged()

    @Serializable
    data class Release(
        @SerialName("html_url") val htmlUrl: String? = null,
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        val draft: Boolean? = null,
        @SerialName("prerelease") val preRelease: Boolean? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        val assets: List<AssetsItem>? = null,
        val body: String? = null,
    )

    @Serializable
    data class AssetsItem(
        val name: String? = null,
        @SerialName("content_type") val contentType: String? = null,
        val size: Long? = null,
        @SerialName("download_count") val downloadCount: Int? = null,
        @SerialName("created_at") val createdAt: String? = null,
        @SerialName("updated_at") val updatedAt: String? = null,
        @SerialName("browser_download_url") val browserDownloadUrl: String? = null,
    )

    sealed class DownloadStatus {
        object NotYet : DownloadStatus()

        data class Progress(val percent: Int) : DownloadStatus()

        data class Finished(val file: File) : DownloadStatus()
    }

    private val pattern = Pattern.compile("""v?(\d+)\.(\d+)\.(\d+)(-(\w+)\.(\d+))?""")
    private val EMPTY_VERSION = Version.Stable()

    fun String?.toVersion(): Version =
        this?.run {
            val matcher = pattern.matcher(this)
            if (matcher.find()) {
                val major = matcher.group(1)?.toInt() ?: 0
                val minor = matcher.group(2)?.toInt() ?: 0
                val patch = matcher.group(3)?.toInt() ?: 0
                val buildNumber = matcher.group(6)?.toInt() ?: 0
                when (matcher.group(5)) {
                    "alpha" -> Version.Alpha(major, minor, patch, buildNumber)
                    "beta" -> Version.Beta(major, minor, patch, buildNumber)
                    "rc" -> Version.ReleaseCandidate(major, minor, patch, buildNumber)
                    else -> Version.Stable(major, minor, patch)
                }
            } else EMPTY_VERSION
        } ?: EMPTY_VERSION

    sealed class Version(val major: Int, val minor: Int, val patch: Int, val build: Int = 0) :
        Comparable<Version> {
        companion object {
            // private const val ABI = 1L
            private const val BUILD = 10L
            private const val VARIANT = 100L
            private const val PATCH = 10_000L
            private const val MINOR = 1_000_000L
            private const val MAJOR = 100_000_000L

            private const val STABLE = VARIANT * 4
            private const val ALPHA = VARIANT * 1
            private const val BETA = VARIANT * 2
            private const val RELEASE_CANDIDATE = VARIANT * 3
        }

        abstract fun toVersionName(): String

        abstract fun toNumber(): Long

        class Alpha(
            versionMajor: Int = 0,
            versionMinor: Int = 0,
            versionPatch: Int = 0,
            versionBuild: Int = 0,
        ) : Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-alpha.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + ALPHA
        }

        class Beta(versionMajor: Int, versionMinor: Int, versionPatch: Int, versionBuild: Int) :
            Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-beta.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + BETA
        }

        class ReleaseCandidate(
            versionMajor: Int,
            versionMinor: Int,
            versionPatch: Int,
            versionBuild: Int,
        ) : Version(versionMajor, versionMinor, versionPatch, versionBuild) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}-rc.$build"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + RELEASE_CANDIDATE
        }

        class Stable(versionMajor: Int = 0, versionMinor: Int = 0, versionPatch: Int = 0) :
            Version(versionMajor, versionMinor, versionPatch) {
            override fun toVersionName(): String = "${major}.${minor}.${patch}"

            override fun toNumber(): Long =
                major * MAJOR + minor * MINOR + patch * PATCH + build * BUILD + STABLE
            // Prioritize stable versions

        }

        override operator fun compareTo(other: Version): Int =
            this.toNumber().compareTo(other.toNumber())
    }
}
