package com.deflix.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.deflix.app.data.local.PreferencesManager
import com.deflix.app.data.model.DetailInfo
import com.deflix.app.data.model.Episode
import com.deflix.app.data.remote.ScraperClient
import com.deflix.app.ui.navigation.Screen
import com.deflix.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(detailUrl: String, navController: NavController) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<DetailInfo?>(null) }
    var episodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingEpisodes by remember { mutableStateOf(false) }
    var selectedServer by remember { mutableStateOf("") }
    var expandedSynopsis by remember { mutableStateOf(false) }

    fun loadEpisodesFromApi(cApiHost: String, movieId: String, cat: String, tag: String, c: String, t: String, ver: String) {
        scope.launch {
            isLoadingEpisodes = true
            try {
                val baseUrl = prefs.getBaseUrl()
                Log.d("DetailScreen", "loadEpisodesFromApi: movieId=$movieId, ver=$ver")
                val loadedEpisodes = withContext(Dispatchers.IO) {
                    ScraperClient.loadEpisodesFromApi(cApiHost, movieId, cat, tag, c, t, ver, baseUrl)
                }
                Log.d("DetailScreen", "loadEpisodesFromApi: got ${loadedEpisodes.size} episodes")
                if (loadedEpisodes.isNotEmpty()) {
                    episodes = loadedEpisodes
                }
            } catch (e: Exception) {
                Log.e("DetailScreen", "loadEpisodesFromApi failed: ${e.message}", e)
            }
            isLoadingEpisodes = false
        }
    }

    LaunchedEffect(Unit) {
        scope.launch {
            try {
                val baseUrl = prefs.getBaseUrl()
                val url = if (detailUrl.startsWith("http")) detailUrl else "$baseUrl$detailUrl"
                val data = withContext(Dispatchers.IO) {
                    ScraperClient.parseDetail(baseUrl, detailUrl)
                }
                detail = data
                episodes = data.episodes

                var tokens = data.tokens
                Log.d("DetailScreen", "Detail loaded: title='${data.title}', episodes=${data.episodes.size}, tokens: movieId=${tokens.movieId}, c=${tokens.c}, ver=${tokens.ver}")

                if (tokens.movieId.isBlank() || tokens.c.isBlank()) {
                    Log.d("DetailScreen", "HTML tokens incomplete, trying WebView extraction")
                    val webViewTokens = withContext(Dispatchers.IO) {
                        ScraperClient.extractTokensWithWebView(context, url)
                    }
                    Log.d("DetailScreen", "WebView tokens: movieId=${webViewTokens.movieId}, c=${webViewTokens.c}, t=${webViewTokens.t}, ver=${webViewTokens.ver}, cat=${webViewTokens.cat}, tag=${webViewTokens.tag}")
                    if (webViewTokens.c.isNotBlank()) {
                        tokens = webViewTokens.copy(
                            movieId = webViewTokens.movieId.ifBlank { tokens.movieId },
                            cat = webViewTokens.cat.ifBlank { tokens.cat },
                            tag = webViewTokens.tag.ifBlank { tokens.tag },
                            cApiHost = webViewTokens.cApiHost.ifBlank { tokens.cApiHost.ifBlank { "https://api.nonton.bid/c_api" } }
                        )
                    }
                }

                if (tokens.movieId.isNotBlank() && tokens.c.isNotBlank()) {
                    loadEpisodesFromApi(tokens.cApiHost, tokens.movieId, tokens.cat, tokens.tag, tokens.c, tokens.t, tokens.ver)
                } else if (data.servers.isNotEmpty()) {
                    selectedServer = data.servers.first().id
                }
                isLoading = false
            } catch (e: Exception) {
                Log.e("DetailScreen", "LaunchedEffect failed: ${e.message}", e)
                isLoading = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = OnSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Red500)
            }
        } else {
            detail?.let { info ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(info.backdropUrl.ifBlank { info.posterUrl })
                                    .crossfade(true)
                                    .build(),
                                contentDescription = info.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                DarkBackground
                                            )
                                        )
                                    )
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .offset(y = (-60).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(info.posterUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = info.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DarkSurface3)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = info.title,
                                    color = White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (info.alternativeTitle.isNotBlank()) {
                                    Text(
                                        text = info.alternativeTitle,
                                        color = OnSurfaceVariant,
                                        fontSize = 13.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(info.genres) { genre ->
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = DarkSurface3,
                                            modifier = Modifier.clickable {
                                                navController.navigate(Screen.All.createRoute("genre", genre))
                                            }
                                        ) {
                                            Text(
                                                text = genre,
                                                color = Red500,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (info.synopsis.isNotBlank()) {
                        item {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = "Sinopsis",
                                    color = Red500,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = info.synopsis,
                                    color = OnSurfaceVariant,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    maxLines = if (expandedSynopsis) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandedSynopsis = !expandedSynopsis }
                                )
                                if (info.synopsis.length > 200) {
                                    Text(
                                        text = if (expandedSynopsis) "Tutup" else "Selengkapnya",
                                        color = Red500,
                                        fontSize = 12.sp,
                                        modifier = Modifier.clickable { expandedSynopsis = !expandedSynopsis }
                                    )
                                }
                            }
                        }
                    }

                    if (episodes.isNotEmpty()) {
                        item {
                            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                val isMovie = detail?.mediaType == "movie"
                                Text(
                                    text = if (isMovie) "Putar" else "Episode",
                                    color = Red500,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                        itemsIndexed(episodes) { index, episode ->
                            EpisodeItem(
                                episode = episode,
                                index = index,
                                onClick = {
                                    val epIdentifier = episode.epId.ifBlank { episode.number }
                                    navController.navigate(
                                        Screen.Player.createRoute(
                                            detailUrl,
                                            epIdentifier,
                                            selectedServer.ifBlank { episode.serverXid }
                                        )
                                    )
                                }
                            )
                        }
                    } else if (isLoadingEpisodes) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val isMovie = detail?.mediaType == "movie"
                                Text(
                                    text = if (isMovie) "Putar" else "Episode",
                                    color = Red500,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                CircularProgressIndicator(color = Red500, modifier = Modifier.size(32.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Memuat episode...",
                                    color = OnSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(32.dp)) }
                }
            }
        }
    }
}

@Composable
fun EpisodeItem(episode: Episode, index: Int, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = DarkSurface2
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Red500, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    color = White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = episode.title,
                color = OnSurface,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Default.PlayCircle,
                contentDescription = "Play",
                tint = Red500,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
