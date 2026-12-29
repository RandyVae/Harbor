package com.junkfood.seal.util

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.OPEN_READONLY
import android.media.MediaCodecList
import android.media.MediaScannerConnection
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import androidx.annotation.CheckResult
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.audioDownloadDir
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.App.Companion.videoDownloadDir
import com.junkfood.seal.BuildConfig
import com.junkfood.seal.Downloader
import com.junkfood.seal.Downloader.onProcessEnded
import com.junkfood.seal.Downloader.onProcessStarted
import com.junkfood.seal.Downloader.onTaskEnded
import com.junkfood.seal.Downloader.onTaskError
import com.junkfood.seal.Downloader.onTaskStarted
import com.junkfood.seal.Downloader.toNotificationId
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.ui.page.settings.network.Cookie
import com.junkfood.seal.util.FileUtil.getArchiveFile
import com.junkfood.seal.util.FileUtil.getConfigFile
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.junkfood.seal.util.FileUtil.getExternalTempDir
import com.junkfood.seal.util.FileUtil.getFileName
import com.junkfood.seal.util.FileUtil.getSdcardTempDir
import com.junkfood.seal.util.FileUtil.moveFilesToSdcard
import com.junkfood.seal.util.PreferenceUtil.COOKIE_HEADER
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.getInt
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

object DownloadUtil {

    private val xMediaClient =
        NetworkUtil.sharedClient.newBuilder().callTimeout(45, TimeUnit.SECONDS).build()
    private val xMediaCalls = ConcurrentHashMap<String, Call>()

    object CookieScheme {
        const val NAME = "name"
        const val VALUE = "value"
        const val SECURE = "is_secure"
        const val EXPIRY = "expires_utc"
        const val HOST = "host_key"
        const val PATH = "path"
    }

    internal val jsonFormat = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private const val TAG = "DownloadUtil"

    const val BASENAME = "%(title).200B"

    const val EXTENSION = ".%(ext)s"

    private const val ID = "[%(id)s]"

    private const val X_VIDEO_FORMAT_SELECTOR = "bv*+ba/b"

    private const val X_VIDEO_FILENAME_MAX_LENGTH = 120

    private const val BILIBILI_HTTP_CHUNK_SIZE = "10M"

    // Leave byte room for the status ID, separate audio, fragment and .part suffixes.
    private const val X_BASENAME = "%(title).96B"
    private const val X_PATH_MARKER = "HarborFile="

    private val xMediaOutputLock = Any()

    private const val CLIP_TIMESTAMP = "%(section_start)d-%(section_end)d"

    const val OUTPUT_TEMPLATE_DEFAULT = BASENAME + EXTENSION

    const val OUTPUT_TEMPLATE_ID = "$BASENAME $ID$EXTENSION"

    private const val OUTPUT_TEMPLATE_CLIPS = "$BASENAME [$CLIP_TIMESTAMP]$EXTENSION"

    private const val OUTPUT_TEMPLATE_CHAPTERS =
        "chapter:$BASENAME/%(section_number)d - %(section_title).200B$EXTENSION"

    private const val OUTPUT_TEMPLATE_SPLIT = "$BASENAME/$OUTPUT_TEMPLATE_DEFAULT"

    private const val PLAYLIST_TITLE_SUBDIRECTORY_PREFIX = "%(playlist)s/"

    private const val CROP_ARTWORK_COMMAND =
        """--ppa "ffmpeg: -c:v mjpeg -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\"""""

    @CheckResult
    fun getPlaylistOrVideoInfo(
        playlistURL: String,
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<YoutubeDLInfo> =
        YoutubeDL.runCatching {
            App.ensureRuntimeReady()
            val normalizedUrl =
                if (isBilibiliUrl(playlistURL)) {
                    BilibiliMediaResolver.resolveCanonicalUrl(
                        playlistURL,
                        proxyEnabled = downloadPreferences.proxy,
                        proxyUrl = downloadPreferences.proxyUrl,
                    )
                } else {
                    normalizeBilibiliUrl(playlistURL)
                }
            ToastUtil.makeToastSuspend(context.getString(R.string.fetching_playlist_info))
            val request = YoutubeDLRequest(normalizedUrl)
            with(request) {
                //            addOption("--compat-options", "no-youtube-unavailable-videos")
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("-o", BASENAME)
                addOption("-R", "3")
                addOption("--socket-timeout", "15")
                downloadPreferences.run {
                    if (extractAudio) {
                        addOption("-x")
                    }
                    applyFormatSorter(this, toFormatSorter())
                    if (proxy) {
                        enableProxy(proxyUrl)
                    }
                    if (forceIpv4) {
                        addOption("-4")
                    }
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                }
            }
            App.withYtDlpReadLock { execute(request, normalizedUrl) }.out.run {
                val playlistInfo = jsonFormat.decodeFromString<PlaylistResult>(this)
                if (playlistInfo.type != "playlist") {
                    jsonFormat.decodeFromString<VideoInfo>(this)
                } else playlistInfo
            }
        }

    @CheckResult
    private fun getVideoInfo(
        request: YoutubeDLRequest,
        taskKey: String? = null,
    ): Result<VideoInfo> =
        request.runCatching {
            App.ensureRuntimeReady()
            val response: YoutubeDLResponse =
                App.withYtDlpReadLock { YoutubeDL.getInstance().execute(request, taskKey, null) }
            jsonFormat.decodeFromString(response.out)
        }

    @CheckResult
    fun fetchVideoInfoFromUrl(
        url: String,
        playlistIndex: Int? = null,
        taskKey: String? = null,
        preferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ): Result<VideoInfo> {
        with(preferences) {
            val normalizedUrl =
                if (isBilibiliUrl(url)) {
                    BilibiliMediaResolver.resolveCanonicalUrl(
                        url,
                        proxyEnabled = proxy,
                        proxyUrl = proxyUrl,
                    )
                } else {
                    normalizeBilibiliUrl(url)
                }
            val request =
                YoutubeDLRequest(normalizedUrl).apply {
                    addOption(
                        "-o",
                        if (XMediaResolver.isXStatusUrl(normalizedUrl)) X_BASENAME else BASENAME,
                    )
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    if (extractAudio) {
                        addOption("-x")
                    }
                    applyFormatSorter(this@with, toFormatSorter())
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                    if (proxy) {
                        enableProxy(proxyUrl)
                    }
                    if (forceIpv4) {
                        addOption("-4")
                    }
                    /*            if (debug) {
                        addOption("-v")
                    }*/
                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                        if (!autoTranslatedSubtitles) {
                            addOption("--extractor-args", "youtube:skip=translated_subs")
                        }
                    }
                    if (playlistIndex != null) {
                        addOption("--playlist-items", playlistIndex)
                        addOption("--dump-json")
                    } else {
                        addOption("--dump-single-json")
                        addOption("--no-playlist")
                    }
                    addOption("-R", "3")
                    addOption("--no-warnings")
                    addOption("--socket-timeout", "15")
                }
            return getVideoInfo(request, taskKey)
        }
    }

    @Serializable
    data class DownloadPreferences(
        val extractAudio: Boolean,
        val createThumbnail: Boolean,
        val downloadPlaylist: Boolean,
        val subdirectoryExtractor: Boolean,
        val subdirectoryPlaylistTitle: Boolean,
        val commandDirectory: String,
        val downloadSubtitle: Boolean,
        val embedSubtitle: Boolean,
        val keepSubtitle: Boolean,
        val subtitleLanguage: String,
        val autoSubtitle: Boolean,
        val autoTranslatedSubtitles: Boolean,
        val convertSubtitle: Int,
        val concurrentFragments: Int,
        val sponsorBlock: Boolean,
        val sponsorBlockCategory: String,
        val cookies: Boolean,
        val aria2c: Boolean,
        val useCustomAudioPreset: Boolean,
        val audioFormat: Int,
        val audioQuality: Int,
        val convertAudio: Boolean,
        val formatSorting: Boolean,
        val sortingFields: String,
        val audioConvertFormat: Int,
        val videoFormat: Int,
        val formatIdString: String,
        val videoResolution: Int,
        val privateMode: Boolean,
        val rateLimit: Boolean,
        val maxDownloadRate: String,
        val privateDirectory: Boolean,
        val cropArtwork: Boolean,
        val sdcard: Boolean,
        val sdcardUri: String,
        val embedThumbnail: Boolean,
        val videoClips: List<VideoClip>,
        val splitByChapter: Boolean,
        val debug: Boolean,
        val proxy: Boolean,
        val proxyUrl: String,
        val newTitle: String,
        val userAgentString: String,
        val outputTemplate: String,
        val useDownloadArchive: Boolean,
        val embedMetadata: Boolean,
        val restrictFilenames: Boolean,
        val supportAv1HardwareDecoding: Boolean,
        val forceIpv4: Boolean,
        val mergeAudioStream: Boolean,
        val mergeToMkv: Boolean,
    ) {
        companion object {
            val EMPTY =
                DownloadPreferences(
                    extractAudio = false,
                    createThumbnail = false,
                    downloadPlaylist = false,
                    subdirectoryExtractor = false,
                    subdirectoryPlaylistTitle = false,
                    commandDirectory = "",
                    downloadSubtitle = false,
                    embedSubtitle = false,
                    keepSubtitle = false,
                    subtitleLanguage = "",
                    autoSubtitle = false,
                    autoTranslatedSubtitles = false,
                    convertSubtitle = 0,
                    concurrentFragments = 0,
                    sponsorBlock = false,
                    sponsorBlockCategory = "",
                    cookies = false,
                    aria2c = false,
                    audioFormat = 0,
                    audioQuality = 0,
                    convertAudio = false,
                    formatSorting = false,
                    sortingFields = "",
                    audioConvertFormat = 0,
                    videoFormat = 0,
                    formatIdString = "",
                    videoResolution = 0,
                    privateMode = false,
                    rateLimit = false,
                    maxDownloadRate = "",
                    privateDirectory = false,
                    cropArtwork = false,
                    sdcard = false,
                    sdcardUri = "",
                    embedThumbnail = false,
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = false,
                    proxy = false,
                    proxyUrl = "",
                    newTitle = "",
                    userAgentString = "",
                    outputTemplate = "",
                    useDownloadArchive = false,
                    embedMetadata = false,
                    restrictFilenames = false,
                    supportAv1HardwareDecoding = false,
                    forceIpv4 = false,
                    mergeAudioStream = false,
                    mergeToMkv = false,
                    useCustomAudioPreset = false,
                )

            fun createFromPreferences(): DownloadPreferences {
                val downloadSubtitle = SUBTITLE.getBoolean()
                val embedSubtitle = EMBED_SUBTITLE.getBoolean()
                return DownloadPreferences(
                    extractAudio = EXTRACT_AUDIO.getBoolean(),
                    createThumbnail = THUMBNAIL.getBoolean(),
                    downloadPlaylist = PLAYLIST.getBoolean(),
                    subdirectoryExtractor = SUBDIRECTORY_EXTRACTOR.getBoolean(),
                    subdirectoryPlaylistTitle = SUBDIRECTORY_PLAYLIST_TITLE.getBoolean(),
                    commandDirectory = COMMAND_DIRECTORY.getString(),
                    downloadSubtitle = downloadSubtitle,
                    embedSubtitle = embedSubtitle,
                    keepSubtitle = KEEP_SUBTITLE_FILES.getBoolean(),
                    subtitleLanguage = SUBTITLE_LANGUAGE.getString(),
                    autoSubtitle = AUTO_SUBTITLE.getBoolean(),
                    autoTranslatedSubtitles = AUTO_TRANSLATED_SUBTITLES.getBoolean(),
                    convertSubtitle = CONVERT_SUBTITLE.getInt(),
                    concurrentFragments = CONCURRENT.getInt(),
                    sponsorBlock = SPONSORBLOCK.getBoolean(),
                    sponsorBlockCategory = PreferenceUtil.getSponsorBlockCategories(),
                    cookies = COOKIES.getBoolean(),
                    aria2c = ARIA2C.getBoolean(),
                    useCustomAudioPreset = USE_CUSTOM_AUDIO_PRESET.getBoolean(),
                    audioFormat = AUDIO_FORMAT.getInt(),
                    audioQuality = AUDIO_QUALITY.getInt(),
                    convertAudio = AUDIO_CONVERT.getBoolean(),
                    formatSorting = FORMAT_SORTING.getBoolean(),
                    sortingFields = SORTING_FIELDS.getString(),
                    audioConvertFormat = PreferenceUtil.getAudioConvertFormat(),
                    videoFormat = PreferenceUtil.getVideoFormat(),
                    formatIdString = "",
                    videoResolution = PreferenceUtil.getVideoResolution(),
                    privateMode = PRIVATE_MODE.getBoolean(),
                    rateLimit = RATE_LIMIT.getBoolean(),
                    maxDownloadRate = PreferenceUtil.getMaxDownloadRate(),
                    privateDirectory = PRIVATE_DIRECTORY.getBoolean(),
                    cropArtwork = CROP_ARTWORK.getBoolean(),
                    sdcard = SDCARD_DOWNLOAD.getBoolean(),
                    sdcardUri = SDCARD_URI.getString(),
                    embedThumbnail = EMBED_THUMBNAIL.getBoolean(),
                    videoClips = emptyList(),
                    splitByChapter = false,
                    debug = DEBUG.getBoolean(),
                    proxy = PROXY.getBoolean(),
                    proxyUrl = PROXY_URL.getString(),
                    newTitle = "",
                    userAgentString =
                        USER_AGENT_STRING.run { if (USER_AGENT.getBoolean()) getString() else "" },
                    outputTemplate = OUTPUT_TEMPLATE.getString(),
                    useDownloadArchive = DOWNLOAD_ARCHIVE.getBoolean(),
                    embedMetadata = EMBED_METADATA.getBoolean(),
                    restrictFilenames = RESTRICT_FILENAMES.getBoolean(),
                    supportAv1HardwareDecoding = checkIfAv1HardwareAccelerated(),
                    forceIpv4 = FORCE_IPV4.getBoolean(),
                    mergeAudioStream = false,
                    mergeToMkv =
                        (downloadSubtitle && embedSubtitle) || MERGE_OUTPUT_MKV.getBoolean(),
                )
            }
        }
    }

    private fun YoutubeDLRequest.enableCookies(userAgentString: String): YoutubeDLRequest =
        this.addOption("--cookies", context.getCookiesFile().absolutePath).apply {
            if (userAgentString.isNotEmpty()) {
                addOption("--add-header", "User-Agent:$userAgentString")
            }
        }

    private fun YoutubeDLRequest.enableProxy(proxyUrl: String): YoutubeDLRequest =
        this.addOption("--proxy", proxyUrl)

    private fun YoutubeDLRequest.useDownloadArchive(): YoutubeDLRequest =
        this.addOption("--download-archive", context.getArchiveFile().absolutePath)

    @CheckResult
    fun getCookieListFromDatabase(): Result<List<Cookie>> = runCatching {
        CookieManager.getInstance().run {
            if (!hasCookies()) throw Exception("There is no cookies in the database!")
            flush()
        }
        SQLiteDatabase.openDatabase(
                context.dataDir.resolve("app_webview/Default/Cookies").absolutePath,
                null,
                OPEN_READONLY,
            )
            .use { db ->
                val projection =
                    arrayOf(
                        CookieScheme.HOST,
                        CookieScheme.EXPIRY,
                        CookieScheme.PATH,
                        CookieScheme.NAME,
                        CookieScheme.VALUE,
                        CookieScheme.SECURE,
                    )
                val cookieList = mutableListOf<Cookie>()
                db.query("cookies", projection, null, null, null, null, null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val expiry = cursor.getLong(cursor.getColumnIndexOrThrow(CookieScheme.EXPIRY))
                        val name = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.NAME))
                        val value = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.VALUE))
                        val path = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.PATH))
                        val secure = cursor.getLong(cursor.getColumnIndexOrThrow(CookieScheme.SECURE)) == 1L
                        val hostKey = cursor.getString(cursor.getColumnIndexOrThrow(CookieScheme.HOST))
                        if (hostKey.isNullOrBlank()) continue

                        val host = if (!hostKey.startsWith('.')) ".$hostKey" else hostKey
                        cookieList.add(
                            Cookie(
                                domain = host,
                                name = name,
                                value = value,
                                path = path,
                                secure = secure,
                                expiry = expiry,
                            )
                        )
                    }
                }
                cookieList
            }
    }

    fun List<Cookie>.toCookiesFileContent(): String =
        this.fold(StringBuilder(COOKIE_HEADER)) { acc, cookie ->
                acc.append(cookie.toNetscapeCookieString()).append("\n")
            }
            .toString()

    fun getCookiesContentFromDatabase(): Result<String> =
        getCookieListFromDatabase().mapCatching { it.toCookiesFileContent() }

    private fun YoutubeDLRequest.enableAria2c(): YoutubeDLRequest =
        this.addOption("--downloader", "libaria2c.so")

    private fun YoutubeDLRequest.addOptionsForVideoDownloads(
        downloadPreferences: DownloadPreferences,
        isXStatusUrl: Boolean,
    ): YoutubeDLRequest =
        this.apply {
            downloadPreferences.run {
                addOption("--add-metadata")
                addOption("--no-embed-info-json")
                if (formatIdString.isNotEmpty()) {
                    addOption("-f", formatIdString)
                    if (mergeAudioStream) {
                        addOption("--audio-multistreams")
                    }
                } else {
                    xVideoFormatSelector(isXStatusUrl, formatIdString)?.let { selector ->
                        addOption("-f", selector)
                    }
                    applyFormatSorter(this, toFormatSorter())
                }
                if (downloadSubtitle) {
                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                        if (!autoTranslatedSubtitles) {
                            addOption("--extractor-args", "youtube:skip=translated_subs")
                        }
                    }
                    subtitleLanguage
                        .takeIf { it.isNotEmpty() }
                        ?.let { addOption("--sub-langs", it) }
                    if (embedSubtitle) {
                        addOption("--embed-subs")
                        if (keepSubtitle) {
                            addOption("--write-subs")
                        }
                    } else {
                        addOption("--write-subs")
                    }
                    when (convertSubtitle) {
                        CONVERT_ASS -> addOption("--convert-subs", "ass")
                        CONVERT_SRT -> addOption("--convert-subs", "srt")
                        CONVERT_VTT -> addOption("--convert-subs", "vtt")
                        CONVERT_LRC -> addOption("--convert-subs", "lrc")
                        else -> {}
                    }
                }
                if (mergeToMkv) {
                    addOption("--remux-video", "mkv")
                    addOption("--merge-output-format", "mkv")
                } else {
                    xVideoMergeOutputFormat(isXStatusUrl, mergeToMkv)?.let { outputFormat ->
                        addOption("--merge-output-format", outputFormat)
                    }
                }
                if (embedThumbnail) {
                    addOption("--embed-thumbnail")
                }
                if (videoClips.isEmpty()) addOption("--embed-chapters")
            }
        }

    // X often exposes audio and video as separate HLS formats, so its default must request both.
    internal fun xVideoFormatSelector(isXStatusUrl: Boolean, selectedFormat: String): String? =
        if (isXStatusUrl) selectedFormat.ifBlank { X_VIDEO_FORMAT_SELECTOR } else null

    internal fun xVideoFilenameLimit(isXStatusUrl: Boolean): Int? =
        if (isXStatusUrl) X_VIDEO_FILENAME_MAX_LENGTH else null

    internal fun xVideoMergeOutputFormat(isXStatusUrl: Boolean, mergeToMkv: Boolean): String? =
        if (!isXStatusUrl) null else if (mergeToMkv) "mkv" else "mp4"

    internal fun xVideoConcurrentFragments(isXStatusUrl: Boolean, configuredFragments: Int): Int =
        if (isXStatusUrl) 1 else configuredFragments

    internal fun isBilibiliRequest(
        url: String,
        extractorKey: String? = null,
        webpageUrl: String? = null,
    ): Boolean =
        isBilibiliUrl(url) ||
            webpageUrl?.let(::isBilibiliUrl) == true ||
            extractorKey?.startsWith("bili", ignoreCase = true) == true

    internal fun bilibiliHttpChunkSize(isBilibiliRequest: Boolean): String? =
        if (isBilibiliRequest) BILIBILI_HTTP_CHUNK_SIZE else null

    internal fun shouldUseAria2c(aria2cEnabled: Boolean, isBilibiliRequest: Boolean): Boolean =
        aria2cEnabled && !isBilibiliRequest

    @CheckResult
    private fun DownloadPreferences.toAudioFormatSorter(): String =
        this.run {
            if (!useCustomAudioPreset) return@run ""
            val format =
                when (audioFormat) {
                    M4A -> "acodec:aac"
                    OPUS -> "acodec:opus"
                    else -> ""
                }
            val quality =
                when (audioQuality) {
                    HIGH -> "abr~192"
                    MEDIUM -> "abr~128"
                    LOW -> "abr~64"
                    else -> ""
                }
            return@run connectWithDelimiter(format, quality, delimiter = ",")
        }

    @CheckResult
    private fun DownloadPreferences.toVideoFormatSorter(): String =
        this.run {
            val format =
                when (videoFormat) {
                    FORMAT_COMPATIBILITY -> "proto,vcodec:h264,ext"
                    FORMAT_QUALITY ->
                        if (supportAv1HardwareDecoding) {
                            "vcodec:av01"
                        } else {
                            "vcodec:vp9.2"
                        }

                    else -> ""
                }
            val res =
                when (videoResolution) {
                    1 -> "res:2160"
                    2 -> "res:1440"
                    3 -> "res:1080"
                    4 -> "res:720"
                    5 -> "res:480"
                    6 -> "res:360"
                    7 -> "+res"
                    else -> ""
                }
            val sorter =
                if (videoFormat == FORMAT_COMPATIBILITY) {
                    connectWithDelimiter(format, res, delimiter = ",")
                } else {
                    connectWithDelimiter(res, format, delimiter = ",")
                }
            return@run sorter
        }

    private fun YoutubeDLRequest.applyFormatSorter(
        preferences: DownloadPreferences,
        sorter: String,
    ) =
        preferences.run {
            if (formatSorting && sortingFields.isNotEmpty()) addOption("-S", sortingFields)
            else if (sorter.isNotEmpty()) addOption("-S", sorter) else {}
        }

    @CheckResult
    fun DownloadPreferences.toFormatSorter(): String =
        connectWithDelimiter(
            this.toVideoFormatSorter(),
            this.toAudioFormatSorter(),
            delimiter = ",",
        )

    private fun YoutubeDLRequest.addOptionsForAudioDownloads(
        id: String,
        preferences: DownloadPreferences,
        playlistUrl: String,
    ): YoutubeDLRequest =
        this.apply {
            with(preferences) {
                addOption("-x")
                if (downloadSubtitle) {
                    addOption("--write-subs")

                    if (autoSubtitle) {
                        addOption("--write-auto-subs")
                        if (!autoTranslatedSubtitles) {
                            addOption("--extractor-args", "youtube:skip=translated_subs")
                        }
                    }
                    subtitleLanguage
                        .takeIf { it.isNotEmpty() }
                        ?.let { addOption("--sub-langs", it) }
                    when (convertSubtitle) {
                        CONVERT_ASS -> addOption("--convert-subs", "ass")
                        CONVERT_SRT -> addOption("--convert-subs", "srt")
                        CONVERT_VTT -> addOption("--convert-subs", "vtt")
                        CONVERT_LRC -> addOption("--convert-subs", "lrc")
                        else -> {}
                    }
                }
                if (formatIdString.isNotEmpty()) {
                    addOption("-f", formatIdString)
                    if (mergeAudioStream) {
                        addOption("--audio-multistreams")
                    }
                } else if (convertAudio) {
                    when (audioConvertFormat) {
                        CONVERT_MP3 -> {
                            addOption("--audio-format", "mp3")
                        }

                        CONVERT_M4A -> {
                            addOption("--audio-format", "m4a")
                        }
                    }
                } else {
                    applyFormatSorter(preferences, toAudioFormatSorter())
                }

                if (embedMetadata) {
                    addOption("--embed-metadata")
                    addOption("--embed-thumbnail")
                    addOption("--convert-thumbnails", "jpg")

                    if (cropArtwork) {
                        val configFile = context.getConfigFile(id)
                        FileUtil.writeContentToFile(CROP_ARTWORK_COMMAND, configFile)
                        addOption("--config", configFile.absolutePath)
                    }
                }
                addOption("--parse-metadata", "%(release_year,upload_date)s:%(meta_date)s")

                if (playlistUrl.isNotEmpty()) {
                    addOption("--parse-metadata", "%(album,playlist,title)s:%(meta_album)s")
                    addOption("--parse-metadata", "%(track_number,playlist_index)d:%(meta_track)s")
                } else {
                    addOption("--parse-metadata", "%(album,title)s:%(meta_album)s")
                }
            }
        }

    private fun insertInfoIntoDownloadHistory(
        videoInfo: VideoInfo,
        filePaths: List<String>,
    ): List<String> =
        filePaths.onEach {
            DatabaseUtil.insertInfo(videoInfo.toDownloadedVideoInfo(videoPath = it))
        }

    private fun VideoInfo.toDownloadedVideoInfo(
        id: Int = 0,
        videoPath: String,
    ): DownloadedVideoInfo =
        this.run {
            DownloadedVideoInfo(
                id = id,
                videoTitle = title,
                videoAuthor = uploader ?: channel ?: uploaderId.toString(),
                videoUrl = webpageUrl ?: originalUrl.toString(),
                thumbnailUrl = thumbnail.toHttpsUrl(),
                videoPath = videoPath,
                extractor = extractorKey,
            )
        }

    private fun insertSplitChapterIntoHistory(videoInfo: VideoInfo, filePaths: List<String>) =
        filePaths.onEach {
            DatabaseUtil.insertInfo(
                videoInfo.toDownloadedVideoInfo(videoPath = it).copy(videoTitle = it.getFileName())
            )
        }

    @CheckResult
    fun downloadVideo(
        videoInfo: VideoInfo? = null,
        playlistUrl: String = "",
        playlistItem: Int = 0,
        taskId: String,
        downloadPreferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> {
        if (videoInfo == null)
            return Result.failure(Throwable(context.getString(R.string.fetch_info_error_msg)))

        with(downloadPreferences) {
            val url =
                normalizeBilibiliUrl(
                    playlistUrl.ifEmpty {
                        videoInfo.originalUrl
                            ?: videoInfo.webpageUrl
                            ?: return Result.failure(
                                Throwable(context.getString(R.string.fetch_info_error_msg))
                            )
                    }
                )
            val isXStatusUrl = XMediaResolver.isXStatusUrl(url)
            val isBilibili =
                isBilibiliRequest(
                    url = url,
                    extractorKey = videoInfo.extractorKey,
                    webpageUrl = videoInfo.webpageUrl,
                )
            val captureXOutput = isXStatusUrl && !sdcard && !splitByChapter && videoClips.isEmpty()
            val request = YoutubeDLRequest(url)
            val pathBuilder = StringBuilder()
            val outputBuilder = StringBuilder()
            var xStagingParent: File? = null
            var xStagingDirectory: File? = null

            try {
                val result =
                    request
                        .apply {
                            addOption("--no-mtime")
                            if (captureXOutput) {
                                // The post title may differ from the sanitized, trimmed and merged
                                // filename.
                                addOption("--print", "after_move:${X_PATH_MARKER}%(filepath)s")
                                addOption("--progress")
                                addOption("--no-simulate")
                            }
                            //                addOption("-v")
                            if (cookies) {
                                enableCookies(userAgentString)
                            }
                            if (restrictFilenames) {
                                addOption("--restrict-filenames")
                            }
                            if (proxy) {
                                enableProxy(proxyUrl)
                            }
                            if (forceIpv4) {
                                addOption("-4")
                            }
                            if (debug) {
                                addOption("-v")
                            }
                            if (useDownloadArchive) {
                                val archiveFile = context.getArchiveFile()
                                val entry = "${videoInfo.extractor} ${videoInfo.id}"
                                if (archiveFile.readLines().any { it.trim() == entry }) {
                                    return Result.failure(
                                        YoutubeDLException(
                                            context.getString(R.string.download_archive_error)
                                        )
                                    )
                                } else {
                                    useDownloadArchive()
                                }
                            }

                            if (rateLimit && maxDownloadRate.isNumberInRange(1, 1000000)) {
                                addOption("-r", "${maxDownloadRate}K")
                            }

                            if (playlistItem != 0 && downloadPlaylist) {
                                addOption("--playlist-items", playlistItem)
                                if (subdirectoryPlaylistTitle && !videoInfo.playlist.isNullOrEmpty()) {
                                    outputBuilder.append(PLAYLIST_TITLE_SUBDIRECTORY_PREFIX)
                                }
                            } else {
                                addOption("--no-playlist")
                            }
                            xVideoFilenameLimit(isXStatusUrl)?.let { filenameLimit ->
                                addOption("--trim-filenames", filenameLimit)
                            }

                            bilibiliHttpChunkSize(isBilibili)?.let { chunkSize ->
                                addOption("--http-chunk-size", chunkSize)
                                addOption("--retries", "10")
                                addOption("--fragment-retries", "10")
                                addOption("--socket-timeout", "20")
                            }

                            if (shouldUseAria2c(aria2cEnabled = aria2c, isBilibiliRequest = isBilibili)) {
                                enableAria2c()
                            } else if (concurrentFragments > 1) {
                                addOption(
                                    "--concurrent-fragments",
                                    xVideoConcurrentFragments(isXStatusUrl, concurrentFragments),
                                )
                            }

                            if (extractAudio || (videoInfo.vcodec == "none")) {
                                if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
                                else pathBuilder.append(audioDownloadDir)
                                addOptionsForAudioDownloads(
                                    id = videoInfo.id,
                                    preferences = downloadPreferences,
                                    playlistUrl = playlistUrl,
                                )
                            } else {
                                if (privateDirectory) pathBuilder.append(App.privateDownloadDir)
                                else pathBuilder.append(videoDownloadDir)
                                addOptionsForVideoDownloads(
                                    downloadPreferences,
                                    isXStatusUrl = isXStatusUrl,
                                )
                            }
                            if (sponsorBlock) {
                                addOption("--sponsorblock-remove", sponsorBlockCategory)
                            }

                            if (createThumbnail) {
                                addOption("--write-thumbnail")
                                addOption("--convert-thumbnails", "png")
                            }
                            if (subdirectoryExtractor) {
                                pathBuilder.append("/${videoInfo.extractorKey}")
                            }

                            if (sdcard) {
                                addOption("-P", context.getSdcardTempDir(videoInfo.id).absolutePath)
                            } else if (captureXOutput) {
                                val finalOutputDir = File(pathBuilder.toString())
                                check(finalOutputDir.mkdirs() || finalOutputDir.isDirectory) {
                                    "Could not create the selected download directory."
                                }
                                val stagingParent = File(finalOutputDir, ".harbor-x-staging")
                                val stagingDir = File(stagingParent, UUID.randomUUID().toString())
                                check(stagingDir.mkdirs()) {
                                    "Could not create a temporary X video directory."
                                }
                                xStagingParent = stagingParent
                                xStagingDirectory = stagingDir
                                addOption("-P", stagingDir.absolutePath)
                            } else {
                                addOption("-P", pathBuilder.toString())
                            }

                            videoClips.forEach {
                                addOption(
                                    "--download-sections",
                                    "*%d-%d".format(locale = Locale.US, it.start, it.end),
                                )
                            }
                            if (newTitle.isNotEmpty()) {
                                addCommands(listOf("--replace-in-metadata", "title", ".+", newTitle))
                            }
                            if (Build.VERSION.SDK_INT > 23 && !sdcard)
                                addOption("-P", "temp:" + getExternalTempDir())

                            if (splitByChapter) {
                                addOption("-o", OUTPUT_TEMPLATE_CHAPTERS)
                                addOption("--split-chapters")
                            }

                            val output =
                                if (splitByChapter) {
                                    OUTPUT_TEMPLATE_SPLIT
                                } else if (videoClips.isEmpty()) {
                                    outputTemplate
                                } else {
                                    OUTPUT_TEMPLATE_CLIPS
                                }

                            val template =
                                if (isXStatusUrl) output.replace(BASENAME, X_BASENAME) else output
                            addOption("-o", outputBuilder.append(template).toString())

                            if (BuildConfig.DEBUG) {
                                for (s in request.buildCommand()) Log.d(TAG, s)
                            }
                        }
                        .runCatching {
                            App.ensureRuntimeReady()
                            App.withYtDlpReadLock {
                                YoutubeDL.getInstance()
                                    .execute(
                                        request = this,
                                        processId = taskId,
                                        callback = progressCallback,
                                    )
                            }
                        }
                        .onFailure { th ->
                            return if (
                                sponsorBlock &&
                                    th.message?.contains(
                                        "Unable to communicate with SponsorBlock API"
                                    ) == true
                            ) {
                                th.printStackTrace()
                                onFinishDownloading(
                                    preferences = this,
                                    videoInfo = videoInfo,
                                    downloadPath = pathBuilder.toString(),
                                    sdcardUri = sdcardUri,
                                )
                            } else Result.failure(th)
                        }
                        if (captureXOutput) {
                            val stagingDir = checkNotNull(xStagingDirectory)
                            val finalOutputDir = File(pathBuilder.toString())
                            return result.mapCatching { response ->
                                val stagedPaths = completedXVideoPaths(response.out, stagingDir)
                                check(stagedPaths.isNotEmpty()) {
                                    "The completed X video could not be located."
                                }
                                val movedPaths =
                                    stagedPaths.map { stagedPath ->
                                        val stagedFile = File(stagedPath)
                                        moveCompletedXMedia(
                                                downloadedFile = stagedFile,
                                                outputDirectory = finalOutputDir,
                                                baseName = stagedFile.nameWithoutExtension,
                                            )
                                            .absolutePath
                                    }
                                if (privateMode) emptyList()
                                else {
                                    MediaScannerConnection.scanFile(
                                        context,
                                        movedPaths.toTypedArray(),
                                        null,
                                        null,
                                    )
                                    insertInfoIntoDownloadHistory(videoInfo, movedPaths)
                                }
                            }
                        }
            } finally {
                xStagingDirectory?.deleteRecursively()
                xStagingParent?.let { parent ->
                    if (parent.listFiles().isNullOrEmpty()) parent.delete()
                }
            }
            return onFinishDownloading(
                preferences = this,
                videoInfo = videoInfo,
                downloadPath = pathBuilder.toString(),
                sdcardUri = sdcardUri,
            )
        }
    }

    fun downloadXMedia(
        media: Task.TypeInfo.XMedia,
        taskId: String,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): Result<List<String>> = runCatching {
        val outputDirectory =
            if (preferences.sdcard) {
                context.getSdcardTempDir(taskId.hashCode().toString())
            } else {
                File(if (preferences.privateDirectory) App.privateDownloadDir else videoDownloadDir)
            }
        check(outputDirectory.mkdirs() || outputDirectory.isDirectory) {
            "Could not create the selected download directory."
        }

        val baseName = media.fileBaseName(preferences.newTitle)
        val stagingParent = File(outputDirectory, ".harbor-x-staging")
        val stagingDirectory = File(stagingParent, UUID.randomUUID().toString())
        check(stagingDirectory.mkdirs()) { "Could not create a temporary X media directory." }
        try {
            val downloadedFile =
                when (media.mediaKind) {
                    XMediaKind.IMAGE ->
                        downloadImageMedia(
                            mediaUrl = media.mediaUrl,
                            baseName = baseName,
                            outputDirectory = stagingDirectory,
                            taskId = taskId,
                            progressCallback = progressCallback,
                            allowExternalHost = media.isDirectMedia,
                            proxyEnabled = preferences.proxy,
                            proxyUrl = preferences.proxyUrl,
                        )
                    XMediaKind.GIF ->
                        if (media.isDirectMedia) {
                            downloadImageMedia(
                                mediaUrl = media.mediaUrl,
                                baseName = baseName,
                                outputDirectory = stagingDirectory,
                                taskId = taskId,
                                progressCallback = progressCallback,
                                allowExternalHost = true,
                                proxyEnabled = preferences.proxy,
                                proxyUrl = preferences.proxyUrl,
                            )
                        } else {
                            downloadXVideo(
                                media = media,
                                baseName = baseName,
                                outputDirectory = stagingDirectory,
                                taskId = taskId,
                                preferences = preferences,
                                progressCallback = progressCallback,
                            )
                        }
                    XMediaKind.VIDEO ->
                        if (media.useChunkedRange) {
                            downloadChunkedMedia(
                                media = media,
                                baseName = baseName,
                                outputDirectory = stagingDirectory,
                                taskId = taskId,
                                preferences = preferences,
                                progressCallback = progressCallback,
                            )
                        } else {
                            downloadXVideo(
                                media = media,
                                baseName = baseName,
                                outputDirectory = stagingDirectory,
                                taskId = taskId,
                                preferences = preferences,
                                progressCallback = progressCallback,
                            )
                        }
                }

            when {
                preferences.sdcard -> {
                    val copiedPaths =
                        moveFilesToSdcard(
                                tempPath = stagingDirectory,
                                sdcardUri = preferences.sdcardUri,
                            )
                            .getOrThrow()
                    check(copiedPaths.isNotEmpty()) { "Could not save the X media to the SD card." }
                    if (preferences.privateMode) emptyList()
                    else {
                        insertXMediaIntoDownloadHistory(media, copiedPaths)
                        copiedPaths
                    }
                }
                preferences.privateMode -> {
                    moveCompletedXMedia(downloadedFile, outputDirectory, baseName)
                    emptyList()
                }
                else -> {
                    val savedFile = moveCompletedXMedia(downloadedFile, outputDirectory, baseName)
                    val paths = scanCompletedXMedia(savedFile)
                    insertXMediaIntoDownloadHistory(media, paths)
                    paths
                }
            }
        } finally {
            stagingDirectory.deleteRecursively()
            if (stagingParent.listFiles().isNullOrEmpty()) stagingParent.delete()
        }
    }

    fun cancelXMedia(taskId: String): Boolean =
        xMediaCalls.remove(taskId)?.let { call ->
            call.cancel()
            true
        } ?: false

    internal fun completedXVideoPaths(output: String, directory: File): List<String> {
        val root = directory.canonicalFile
        return output
            .lineSequence()
            .filter { it.startsWith(X_PATH_MARKER) }
            .map { File(it.removePrefix(X_PATH_MARKER)) }
            .filter { it.canonicalFile.startsWith(root) && it.isFile && it.length() > 0 }
            .map { it.absolutePath }
            .distinct()
            .toList()
    }

    internal fun scanCompletedXMedia(savedFile: File): List<String> {
        // A standalone X photo is the finished download, not a video thumbnail.
        val path = savedFile.absolutePath
        MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        return listOf(path)
    }

    private fun insertXMediaIntoDownloadHistory(
        media: Task.TypeInfo.XMedia,
        paths: List<String>,
    ) {
        val isBilibili = media.referer.contains("bilibili.com", ignoreCase = true)
        val historyUrl =
            when {
                isBilibili -> media.referer.ifBlank { media.mediaUrl }
                !media.isDirectMedia && media.statusId.all(Char::isDigit) && media.statusId.isNotEmpty() ->
                    "https://x.com/i/status/${media.statusId}"
                else -> media.mediaUrl
            }
        paths.forEach { savedPath ->
            val thumbnail =
                if (media.mediaKind == XMediaKind.IMAGE && !savedPath.startsWith("content://")) {
                    savedPath
                } else {
                    media.thumbnailUrl.ifBlank { savedPath }
                }
            DatabaseUtil.insertInfo(
                DownloadedVideoInfo(
                    id = 0,
                    videoTitle = media.title.ifBlank { savedPath.getFileName() },
                    videoAuthor = media.author.ifBlank { if (isBilibili) "BiliBili" else "X" },
                    videoUrl = historyUrl,
                    thumbnailUrl = thumbnail,
                    videoPath = savedPath,
                    extractor =
                        when {
                            isBilibili -> "BiliBili"
                            media.isDirectMedia -> "Direct media"
                            else -> "Twitter"
                        },
                )
            )
        }
    }

    internal fun moveCompletedXMedia(
        downloadedFile: File,
        outputDirectory: File,
        baseName: String,
    ): File =
        synchronized(xMediaOutputLock) {
            val existingNames =
                outputDirectory.listFiles()?.mapTo(mutableSetOf()) { it.name }.orEmpty()
            val destinationName =
                xMediaOutputFileName(
                    baseName = baseName,
                    extension = downloadedFile.extension,
                    existingNames = existingNames,
                )
            val destination = File(outputDirectory, destinationName)
            check(downloadedFile.renameTo(destination)) {
                "Could not move the completed X media file into the download directory."
            }
            destination
        }

    internal fun xMediaOutputFileName(
        baseName: String,
        extension: String,
        existingNames: Set<String>,
    ): String {
        require(extension.matches(Regex("[A-Za-z0-9]{1,12}"))) {
            "The downloaded X media file extension is invalid."
        }
        var suffix = 1
        while (true) {
            val disambiguator = if (suffix == 1) "" else " ($suffix)"
            val candidate = "$baseName$disambiguator.${extension.lowercase()}"
            if (candidate !in existingNames) return candidate
            suffix += 1
        }
    }

    private fun downloadImageMedia(
        mediaUrl: String,
        baseName: String,
        outputDirectory: File,
        taskId: String,
        progressCallback: ((Float, Long, String) -> Unit)?,
        allowExternalHost: Boolean,
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
    ): File {
        val url = mediaUrl.toHttpUrlOrNull() ?: error("The image URL is invalid.")
        check(url.isHttps) { "Images must be downloaded over HTTPS." }
        check(if (allowExternalHost) isPublicMediaHost(url.host) else url.host == "pbs.twimg.com") {
            "The image host is not allowed."
        }
        val requestBuilder =
            Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android) HarborDownloader/2.1")
        if (!allowExternalHost) requestBuilder.header("Referer", "https://x.com/")
        val request = requestBuilder.build()
        val client =
            if (proxyEnabled && proxyUrl.isNotBlank()) {
                NetworkUtil.clientFor(proxyEnabled = true, proxyUrl = proxyUrl, callTimeoutSec = 45)
            } else {
                xMediaClient
            }
        val call = client.newCall(request)
        xMediaCalls[taskId] = call
        try {
            call.execute().use { response ->
                val finalUrl = response.request.url
                check(finalUrl.isHttps) { "Image redirects must use HTTPS." }
                check(
                    if (allowExternalHost) isPublicMediaHost(finalUrl.host)
                    else finalUrl.host == "pbs.twimg.com"
                ) {
                    "The redirected image host is not allowed."
                }
                check(response.isSuccessful) { "Image download failed (HTTP ${response.code})." }
                val body = response.body
                val type = body.contentType()
                check(type?.type == "image") { "The server returned a non-image response." }
                val subtype = type.subtype.substringBefore(';').lowercase()
                check(subtype != "svg+xml") { "SVG images are not supported for direct download." }
                val extension = imageExtension(subtype)
                val outputFile = File(outputDirectory, "$baseName.$extension")
                val totalBytes = body.contentLength()
                val maxImageBytes = 100L * 1024L * 1024L
                check(totalBytes <= maxImageBytes) { "The image exceeds the 100 MB size limit." }
                body.byteStream().use { input ->
                    outputFile.outputStream().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var downloadedBytes = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloadedBytes += count
                            check(downloadedBytes <= maxImageBytes) {
                                "The image exceeds the 100 MB size limit."
                            }
                            output.write(buffer, 0, count)
                            if (totalBytes > 0) {
                                progressCallback?.invoke(
                                    downloadedBytes * 100f / totalBytes,
                                    downloadedBytes,
                                    "${downloadedBytes / 1024} KB",
                                )
                            }
                        }
                        check(downloadedBytes > 0L) { "The X image response was empty." }
                    }
                }
                return outputFile
            }
        } finally {
            xMediaCalls.remove(taskId, call)
        }
    }

    private fun downloadChunkedMedia(
        media: Task.TypeInfo.XMedia,
        baseName: String,
        outputDirectory: File,
        taskId: String,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): File {
        val candidates = (listOf(media.mediaUrl) + media.backupMediaUrls).distinct()
        val client =
            NetworkUtil.clientFor(
                proxyEnabled = preferences.proxy,
                proxyUrl = preferences.proxyUrl,
                connectTimeoutSec = 10,
                readTimeoutSec = 30,
                callTimeoutSec = 180,
            )
        val chunkSize = 8L * 1024L * 1024L
        var lastError: Exception? = null
        val outputFile = File(outputDirectory, "$baseName.mp4")

        for (candidateUrl in candidates) {
            val parsed = candidateUrl.toHttpUrlOrNull() ?: continue
            if (!parsed.isHttps || !isPublicMediaHost(parsed.host)) continue
            try {
                outputFile.delete()
                var offset = 0L
                var totalBytes = -1L
                outputFile.outputStream().use { output ->
                    while (totalBytes < 0L || offset < totalBytes) {
                        val end =
                            if (totalBytes > 0L) minOf(offset + chunkSize - 1L, totalBytes - 1L)
                            else offset + chunkSize - 1L
                        val reqBuilder =
                            Request.Builder()
                                .url(parsed)
                                .header("User-Agent", BilibiliMediaResolver.DESKTOP_USER_AGENT)
                                .header("Range", "bytes=$offset-$end")
                        if (media.referer.isNotBlank()) {
                            reqBuilder.header("Referer", media.referer)
                        }
                        val call = client.newCall(reqBuilder.build())
                        xMediaCalls[taskId] = call
                        try {
                            call.execute().use { response ->
                                check(response.code == 206 || response.code == 200) {
                                    "Chunked download failed (HTTP ${response.code})."
                                }
                                val contentRange = response.header("Content-Range")
                                if (contentRange != null && "/" in contentRange) {
                                    contentRange.substringAfterLast('/').toLongOrNull()?.let {
                                        if (it > 0L) totalBytes = it
                                    }
                                } else if (response.code == 200) {
                                    val len = response.body.contentLength()
                                    if (len > 0L) totalBytes = len
                                }
                                val buffer = ByteArray(128 * 1024)
                                var chunkRead = 0L
                                response.body.byteStream().use { input ->
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        output.write(buffer, 0, count)
                                        offset += count
                                        chunkRead += count
                                        if (totalBytes > 0L) {
                                            progressCallback?.invoke(
                                                (offset * 100f / totalBytes).coerceIn(0f, 100f),
                                                offset,
                                                "${offset / 1024 / 1024} MB / ${totalBytes / 1024 / 1024} MB",
                                            )
                                        }
                                    }
                                }
                                check(chunkRead > 0L) { "Received empty media chunk." }
                                if (response.code == 200 && totalBytes < 0L) {
                                    totalBytes = offset
                                }
                            }
                        } finally {
                            xMediaCalls.remove(taskId, call)
                        }
                    }
                }
                check(outputFile.isFile && outputFile.length() > 0L) {
                    "Downloaded Bilibili file is empty."
                }
                return outputFile
            } catch (e: Exception) {
                lastError = e
                outputFile.delete()
            }
        }
        throw lastError ?: IllegalStateException("All media download mirrors failed.")
    }

    private fun downloadXVideo(
        media: Task.TypeInfo.XMedia,
        baseName: String,
        outputDirectory: File,
        taskId: String,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit)?,
    ): File {
        val mediaUrl = media.mediaUrl.toHttpUrlOrNull() ?: error("The video URL is invalid.")
        check(mediaUrl.isHttps) { "Media must be downloaded over HTTPS." }
        if (media.isDirectMedia) {
            check(isPublicMediaHost(mediaUrl.host)) { "The video host is not allowed." }
        }
        // Fast, reliable direct HTTP download for progressive X MP4 streams.
        if (
            media.mediaKind == XMediaKind.VIDEO &&
                !media.isDirectMedia &&
                mediaUrl.host == "video.twimg.com" &&
                mediaUrl.encodedPath.endsWith(".mp4", ignoreCase = true)
        ) {
            val directAttempt = runCatching {
                val client =
                    NetworkUtil.clientFor(
                        proxyEnabled = preferences.proxy,
                        proxyUrl = preferences.proxyUrl,
                        connectTimeoutSec = 10,
                        readTimeoutSec = 30,
                        callTimeoutSec = 180,
                    )
                val req =
                    Request.Builder()
                        .url(mediaUrl)
                        .header("User-Agent", BilibiliMediaResolver.DESKTOP_USER_AGENT)
                        .header("Referer", media.referer.ifBlank { "https://x.com/" })
                        .build()
                val call = client.newCall(req)
                xMediaCalls[taskId] = call
                val outputFile = File(outputDirectory, "$baseName.mp4")
                try {
                    call.execute().use { response ->
                        check(response.isSuccessful) {
                            "Direct X video download failed (HTTP ${response.code})."
                        }
                        val totalBytes = response.body.contentLength()
                        outputFile.outputStream().use { output ->
                            response.body.byteStream().use { input ->
                                val buffer = ByteArray(128 * 1024)
                                var downloaded = 0L
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    downloaded += count
                                    if (totalBytes > 0L) {
                                        progressCallback?.invoke(
                                            (downloaded * 100f / totalBytes).coerceIn(0f, 100f),
                                            downloaded,
                                            "${downloaded / 1024 / 1024} MB / ${totalBytes / 1024 / 1024} MB",
                                        )
                                    }
                                }
                                check(downloaded > 0L) { "Empty X video stream." }
                            }
                        }
                    }
                    return outputFile
                } finally {
                    xMediaCalls.remove(taskId, call)
                    if (!outputFile.exists() || outputFile.length() == 0L) outputFile.delete()
                }
            }
            if (directAttempt.isSuccess) return directAttempt.getOrThrow()
        }
        val request =
            YoutubeDLRequest(media.mediaUrl).apply {
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--socket-timeout", "20")
                if (!media.isDirectMedia) addOption("--add-header", "Referer:https://x.com/")
                addOption("-o", File(outputDirectory, "$baseName.%(ext)s").absolutePath)
                if (media.mediaKind == XMediaKind.GIF) addOption("--recode-video", "gif")
                if (preferences.cookies) enableCookies(preferences.userAgentString)
                if (preferences.proxy) enableProxy(preferences.proxyUrl)
                if (preferences.forceIpv4) addOption("-4")
            }
        App.ensureRuntimeReady()
        App.withYtDlpReadLock { YoutubeDL.getInstance().execute(request, taskId, progressCallback) }
        return outputDirectory.listFiles()?.firstOrNull {
            it.isFile &&
                it.length() > 0 &&
                it.nameWithoutExtension == baseName &&
                when (media.mediaKind) {
                    XMediaKind.GIF -> it.extension.equals("gif", true)
                    else ->
                        it.extension.lowercase() in
                            setOf("mp4", "webm", "mkv", "mov", "avi", "m4v", "3gp", "mpeg", "mpg")
                }
        } ?: error("yt-dlp finished without creating the requested X media file.")
    }

    private fun Task.TypeInfo.XMedia.fileBaseName(titleOverride: String): String {
        val defaultName =
            if (this.title.isNotBlank()) "${this.title} [$statusId]"
            else "${author.ifBlank { "X" }}-$statusId" + if (index > 1) "-$index" else ""
        val requestedName =
            titleOverride.ifBlank { defaultName } +
                if (titleOverride.isNotBlank() && index > 1) "-$index" else ""
        return requestedName
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim('.', ' ')
            .take(120)
            .let { name -> name.takeWhileUtf8Fits(160) }
            .ifBlank { "x-$statusId" }
    }

    private fun String.takeWhileUtf8Fits(byteLimit: Int): String {
        var end = length
        while (substring(0, end).toByteArray().size > byteLimit) {
            end = offsetByCodePoints(end, -1)
        }
        return substring(0, end).trimEnd { it.isHighSurrogate() }
    }

    private fun imageExtension(subtype: String): String =
        when (subtype.substringBefore(';').lowercase()) {
            "jpeg",
            "jpg" -> "jpg"
            "png" -> "png"
            "webp" -> "webp"
            "gif" -> "gif"
            "avif" -> "avif"
            "heic" -> "heic"
            "heif" -> "heif"
            "bmp" -> "bmp"
            "tiff",
            "tif" -> "tif"
            "svg+xml" -> "svg"
            else -> "jpg"
        }

    private fun onFinishDownloading(
        preferences: DownloadPreferences,
        videoInfo: VideoInfo,
        downloadPath: String,
        sdcardUri: String,
    ): Result<List<String>> =
        preferences.run {
            val fileName =
                preferences.newTitle.ifEmpty {
                    videoInfo.filename
                        ?: videoInfo.requestedDownloads?.firstOrNull()?.filename
                        ?: videoInfo.title
                }

            Log.d(TAG, "onFinishDownloading: $fileName")
            if (sdcard) {
                moveFilesToSdcard(
                        sdcardUri = sdcardUri,
                        tempPath = context.getSdcardTempDir(videoInfo.id),
                    )
                    .onSuccess {
                        if (privateMode) {
                            return Result.success(emptyList())
                        } else if (splitByChapter) {
                            insertSplitChapterIntoHistory(videoInfo, it)
                        } else {
                            insertInfoIntoDownloadHistory(videoInfo, it)
                        }
                    }
            } else {
                FileUtil.scanFileToMediaLibraryPostDownload(
                        title = fileName,
                        downloadDir = downloadPath,
                    )
                    .run {
                        if (privateMode) Result.success(emptyList())
                        else
                            Result.success(
                                if (splitByChapter) {
                                    insertSplitChapterIntoHistory(videoInfo, this)
                                } else {
                                    insertInfoIntoDownloadHistory(videoInfo, this)
                                }
                            )
                    }
            }
        }

    @CheckResult
    fun executeCustomCommandTask(
        urlString: String,
        taskId: String,
        template: CommandTemplate,
        preferences: DownloadPreferences,
        progressCallback: ((Float, Long, String) -> Unit),
    ): Result<YoutubeDLResponse> {
        val urlList = urlString.split(Regex("[\n ]")).filter { it.isNotBlank() }

        val configFile =
            context.getConfigFile("_${taskId.hashCode().toUInt().toString(16)}_${UUID.randomUUID()}")
        val request =
            with(preferences) {
                YoutubeDLRequest(urlList).apply {
                    commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
                    addOption("--newline")
                    if (aria2c) {
                        enableAria2c()
                    }
                    if (useDownloadArchive) {
                        useDownloadArchive()
                    }
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    addOption(
                        "--config-locations",
                        FileUtil.writeContentToFile(template.template, configFile).absolutePath,
                    )
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                }
            }

        return try {
            runCatching {
                App.ensureRuntimeReady()
                App.withYtDlpReadLock {
                    YoutubeDL.getInstance()
                        .execute(request = request, processId = taskId, callback = progressCallback)
                }
            }
        } finally {
            configFile.delete()
        }
    }

    suspend fun executeCommandInBackground(
        url: String,
        template: CommandTemplate = PreferenceUtil.getTemplate(),
        downloadPreferences: DownloadPreferences = DownloadPreferences.createFromPreferences(),
    ) {
        downloadPreferences.run {
            val taskId = Downloader.makeKey(url = url, templateName = template.name)
            val notificationId = taskId.toNotificationId()
            val urlList = url.split(Regex("[\n ]")).filter { it.isNotBlank() }
            val configFile =
                context.getConfigFile(
                    "_${taskId.hashCode().toUInt().toString(16)}_${UUID.randomUUID()}"
                )

            ToastUtil.makeToastSuspend(context.getString(R.string.start_execute))
            val request =
                YoutubeDLRequest(urlList).apply {
                    commandDirectory.takeIf { it.isNotEmpty() }?.let { addOption("-P", it) }
                    addOption("--newline")
                    if (aria2c) {
                        enableAria2c()
                    }
                    if (useDownloadArchive) {
                        useDownloadArchive()
                    }
                    if (restrictFilenames) {
                        addOption("--restrict-filenames")
                    }
                    addOption(
                        "--config-locations",
                        FileUtil.writeContentToFile(template.template, configFile).absolutePath,
                    )
                    if (cookies) {
                        enableCookies(userAgentString)
                    }
                }

            onProcessStarted()
            withContext(Dispatchers.Main) { onTaskStarted(template, url) }
            try {
                runCatching {
                        val response =
                            App.run {
                                ensureRuntimeReady()
                                withYtDlpReadLock {
                                    YoutubeDL.getInstance()
                                        .execute(request = request, processId = taskId) {
                                            progress,
                                            _,
                                            text ->
                                            NotificationUtil.makeNotificationForCustomCommand(
                                                notificationId = notificationId,
                                                taskId = taskId,
                                                progress = progress.toInt(),
                                                templateName = template.name,
                                                taskUrl = url,
                                                text = text,
                                            )
                                            Downloader.updateTaskOutput(
                                                template = template,
                                                url = url,
                                                line = text,
                                                progress = progress,
                                            )
                                        }
                                }
                            }
                        onTaskEnded(template, url, response.out + "\n" + response.err)
                    }
                    .onFailure {
                        it.printStackTrace()
                        if (it is YoutubeDL.CanceledException) return@onFailure
                        it.message.run {
                            if (isNullOrEmpty()) onTaskEnded(template, url)
                            else onTaskError(this, template, url)
                        }
                    }
            } finally {
                configFile.delete()
                onProcessEnded()
            }
        }
    }

    private fun checkIfAv1HardwareAccelerated(): Boolean {
        if (PreferenceUtil.containsKey(AV1_HARDWARE_ACCELERATED)) {
            return AV1_HARDWARE_ACCELERATED.getBoolean()
        } else {
            val res =
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    false
                } else {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                        info.supportedTypes.any { it.equals("video/av01", ignoreCase = true) } &&
                            info.isHardwareAccelerated
                    }
                }
            AV1_HARDWARE_ACCELERATED.updateBoolean(res)
            return res
        }
    }
}

internal fun isPublicMediaHost(host: String): Boolean {
    val normalized = host.lowercase().trimEnd('.')
    if (
        normalized.isBlank() ||
            normalized == "localhost" ||
            normalized.endsWith(".localhost") ||
            normalized.endsWith(".local") ||
            normalized.endsWith(".internal")
    )
        return false
    val isAddressLiteral =
        normalized.startsWith("[") ||
            normalized.contains(':') ||
            (normalized.any(Char::isDigit) && normalized.all { it.isDigit() || it == '.' })
    if (!isAddressLiteral) return true
    return runCatching {
            val address =
                java.net.InetAddress.getByName(normalized.removePrefix("[").removeSuffix("]"))
            !address.isAnyLocalAddress &&
                !address.isLoopbackAddress &&
                !address.isLinkLocalAddress &&
                !address.isSiteLocalAddress
        }
        .getOrDefault(false)
}
