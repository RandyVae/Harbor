package com.junkfood.seal.download

import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.download.Task.ViewState
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.Format
import com.junkfood.seal.util.VideoInfo
import com.junkfood.seal.util.toHttpsUrl
import java.security.MessageDigest
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class XMediaKind {
    VIDEO,
    IMAGE,
    GIF,
}

private val TypeInfo.id: String
    get() =
        when (this) {
            is TypeInfo.CustomCommand -> "command_${toString().stableHash()}"
            is TypeInfo.XMedia -> "x_${toString().stableHash()}"
            is TypeInfo.Playlist -> "playlist_${toString().stableHash()}"
            TypeInfo.URL -> "url"
        }

private fun String.stableHash(): String =
    MessageDigest.getInstance("SHA-256").digest(toByteArray(Charsets.UTF_8)).joinToString("") { byte
        ->
        (byte.toInt() and 0xff).toString(16).padStart(2, '0')
    }

private fun makeId(
    url: String,
    type: TypeInfo,
    preferences: DownloadUtil.DownloadPreferences,
): String = "${url}_${type.id}_${preferences.toString().stableHash()}"

internal fun Task.withStableId(): Task = copy(id = makeId(url, type, preferences))

@Serializable
data class Task(
    val url: String,
    val type: TypeInfo = TypeInfo.URL,
    val preferences: DownloadUtil.DownloadPreferences,
    val id: String = makeId(url, type, preferences),
) : Comparable<Task> {

    val timeCreated: Long = System.currentTimeMillis()

    override fun compareTo(other: Task): Int {
        return timeCreated.compareTo(other.timeCreated)
    }

    @Serializable
    sealed interface TypeInfo {

        @Serializable @SerialName("playlist") data class Playlist(val index: Int = 0) : TypeInfo

        @Serializable
        @SerialName("custom_command")
        data class CustomCommand(val template: CommandTemplate) : TypeInfo

        @Serializable
        @SerialName("x_media")
        data class XMedia(
            val mediaUrl: String,
            val mediaKind: XMediaKind,
            val statusId: String,
            val author: String = "",
            val index: Int = 1,
            val thumbnailUrl: String = "",
            val isDirectMedia: Boolean = false,
            val title: String = "",
            val backupMediaUrls: List<String> = emptyList(),
            val referer: String = "",
            val useChunkedRange: Boolean = false,
        ) : TypeInfo

        @Serializable @SerialName("url") data object URL : TypeInfo
    }

    @Serializable
    data class State(
        val downloadState: DownloadState,
        val videoInfo: VideoInfo?,
        val viewState: ViewState,
        val fallbackVideo: TypeInfo.XMedia? = null,
    )

    @Serializable
    sealed interface DownloadState : Comparable<DownloadState> {

        interface Cancelable {
            val job: Job
            val taskId: String
            val action: RestartableAction
        }

        interface Restartable {
            val action: RestartableAction
        }

        @Serializable @SerialName("idle") data object Idle : DownloadState

        @Serializable
        @SerialName("fetching_info")
        data class FetchingInfo(
            @Transient override val job: Job = Job(),
            override val taskId: String,
        ) : DownloadState, Cancelable {
            override val action: RestartableAction = RestartableAction.FetchInfo
        }

        @Serializable @SerialName("ready_with_info") data object ReadyWithInfo : DownloadState

        @Serializable
        @SerialName("running")
        data class Running(
            @Transient override val job: Job = Job(),
            override val taskId: String,
            val progress: Float = PROGRESS_INDETERMINATE,
            val progressText: String = "",
        ) : DownloadState, Cancelable {
            override val action: RestartableAction = RestartableAction.Download
        }

        @Serializable
        @SerialName("canceled")
        data class Canceled(override val action: RestartableAction, val progress: Float? = null) :
            DownloadState, Restartable

        @Serializable
        @SerialName("error")
        data class Error(
            @Transient val throwable: Throwable = Throwable(),
            override val action: RestartableAction,
        ) : DownloadState, Restartable

        @Serializable @SerialName("completed") data class Completed(val filePath: String?) : DownloadState

        override fun compareTo(other: DownloadState): Int {
            return ordinal - other.ordinal
        }

        private val ordinal: Int
            get() =
                when (this) {
                    is Canceled -> 4
                    is Error -> 5
                    is Completed -> 6
                    Idle -> 3
                    is FetchingInfo -> 2
                    ReadyWithInfo -> 1
                    is Running -> 0
                }
    }

    @Serializable
    sealed interface RestartableAction {
        @Serializable @SerialName("fetch_info") data object FetchInfo : RestartableAction

        @Serializable @SerialName("download") data object Download : RestartableAction
    }

    @Serializable
    data class ViewState(
        val url: String = "https://www.example.com",
        val title: String = "",
        val uploader: String = "",
        val extractorKey: String = "",
        val duration: Int = 0,
        val fileSizeApprox: Double = .0,
        val thumbnailUrl: String? = null,
        val videoFormats: List<Format>? = null,
        val audioOnlyFormats: List<Format>? = null,
        val mediaKind: XMediaKind? = null,
    ) {
        companion object {
            fun fromXMedia(task: Task, media: TypeInfo.XMedia): ViewState {
                val isBilibili = media.referer.contains("bilibili.com", ignoreCase = true)
                return ViewState(
                    url = task.url,
                    title =
                        media.title.ifBlank {
                            buildString {
                                append(media.author.ifBlank { "X" })
                                append(" - ")
                                append(media.statusId)
                                if (media.index > 1) append(" #${media.index}")
                            }
                        },
                    uploader = media.author.ifBlank { if (isBilibili) "BiliBili" else "X" },
                    extractorKey =
                        when {
                            isBilibili -> "BiliBili"
                            media.isDirectMedia -> "Direct media"
                            else -> "Twitter"
                        },
                    thumbnailUrl =
                        media.thumbnailUrl.ifBlank {
                            if (media.mediaKind == XMediaKind.IMAGE) media.mediaUrl else ""
                        }.ifBlank { null },
                    mediaKind = media.mediaKind,
                )
            }

            fun fromVideoInfo(info: VideoInfo): ViewState {
                val formats =
                    info.requestedFormats
                        ?: info.requestedDownloads?.map { it.toFormat() }
                        ?: emptyList()

                val videoFormats = formats.filter { it.containsVideo() }
                val audioOnlyFormats = formats.filter { it.isAudioOnly() }

                return ViewState(
                    url = info.originalUrl.toString(),
                    title = info.title,
                    uploader = info.uploader ?: info.channel ?: info.uploaderId.toString(),
                    extractorKey = info.extractorKey,
                    duration = info.duration?.roundToInt() ?: 0,
                    thumbnailUrl = info.thumbnail.toHttpsUrl(),
                    fileSizeApprox = info.fileSize ?: info.fileSizeApprox ?: .0,
                    videoFormats = videoFormats,
                    audioOnlyFormats = audioOnlyFormats,
                )
            }
        }
    }

    companion object {
        private const val PROGRESS_INDETERMINATE = -1f
    }
}
