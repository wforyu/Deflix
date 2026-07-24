package com.deflix.app.data.remote

import android.util.Base64
import android.util.Log
import com.deflix.app.data.model.ContentItem
import com.deflix.app.data.model.DetailInfo
import com.deflix.app.data.model.Episode
import com.deflix.app.data.model.PageTokens
import com.deflix.app.data.model.PaginatedContent
import com.deflix.app.data.model.Server
import com.deflix.app.data.model.StreamSource
import android.content.Context
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ScraperClient {
    private const val TAG = "ScraperClient"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun fetchHtml(url: String, referer: String = ""): String {
        Log.d(TAG, "fetchHtml: $url")
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "id-ID,id;q=0.9,en;q=0.8")
            .header("Referer", referer.ifBlank { url })
        val request = builder.build()
        val response = client.newCall(request).execute()
        val code = response.code
        Log.d(TAG, "fetchHtml response: $code for $url")
        if (code != 200) {
            Log.w(TAG, "fetchHtml non-200: $code, body=${response.body?.string()?.take(200)}")
            return ""
        }
        return response.body?.string() ?: ""
    }

    fun fetchJson(url: String, referer: String = ""): String {
        Log.d(TAG, "fetchJson: $url")
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Accept-Language", "id-ID,id;q=0.9,en;q=0.8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer.ifBlank { url })
        val request = builder.build()
        val response = client.newCall(request).execute()
        val code = response.code
        val body = response.body?.string() ?: ""
        Log.d(TAG, "fetchJson response: $code, body=${body.take(300)}")
        if (code != 200) {
            Log.w(TAG, "fetchJson non-200: $code for $url")
            return ""
        }
        return body
    }

    fun extractTokensWithWebView(context: Context, url: String): PageTokens {
        Log.d(TAG, "extractTokensWithWebView: $url")
        return try {
            runBlocking {
                TokenExtractor.extractTokens(context, url)
            }
        } catch (e: Exception) {
            Log.e(TAG, "extractTokensWithWebView failed: ${e.message}", e)
            PageTokens()
        }
    }

    private fun decodePageTokens(html: String): PageTokens {
        Log.d(TAG, "decodePageTokens: html length=${html.length}")
        try {
            val encodedTokenRegex = Regex("(\\w+)='([A-Za-z0-9+/=]{15,}\\.([A-Za-z0-9+/=]+\\.){5,}[A-Za-z0-9+/=]+)'")
            val jePvMatch = encodedTokenRegex.find(html)
            if (jePvMatch == null) {
                Log.w(TAG, "decodePageTokens: encoded token variable not found in HTML")
                return PageTokens()
            }
            val varName = jePvMatch.groupValues[1]
            val encoded = jePvMatch.groupValues[2]
            Log.d(TAG, "decodePageTokens: found variable '$varName' length=${encoded.length}")
            val segments = encoded.split(".")
            Log.d(TAG, "decodePageTokens: ${segments.size} segments")
            val allDigits = StringBuilder()
            for ((idx, segment) in segments.withIndex()) {
                try {
                    var padded = segment
                    while (padded.length % 4 != 0) padded += "="
                    val bytes = Base64.decode(padded, Base64.DEFAULT)
                    val text = String(bytes, Charsets.ISO_8859_1)
                    for (ch in text) {
                        if (ch in '0'..'9') allDigits.append(ch)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "decodePageTokens: segment $idx decode failed: ${e.message}")
                }
            }
            Log.d(TAG, "decodePageTokens: total digits=${allDigits.length}")
            val digitStr = allDigits.toString()
            val decodedChars = mutableListOf<Char>()
            var i = 0
            while (i + 2 < digitStr.length) {
                val code = digitStr.substring(i, i + 3).toIntOrNull() ?: break
                if (code in 0..65535) {
                    decodedChars.add(code.toChar())
                }
                i += 3
            }
            val decodedScript = decodedChars.joinToString("")
            Log.d(TAG, "decodePageTokens: decoded script length=${decodedScript.length}")
            Log.d(TAG, "decodePageTokens: decoded script preview=${decodedScript.take(300)}")

            val cMatch = Regex("var\\s+c\\s*=\\s*'([^'']*)'").find(decodedScript)
            val tMatch = Regex("var\\s+t\\s*=\\s*'([^'']*)'").find(decodedScript)
            val verMatch = Regex("var\\s+ver\\s*=\\s*'([^'']*)'").find(decodedScript)
            val apiMatch = Regex("var\\s+c_api_host\\s*=\\s*'([^'']*)'").find(decodedScript)
            val movieIdMatch = Regex("var\\s+movie_id\\s*=\\s*'([^'']*)'").find(decodedScript)
            val initMatch = Regex("initEpisodeList\\('([^']*)'\\s*,\\s*'([^']*)'\\s*,\\s*'([^']*)'\\)").find(decodedScript)

            val tokens = PageTokens(
                c = cMatch?.groupValues?.get(1) ?: "",
                t = tMatch?.groupValues?.get(1) ?: "",
                ver = verMatch?.groupValues?.get(1) ?: "",
                cApiHost = apiMatch?.groupValues?.get(1) ?: "https://api.nonton.bid/c_api",
                movieId = movieIdMatch?.groupValues?.get(1) ?: initMatch?.groupValues?.get(1) ?: "",
                cat = initMatch?.groupValues?.get(2) ?: "",
                tag = initMatch?.groupValues?.get(3) ?: ""
            )
            Log.d(TAG, "decodePageTokens: tokens=$tokens")
            return tokens
        } catch (e: Exception) {
            Log.e(TAG, "decodePageTokens failed: ${e.message}", e)
            return PageTokens()
        }
    }

    fun parseHome(baseUrl: String): Map<String, List<ContentItem>> {
        Log.d(TAG, "parseHome: $baseUrl")
        val html = fetchHtml(baseUrl)
        if (html.isBlank()) {
            Log.w(TAG, "parseHome: empty HTML")
            return emptyMap()
        }
        val doc = Jsoup.parse(html)
        val result = mutableMapOf<String, List<ContentItem>>()

        val sections = doc.select("h4.heading1")
        Log.d(TAG, "parseHome: found ${sections.size} sections")
        for (section in sections) {
            val title = section.select("span").text().trim()
                .replace(Regex("Eps Terbaru \\|.*"), "Eps Terbaru")
                .replace(Regex("Movie Terbaru.*"), "Movie Terbaru")
                .replace(Regex("Serie Terbaru.*"), "Serie Terbaru")
            val container = section.nextElementSibling()
            if (container != null) {
                val items = parseContentItems(container)
                Log.d(TAG, "parseHome section '$title': ${items.size} items")
                if (items.isNotEmpty()) {
                    result[title] = items
                }
            }
        }
        return result
    }

    private fun classifyCardText(text: String): String {
        if (text.isBlank()) return ""
        if (text.matches(Regex("^E\\d+.*", RegexOption.IGNORE_CASE))) return "episode"
        if (text.contains(Regex("\\d{1,2}:\\d{2}(:\\d{2})?"))) return "duration"
        return ""
    }

    fun parseContentItems(container: org.jsoup.nodes.Element): List<ContentItem> {
        val items = mutableListOf<ContentItem>()
        val cards = container.select("div.col-6.col-lg-3")
        for (card in cards) {
            val link = card.selectFirst("a.poster") ?: continue
            val detailUrl = link.attr("href")
            val title = card.selectFirst("span.titit")?.text()?.split("\n")?.firstOrNull()?.trim() ?: ""
            val img = card.selectFirst("img.poster")
            val posterUrl = img?.attr("src") ?: ""
            val typeEl = card.selectFirst("span.type")
            val typeClass = typeEl?.classNames()?.firstOrNull { it != "type" } ?: ""
            val typeText = typeEl?.text()?.trim() ?: ""
            val rateText = card.selectFirst("span.rate")?.text()?.trim() ?: ""
            val ratText = card.selectFirst("span.rat")?.text()?.trim() ?: ""
            val quality = card.selectFirst("span.titit span[style]")?.text()?.trim() ?: ""

            var episode = ""
            var duration = ""

            if (classifyCardText(typeText) == "episode") {
                episode = typeText
            } else if (classifyCardText(typeText) == "duration") {
                duration = typeText
            }

            if (classifyCardText(rateText) == "episode" && episode.isBlank()) {
                episode = rateText
            } else if (classifyCardText(rateText) == "duration" && duration.isBlank()) {
                duration = rateText
            }

            items.add(ContentItem(
                title = title,
                detailUrl = detailUrl,
                posterUrl = posterUrl,
                type = typeClass.ifBlank { typeText },
                episode = episode,
                quality = quality,
                duration = duration,
                rating = ratText
            ))
        }
        return items
    }

    fun parseAll(baseUrl: String, page: Int = 1, query: String = "", genre: String = "",
                  country: String = "", year: String = "", mediaType: String = "",
                  status: String = "", sort: String = ""): PaginatedContent {
        val urlBuilder = StringBuilder("$baseUrl/all?page=$page")
        if (query.isNotBlank()) urlBuilder.append("&q=$query")
        if (genre.isNotBlank() && genre != "c2d0de") urlBuilder.append("&genre=$genre")
        if (country.isNotBlank() && country != "c2d0de") urlBuilder.append("&country=$country")
        if (year.isNotBlank() && year != "c2d0de") urlBuilder.append("&year=$year")
        if (mediaType.isNotBlank() && mediaType != "c2d0de") urlBuilder.append("&media_type=$mediaType")
        if (status.isNotBlank()) urlBuilder.append("&status=$status")

        val url = urlBuilder.toString()
        Log.d(TAG, "parseAll: $url")
        val html = fetchHtml(url)
        if (html.isBlank()) {
            Log.w(TAG, "parseAll: empty HTML")
            return PaginatedContent(emptyList(), page, 1, "0")
        }
        val doc = Jsoup.parse(html)

        val items = mutableListOf<ContentItem>()
        val cards = doc.select("div.col-6.col-lg-3")
        Log.d(TAG, "parseAll: found ${cards.size} cards")
        for (card in cards) {
            val link = card.selectFirst("a.poster") ?: continue
            val detailUrl = link.attr("href")
            val title = card.selectFirst("span.titit")?.text()?.split("\n")?.firstOrNull()?.trim() ?: ""
            val img = card.selectFirst("img.poster")
            val posterUrl = img?.attr("src") ?: ""
            val typeEl = card.selectFirst("span.type")
            val typeClass = typeEl?.classNames()?.firstOrNull { it != "type" } ?: ""
            val typeText = typeEl?.text()?.trim() ?: ""
            val rateText = card.selectFirst("span.rate")?.text()?.trim() ?: ""
            val ratText = card.selectFirst("span.rat")?.text()?.trim() ?: ""
            val quality = card.selectFirst("span.titit span[style]")?.text()?.trim() ?: ""

            var episode = ""
            var duration = ""

            if (classifyCardText(typeText) == "episode") {
                episode = typeText
            } else if (classifyCardText(typeText) == "duration") {
                duration = typeText
            }

            if (classifyCardText(rateText) == "episode" && episode.isBlank()) {
                episode = rateText
            } else if (classifyCardText(rateText) == "duration" && duration.isBlank()) {
                duration = rateText
            }

            items.add(ContentItem(
                title = title,
                detailUrl = detailUrl,
                posterUrl = posterUrl,
                type = typeClass.ifBlank { typeText },
                episode = episode,
                quality = quality,
                duration = duration,
                rating = ratText
            ))
        }

        val resultText = doc.selectFirst("h4.heading1 span")?.text() ?: ""
        val totalMatch = Regex("(\\d+)\\s*Hasil").find(resultText)
        val totalResults = totalMatch?.groupValues?.get(1) ?: ""

        var totalPages = 1
        val paginationSelect = doc.selectFirst("ul.pagination select")
        if (paginationSelect != null) {
            val options = paginationSelect.select("option")
            for (opt in options) {
                val pageNum = opt.text().trim().toIntOrNull()
                if (pageNum != null && pageNum > totalPages) totalPages = pageNum
            }
        } else {
            val paginationEl = doc.selectFirst("div.pagination-index")
            if (paginationEl != null) {
                val pageLinks = paginationEl.select("a, span.current")
                for (el in pageLinks) {
                    val num = el.text().trim().toIntOrNull()
                    if (num != null && num > totalPages) totalPages = num
                }
            }
        }

        return PaginatedContent(items, page, totalPages, totalResults)
    }

    fun parseDetail(baseUrl: String, detailPath: String): DetailInfo {
        val url = if (detailPath.startsWith("http")) detailPath else "$baseUrl$detailPath"
        Log.d(TAG, "parseDetail: $url")
        val html = fetchHtml(url)
        if (html.isBlank()) {
            Log.w(TAG, "parseDetail: empty HTML for $url")
            return DetailInfo()
        }
        val doc = Jsoup.parse(html)

        val titleEl = doc.selectFirst("div.infox h1")
        val rawTitle = titleEl?.text() ?: ""
        val title = rawTitle.replace(Regex("^Nonton\\s+"), "").replace(Regex("\\s*\\[.*"), "").trim()
        val altTitle = doc.selectFirst("span.alter")?.text()?.trim() ?: ""

        val mediaType = when {
            rawTitle.contains(Regex("Episode|Eps", RegexOption.IGNORE_CASE)) -> "tv"
            rawTitle.contains(Regex("\\bMovie\\b", RegexOption.IGNORE_CASE)) -> "movie"
            rawTitle.contains(Regex("\\bFilm\\b", RegexOption.IGNORE_CASE)) -> "movie"
            doc.select("a.btn-svx").size <= 1 && doc.select("a.btn-svr").isEmpty() -> "movie"
            else -> "tv"
        }
        val synopsis = doc.selectFirst("div.sinopsis div.parsum")?.text()?.trim()
            ?: doc.select("div.sinopsis p").text().trim()
            ?: doc.selectFirst("div.mv-description")?.text()?.trim() ?: ""

        val posterUrl = doc.selectFirst("div.thumb img")?.attr("src") ?: ""
        val backdropUrl = doc.selectFirst("div.bigcover img")?.attr("src") ?: ""

        val genres = mutableListOf<String>()
        doc.select("div.gnr a").forEach { genres.add(it.text().trim()) }

        val tokens = decodePageTokens(html)

        var htmlMovieId = ""
        var htmlCat = ""
        var htmlTag = ""

        val servers = mutableListOf<Server>()
        val htmlEpisodes = mutableListOf<Episode>()
        var epIndex = 0
        doc.select("a.btn-svx").forEach { el ->
            val onclick = el.attr("onclick")
            val text = el.text().trim()
            if (onclick.isNotBlank()) {
                val match = Regex("loadEpisode\\('([^']*)'\\s*,\\s*'([^']*)'\\s*,\\s*'([^']*)'\\)").find(onclick)
                if (match != null) {
                    if (htmlMovieId.isBlank()) {
                        htmlMovieId = match.groupValues[1]
                        htmlCat = match.groupValues[2]
                        htmlTag = match.groupValues[3]
                    }
                    servers.add(Server(name = text, id = text, serverType = match.groupValues[2]))
                    epIndex++
                    htmlEpisodes.add(Episode(
                        number = "$epIndex",
                        title = text,
                        url = match.groupValues[1],
                        serverType = match.groupValues[2],
                        lang = match.groupValues[3],
                        movieId = match.groupValues[1],
                        cat = match.groupValues[2],
                        tag = match.groupValues[3]
                    ))
                }
            }
        }
        doc.select("#server_lists a.btn-sv").forEach {
            val name = it.text().trim()
            val onclick = it.attr("onclick")
            val serverTypeMatch = Regex("loadServer\\([^,]*,\\s*[^,]*,\\s*[^,]*,\\s*'([^']*)'").find(onclick)
            if (servers.none { s -> s.name == name }) {
                servers.add(Server(name = name, id = name, serverType = serverTypeMatch?.groupValues?.get(1) ?: ""))
            }
        }

        val finalTokens = tokens.copy(
            movieId = tokens.movieId.ifBlank { htmlMovieId },
            cat = tokens.cat.ifBlank { htmlCat },
            tag = tokens.tag.ifBlank { htmlTag },
            cApiHost = tokens.cApiHost.ifBlank { "https://api.nonton.bid/c_api" }
        )
        Log.d(TAG, "parseDetail: title='$title', mediaType=$mediaType, ${servers.size} servers, ${htmlEpisodes.size} htmlEpisodes, movieId=$htmlMovieId, tokens=$finalTokens")

        return DetailInfo(
            title = title,
            alternativeTitle = altTitle,
            synopsis = synopsis,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            genres = genres,
            episodes = htmlEpisodes,
            servers = servers,
            tokens = finalTokens,
            mediaType = mediaType
        )
    }

    fun loadEpisodesFromApi(
        cApiHost: String,
        movieId: String,
        cat: String,
        tag: String,
        c: String,
        t: String,
        ver: String,
        baseUrl: String
    ): List<Episode> {
        Log.d(TAG, "loadEpisodesFromApi: movieId=$movieId, cat=$cat, tag=$tag, c=$c, t=$t, ver=$ver, host=$cApiHost")
        if (movieId.isBlank() || cApiHost.isBlank()) {
            Log.w(TAG, "loadEpisodesFromApi: blank movieId or cApiHost, skipping")
            return emptyList()
        }
        val url = "$cApiHost/episode.php?is_mob=0&is_uc=0&movie_id=$movieId&cat=$cat&tag=$tag&c=$c&t=$t&ver=$ver"
        val json = try {
            fetchJson(url, referer = baseUrl)
        } catch (e: Exception) {
            Log.e(TAG, "loadEpisodesFromApi fetch failed: ${e.message}", e)
            return emptyList()
        }
        if (json.isBlank()) {
            Log.w(TAG, "loadEpisodesFromApi: empty response")
            return emptyList()
        }
        Log.d(TAG, "loadEpisodesFromApi response: ${json.take(500)}")
        return parseEpisodesFromJson(json)
    }

    private fun parseEpisodesFromJson(json: String): List<Episode> {
        val episodes = mutableListOf<Episode>()
        try {
            val obj = JSONObject(json)
            val activeCat = obj.optString("active_cat", "")
            val activeTag = obj.optString("active_tag", "")
            val firstEpId = obj.optString("first_ep_id", "")
            val serverXid = obj.optString("server_xid", "")
            val movieId = obj.optString("movie_id", "")

            Log.d(TAG, "parseEpisodesFromJson: first_ep_id=$firstEpId, server_xid=$serverXid, movie_id=$movieId, cat=$activeCat, tag=$activeTag")

            val htmlStr = obj.optString("episode_lists", "")
            if (htmlStr.isNotBlank()) {
                Log.d(TAG, "parseEpisodesFromJson: episode_lists HTML length=${htmlStr.length}")
                val doc = Jsoup.parse(htmlStr)
                doc.select("a.btn-svr").forEach { el ->
                    val epId = el.attr("data-epid")
                    val epNumber = el.text().trim()
                    val dataCat = el.attr("data-cat").ifBlank { activeCat }
                    val dataTag = el.attr("data-tag").ifBlank { activeTag }
                    val dataServer = el.attr("data-server")
                    val dataServerXid = el.attr("data-server_xid").ifBlank { serverXid }
                    val dataMovieId = el.attr("data-movieid").ifBlank { movieId }

                    if (epId.isNotBlank()) {
                        episodes.add(Episode(
                            number = epNumber,
                            title = "Episode $epNumber",
                            url = epId,
                            epId = epId,
                            serverXid = dataServerXid,
                            movieId = dataMovieId,
                            cat = dataCat,
                            tag = dataTag
                        ))
                    }
                }
            } else {
                Log.w(TAG, "parseEpisodesFromJson: no episode_lists HTML")
            }

            if (episodes.isEmpty() && firstEpId.isNotBlank()) {
                Log.d(TAG, "parseEpisodesFromJson: using first_ep_id fallback")
                episodes.add(Episode(
                    number = "1",
                    title = "Episode 1",
                    url = firstEpId,
                    epId = firstEpId,
                    serverXid = serverXid,
                    movieId = movieId,
                    cat = activeCat,
                    tag = activeTag
                ))
            }

            Log.d(TAG, "parseEpisodesFromJson: total ${episodes.size} episodes")
            for (ep in episodes.take(3)) {
                Log.d(TAG, "  episode: number=${ep.number}, epId=${ep.epId}, cat=${ep.cat}, tag=${ep.tag}, serverXid=${ep.serverXid}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "parseEpisodesFromJson failed: ${e.message}", e)
        }
        return episodes
    }

    fun getStreamUrlViaApi(
        cApiHost: String,
        episodeId: String,
        cat: String,
        tag: String,
        serverXid: String,
        c: String,
        t: String,
        ver: String,
        baseUrl: String,
        context: Context? = null
    ): List<StreamSource> {
        Log.d(TAG, "getStreamUrlViaApi: epId=$episodeId, cat=$cat, tag=$tag, serverXid=$serverXid, c=$c, t=$t, ver=$ver")
        if (episodeId.isBlank() || cApiHost.isBlank()) {
            Log.w(TAG, "getStreamUrlViaApi: blank episodeId or cApiHost")
            return emptyList()
        }
        val serverUrl = "$cApiHost/server.php?is_mob=0&is_uc=0&episode_id=$episodeId&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
        val serverJson = try {
            fetchJson(serverUrl, referer = baseUrl)
        } catch (e: Exception) {
            Log.e(TAG, "getStreamUrlViaApi server.php failed: ${e.message}", e)
            return emptyList()
        }

        if (serverJson.isBlank()) {
            Log.w(TAG, "getStreamUrlViaApi: empty server.php response")
            return emptyList()
        }

        val sources = mutableListOf<StreamSource>()
        try {
            val serverObj = JSONObject(serverJson)
            val serverData = serverObj.optJSONObject("data")
            if (serverData == null) {
                Log.w(TAG, "getStreamUrlViaApi: no 'data' in server response")
                Log.d(TAG, "getStreamUrlViaApi: full server response: $serverJson")
                return emptyList()
            }
            val ptype = serverData.optString("ptype", "")
            val qua = serverData.optString("qua", "web")
            val res = serverData.optString("res", "480")
            val hydraxId = serverData.optString("hydrax_id", "")
            Log.d(TAG, "getStreamUrlViaApi: ptype=$ptype, qua=$qua, res=$res, hydrax_id=$hydraxId")

            when (ptype) {
                "hydrax", "sb" -> {
                    if (hydraxId.isNotBlank() || serverData.has("hydrax_id")) {
                        val videoUrl = "$cApiHost/video_hydrax.php?is_mob=0&is_uc=0&id=$episodeId&qua=$qua&res=$res&server_id=$serverXid&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
                        Log.d(TAG, "getStreamUrlViaApi: fetching hydrax video")
                        val videoJson = try {
                            fetchJson(videoUrl, referer = baseUrl)
                        } catch (e: Exception) {
                            Log.e(TAG, "getStreamUrlViaApi hydrax fetch failed: ${e.message}", e)
                            ""
                        }
                        if (videoJson.isNotBlank()) {
                            Log.d(TAG, "getStreamUrlViaApi hydrax response: $videoJson")
                            val videoObj = JSONObject(videoJson)
                            val streamUrl = videoObj.optString("hydrax_url", "")
                            Log.d(TAG, "getStreamUrlViaApi: hydrax_url=$streamUrl")
                            if (streamUrl.isNotBlank()) {
                                val abyssHtml = try {
                                    fetchHtml(streamUrl, referer = "https://abysscdn.com/")
                                } catch (e: Exception) {
                                    Log.e(TAG, "getStreamUrlViaApi abyss fetch failed: ${e.message}", e)
                                    ""
                                }
                                if (abyssHtml.isNotBlank()) {
                                    val resolved = StreamResolver.resolveAllQualities(abyssHtml, streamUrl)
                                    if (resolved.isNotEmpty()) {
                                        Log.d(TAG, "getStreamUrlViaApi: resolved ${resolved.size} qualities from player config")
                                        for (r in resolved) {
                                            sources.add(StreamSource(url = r.url, quality = r.quality, type = "mp4", referer = r.referer))
                                        }
                                    } else {
                                        Log.d(TAG, "getStreamUrlViaApi: player config failed, trying datas blob")
                                        val resolvedUrl = resolveAbyssUrl(streamUrl, context)
                                        val resLabel = "${res}p"
                                        sources.add(StreamSource(url = resolvedUrl, quality = resLabel, type = "hls"))

                                        for (altRes in listOf("1080", "720", "480")) {
                                            if (altRes != res) {
                                                val altUrl = "$cApiHost/video_hydrax.php?is_mob=0&is_uc=0&id=$episodeId&qua=$qua&res=$altRes&server_id=$serverXid&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
                                                val altJson = try { fetchJson(altUrl, referer = baseUrl) } catch (e: Exception) { "" }
                                                if (altJson.isNotBlank()) {
                                                    val altObj = JSONObject(altJson)
                                                    val altStream = altObj.optString("hydrax_url", "")
                                                    if (altStream.isNotBlank() && altStream != streamUrl) {
                                                        val altResolved = resolveAbyssUrl(altStream, context)
                                                        Log.d(TAG, "getStreamUrlViaApi: alt quality ${altRes}p=$altResolved")
                                                        sources.add(StreamSource(url = altResolved, quality = "${altRes}p", type = "hls"))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    val resolvedUrl = resolveAbyssUrl(streamUrl, context)
                                    sources.add(StreamSource(url = resolvedUrl, quality = "${res}p", type = "hls"))
                                }
                            } else {
                                Log.w(TAG, "getStreamUrlViaApi: hydrax_url is empty")
                            }
                        }
                    }
                    val sbId = serverData.optString("sb_id", "")
                    if (sbId.isNotBlank()) {
                        val sbUrl = "$cApiHost/video_sb.php?is_mob=0&is_uc=0&id=$episodeId&qua=$qua&res=$res&server_id=$serverXid&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
                        Log.d(TAG, "getStreamUrlViaApi: fetching sb video, sb_id=$sbId")
                        val sbJson = try { fetchJson(sbUrl, referer = baseUrl) } catch (e: Exception) { "" }
                        if (sbJson.isNotBlank()) {
                            Log.d(TAG, "getStreamUrlViaApi sb response: $sbJson")
                            val sbObj = JSONObject(sbJson)
                            val sbUrlVal = sbObj.optString("sb_url", "")
                            if (sbUrlVal.isNotBlank()) {
                                Log.d(TAG, "getStreamUrlViaApi: sb_url=$sbUrlVal")
                                sources.add(StreamSource(url = sbUrlVal, quality = "${res}p (SB)", type = "hls"))
                            }
                        }
                    }
                }
                "p2p" -> {
                    val p2pUrl = "$cApiHost/video_p2p.php?is_mob=0&is_uc=0&id=$episodeId&cat=$cat&tag=$tag&server_id=$serverXid&c=$c&t=$t&ver=$ver"
                    Log.d(TAG, "getStreamUrlViaApi: fetching p2p video")
                    val p2pJson = try { fetchJson(p2pUrl, referer = baseUrl) } catch (e: Exception) { "" }
                    if (p2pJson.isNotBlank()) {
                        Log.d(TAG, "getStreamUrlViaApi p2p response: $p2pJson")
                        val p2pObj = JSONObject(p2pJson)
                        val streamUrl = p2pObj.optString("p2p_url", "")
                        if (streamUrl.isNotBlank() && !streamUrl.contains("#")) {
                            Log.d(TAG, "getStreamUrlViaApi: p2p_url=$streamUrl")
                            sources.add(StreamSource(url = streamUrl, quality = "${res}p", type = "hls"))
                        } else {
                            Log.w(TAG, "getStreamUrlViaApi: p2p_url empty or invalid: $streamUrl")
                        }
                    }
                    val videoUrl = "$cApiHost/video_hydrax.php?is_mob=0&is_uc=0&id=$episodeId&qua=$qua&res=$res&server_id=$serverXid&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
                    val videoJson = try { fetchJson(videoUrl, referer = baseUrl) } catch (e: Exception) { "" }
                    if (videoJson.isNotBlank()) {
                        val videoObj = JSONObject(videoJson)
                        val streamUrl = videoObj.optString("hydrax_url", "")
                        if (streamUrl.isNotBlank()) {
                            Log.d(TAG, "getStreamUrlViaApi: hydrax fallback=$streamUrl")
                            sources.add(StreamSource(url = streamUrl, quality = "${res}p (Hydrax)", type = "hls"))
                        }
                    }
                }
                else -> {
                    Log.d(TAG, "getStreamUrlViaApi: unknown ptype '$ptype', trying hydrax")
                    val videoUrl = "$cApiHost/video_hydrax.php?is_mob=0&is_uc=0&id=$episodeId&qua=$qua&res=$res&server_id=$serverXid&cat=$cat&tag=$tag&server_xid=$serverXid&c=$c&t=$t&ver=$ver"
                    val videoJson = try { fetchJson(videoUrl, referer = baseUrl) } catch (e: Exception) { "" }
                    if (videoJson.isNotBlank()) {
                        val videoObj = JSONObject(videoJson)
                        val streamUrl = videoObj.optString("hydrax_url", "")
                        if (streamUrl.isNotBlank()) {
                            Log.d(TAG, "getStreamUrlViaApi: hydrax_url=$streamUrl")
                            sources.add(StreamSource(url = streamUrl, quality = "${res}p", type = "hls"))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "getStreamUrlViaApi parse failed: ${e.message}", e)
        }

        Log.d(TAG, "getStreamUrlViaApi: returning ${sources.size} sources")
        for (src in sources) {
            Log.d(TAG, "  source: quality=${src.quality}, url=${src.url.take(100)}")
        }
        return sources
    }

    private fun resolveAbyssUrl(url: String, context: Context? = null): String {
        if (!url.contains("abysscdn.com") && !url.contains("abyss.to") && !url.contains("abyssplayer.com")) return url
        val slug = Regex("""[?&]v=([A-Za-z0-9_\-]+)""").find(url)?.groupValues?.get(1) ?: ""
        return if (slug.isNotBlank()) "https://abyssplayer.com/$slug" else url
    }

    fun getStreamUrl(baseUrl: String, episodeId: String, serverType: String = "", lang: String = "ind"): String {
        return ""
    }

    fun extractIframeSrc(html: String): String {
        val doc = Jsoup.parse(html)
        return doc.selectFirst("iframe")?.attr("src") ?: ""
    }

    fun extractStreamSources(iframeUrl: String, referer: String = ""): List<StreamSource> {
        return emptyList()
    }

    fun getDetailUrlFromPath(path: String): String {
        return if (path.startsWith("http")) path else path
    }
}
