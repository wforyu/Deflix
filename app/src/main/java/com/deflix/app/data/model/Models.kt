package com.deflix.app.data.model

data class ContentItem(
    val title: String = "",
    val detailUrl: String = "",
    val posterUrl: String = "",
    val type: String = "",
    val episode: String = "",
    val quality: String = "",
    val duration: String = "",
    val rating: String = ""
)

data class DetailInfo(
    val title: String = "",
    val alternativeTitle: String = "",
    val synopsis: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val genres: List<String> = emptyList(),
    val episodes: List<Episode> = emptyList(),
    val servers: List<Server> = emptyList(),
    val tokens: PageTokens = PageTokens(),
    val mediaType: String = ""
)

data class Episode(
    val number: String = "",
    val title: String = "",
    val url: String = "",
    val serverType: String = "",
    val lang: String = "",
    val epId: String = "",
    val serverXid: String = "",
    val movieId: String = "",
    val cat: String = "",
    val tag: String = ""
)

data class PageTokens(
    val c: String = "",
    val t: String = "",
    val ver: String = "",
    val cApiHost: String = "",
    val movieId: String = "",
    val cat: String = "",
    val tag: String = ""
)

data class Server(
    val name: String = "",
    val id: String = "",
    val serverType: String = ""
)

data class StreamSource(
    val url: String = "",
    val quality: String = "",
    val type: String = "",
    val referer: String = ""
)

data class WatchHistory(
    val title: String,
    val detailUrl: String,
    val posterUrl: String,
    val episodeNumber: String,
    val serverId: String,
    val serverName: String,
    val currentPosition: Long,
    val duration: Long,
    val timestamp: Long = System.currentTimeMillis()
)

data class SearchHistoryItem(
    val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class PaginatedContent(
    val items: List<ContentItem>,
    val currentPage: Int,
    val totalPages: Int,
    val totalResults: String = ""
)
