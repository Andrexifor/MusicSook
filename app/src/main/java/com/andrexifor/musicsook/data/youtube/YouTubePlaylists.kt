package com.andrexifor.musicsook.data.youtube

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** Playlist encontrada en una búsqueda (todavía sin sus canciones). */
data class YouTubePlaylistSummary(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    /** -1 si YouTube no lo informa. */
    val videoCount: Long,
)

/** Playlist abierta, con sus videos. */
data class YouTubePlaylist(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val videos: List<YouTubeVideo>,
    /** La playlist tiene más videos que el máximo que se cargó. */
    val truncated: Boolean,
)

/** Lectura de playlists de YouTube con NewPipeExtractor (sin API key ni cuota). Bloqueante: llamar desde IO. */
internal object NewPipePlaylists {

    fun fetch(playlistId: String, maxVideos: Int): YouTubePlaylist {
        val info = PlaylistInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/playlist?list=$playlistId")
        val videos = info.relatedItems.mapNotNull(::toVideo).toMutableList()
        var page = info.nextPage
        var hasMore = info.hasNextPage()
        while (hasMore && videos.size < maxVideos) {
            val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, info.url, page)
            videos += more.items.mapNotNull(::toVideo)
            page = more.nextPage
            hasMore = more.hasNextPage()
        }
        val distinct = videos.distinctBy { it.id }
        return YouTubePlaylist(
            id = playlistId,
            title = info.name,
            uploader = info.uploaderName.orEmpty(),
            thumbnailUrl = best(info.thumbnails) ?: distinct.firstOrNull()?.thumbnailUrl,
            videos = distinct.take(maxVideos),
            truncated = hasMore || distinct.size > maxVideos,
        )
    }

    fun search(query: String, max: Int): List<YouTubePlaylistSummary> {
        val handler = ServiceList.YouTube.searchQHFactory
            .fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.PLAYLISTS), "")
        return SearchInfo.getInfo(ServiceList.YouTube, handler).relatedItems
            .filterIsInstance<PlaylistInfoItem>()
            .mapNotNull { item ->
                val id = YouTubeParsers.extractYouTubePlaylistId(item.url) ?: return@mapNotNull null
                YouTubePlaylistSummary(id, item.name, item.uploaderName.orEmpty(), best(item.thumbnails), item.streamCount)
            }
            .take(max)
    }

    private fun toVideo(item: StreamInfoItem): YouTubeVideo? {
        if (item.streamType == StreamType.LIVE_STREAM) return null
        val id = YouTubeParsers.extractYouTubeVideoId(item.url) ?: return null
        return YouTubeVideo(
            id = id,
            rawTitle = item.name,
            channel = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
            thumbnailUrl = best(item.thumbnails) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            durationMs = item.duration.takeIf { it > 0 }?.times(1000),
        )
    }

    /** La miniatura más grande que no sea enorme (hasta 720 px de ancho). */
    private fun best(images: List<Image>): String? =
        images.filter { it.width <= 720 }.maxByOrNull { it.width }?.url ?: images.firstOrNull()?.url
}
