package com.deflix.app.ui.player

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.deflix.app.data.local.PreferencesManager
import com.deflix.app.data.model.DetailInfo
import com.deflix.app.data.model.Episode
import com.deflix.app.data.model.StreamSource
import com.deflix.app.data.remote.ScraperClient
import com.deflix.app.data.model.WatchHistory
import com.deflix.app.ui.theme.*
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    detailUrl: String,
    episodeNumber: String,
    serverId: String,
    navController: NavController
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val prefs = remember { PreferencesManager(context) }
    val scope = rememberCoroutineScope()

    var streamSources by remember { mutableStateOf<List<StreamSource>>(emptyList()) }
    var detail by remember { mutableStateOf<DetailInfo?>(null) }
    var apiEpisodes by remember { mutableStateOf<List<Episode>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showControls by remember { mutableStateOf(true) }
    var currentUrl by remember { mutableStateOf("") }
    var autoNext by remember { mutableStateOf(true) }
    var selectedQualityIndex by remember { mutableIntStateOf(0) }
    var currentTokens by remember { mutableStateOf(com.deflix.app.data.model.PageTokens()) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                playWhenReady = true
            }
    }

    LaunchedEffect(Unit) {
        autoNext = prefs.getAutoNext()
        try {
            val baseUrl = prefs.getBaseUrl()
            val fullUrl = if (detailUrl.startsWith("http")) detailUrl else "$baseUrl$detailUrl"
            Log.d("PlayerScreen", "Loading detail for $detailUrl, ep=$episodeNumber")
            val detailData = withContext(Dispatchers.IO) {
                ScraperClient.parseDetail(baseUrl, detailUrl)
            }
            detail = detailData

            var tokens = detailData.tokens
            currentTokens = tokens
            Log.d("PlayerScreen", "HTML Tokens: movieId=${tokens.movieId}, c=${tokens.c}, t=${tokens.t}, ver=${tokens.ver}, host=${tokens.cApiHost}")

            if (tokens.movieId.isBlank() || tokens.c.isBlank()) {
                Log.d("PlayerScreen", "HTML tokens incomplete, trying WebView extraction")
                val webViewTokens = withContext(Dispatchers.IO) {
                    ScraperClient.extractTokensWithWebView(context, fullUrl)
                }
                Log.d("PlayerScreen", "WebView tokens: movieId=${webViewTokens.movieId}, c=${webViewTokens.c}, t=${webViewTokens.t}, ver=${webViewTokens.ver}, cat=${webViewTokens.cat}, tag=${webViewTokens.tag}")
                if (webViewTokens.c.isNotBlank()) {
                    tokens = webViewTokens.copy(
                        movieId = webViewTokens.movieId.ifBlank { tokens.movieId },
                        cat = webViewTokens.cat.ifBlank { tokens.cat },
                        tag = webViewTokens.tag.ifBlank { tokens.tag },
                        cApiHost = webViewTokens.cApiHost.ifBlank { tokens.cApiHost.ifBlank { "https://api.nonton.bid/c_api" } }
                    )
                    currentTokens = tokens
                }
            }

            val episodeData = withContext(Dispatchers.IO) {
                val eps = if (tokens.movieId.isNotBlank() && tokens.c.isNotBlank()) {
                    Log.d("PlayerScreen", "Loading episodes from API...")
                    ScraperClient.loadEpisodesFromApi(
                        cApiHost = tokens.cApiHost,
                        movieId = tokens.movieId,
                        cat = tokens.cat,
                        tag = tokens.tag,
                        c = tokens.c,
                        t = tokens.t,
                        ver = tokens.ver,
                        baseUrl = baseUrl
                    )
                } else {
                    Log.d("PlayerScreen", "No tokens, using HTML episodes: ${detailData.episodes.size}")
                    detailData.episodes
                }
                apiEpisodes = eps
                Log.d("PlayerScreen", "Got ${eps.size} episodes from API")
                for (ep in eps.take(5)) {
                    Log.d("PlayerScreen", "  ep: number=${ep.number}, epId=${ep.epId}, cat=${ep.cat}, tag=${ep.tag}")
                }

                val matchedEp = eps.find {
                    it.number == episodeNumber || it.title == episodeNumber || it.epId == episodeNumber
                }
                Log.d("PlayerScreen", "Matched episode: ${matchedEp?.let { "number=${it.number}, epId=${it.epId}" } ?: "NONE"}")

                if (matchedEp != null && matchedEp.epId.isNotBlank()) {
                    ScraperClient.getStreamUrlViaApi(
                        cApiHost = tokens.cApiHost,
                        episodeId = matchedEp.epId,
                        cat = matchedEp.cat.ifBlank { tokens.cat },
                        tag = matchedEp.tag.ifBlank { tokens.tag },
                        serverXid = matchedEp.serverXid.ifBlank { "f1" },
                        c = tokens.c,
                        t = tokens.t,
                        ver = tokens.ver,
                        baseUrl = baseUrl
                    )
                } else if (matchedEp != null) {
                    ScraperClient.getStreamUrlViaApi(
                        cApiHost = tokens.cApiHost,
                        episodeId = matchedEp.url,
                        cat = matchedEp.cat.ifBlank { tokens.cat },
                        tag = matchedEp.tag.ifBlank { tokens.tag },
                        serverXid = matchedEp.serverXid.ifBlank { "f1" },
                        c = tokens.c,
                        t = tokens.t,
                        ver = tokens.ver,
                        baseUrl = baseUrl
                    )
                } else {
                    Log.w("PlayerScreen", "No matching episode found for '$episodeNumber'")
                    emptyList()
                }
            }
            streamSources = episodeData
            Log.d("PlayerScreen", "Got ${episodeData.size} stream sources")

            if (episodeData.isNotEmpty()) {
                currentUrl = episodeData.first().url
                selectedQualityIndex = 0
                Log.d("PlayerScreen", "Playing: ${currentUrl.take(120)}")
            } else {
                Log.w("PlayerScreen", "No stream sources found!")
            }

            isLoading = false
        } catch (e: Exception) {
            Log.e("PlayerScreen", "Failed to load: ${e.message}", e)
            isLoading = false
        }
    }

    LaunchedEffect(currentUrl) {
        if (currentUrl.isNotBlank()) {
            Log.d("PlayerScreen", "Setting media item: ${currentUrl.take(120)}")
            val mediaItem = if (currentUrl.contains(".m3u8")) {
                MediaItem.Builder()
                    .setUri(currentUrl)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
            } else {
                MediaItem.fromUri(Uri.parse(currentUrl))
            }
            exoPlayer.setMediaItem(mediaItem)
            exoPlayer.prepare()
            exoPlayer.play()

            // Save to watch history
            val watchHistory = WatchHistory(
                title = detail?.title ?: "",
                detailUrl = detailUrl,
                posterUrl = detail?.posterUrl ?: "",
                episodeNumber = episodeNumber,
                serverId = serverId,
                serverName = "",
                currentPosition = 0,
                duration = 0
            )
            prefs.addWatchHistory(watchHistory)
            prefs.setLastEpisode(detailUrl, episodeNumber)
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                Log.d("PlayerScreen", "onPlaybackStateChanged: $playbackState")
                when (playbackState) {
                    Player.STATE_ENDED -> {
                        Log.d("PlayerScreen", "Playback ended, autoNext=$autoNext")
                        if (autoNext) {
                            val episodes = apiEpisodes
                            val currentIndex = episodes.indexOfFirst {
                                it.number == episodeNumber || it.title == episodeNumber || it.epId == episodeNumber
                            }
                            if (currentIndex >= 0 && currentIndex < episodes.size - 1) {
                                val nextEp = episodes[currentIndex + 1]
                                val nextId = nextEp.epId.ifBlank { nextEp.number }
                                navController.navigate(
                                    com.deflix.app.ui.navigation.Screen.Player.createRoute(
                                        detailUrl, nextId, serverId
                                    )
                                ) {
                                    popUpTo(com.deflix.app.ui.navigation.Screen.Player.route) {
                                        inclusive = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                Log.e("PlayerScreen", "ExoPlayer error: ${error.message}", error)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            // Save position
            scope.launch {
                prefs.updateWatchPosition(
                    detailUrl, episodeNumber,
                    exoPlayer.currentPosition, exoPlayer.duration
                )
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Auto-save position periodically
    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            if (exoPlayer.isPlaying) {
                prefs.updateWatchPosition(
                    detailUrl, episodeNumber,
                    exoPlayer.currentPosition, exoPlayer.duration
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Black)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = Red500,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            // Video Player
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                        controllerShowTimeoutMs = 3000
                        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )

            // Back button
            IconButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = White
                )
            }

            // Quality selector + PIP + Auto Next controls
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Auto Next toggle
                IconButton(onClick = {
                    autoNext = !autoNext
                    scope.launch { prefs.setAutoNext(autoNext) }
                }) {
                    Icon(
                        if (autoNext) Icons.Default.SkipNext else Icons.Default.SkipNext,
                        contentDescription = "Auto Next",
                        tint = if (autoNext) Red500 else OnSurfaceVariant
                    )
                }

                // PIP
                IconButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                        activity.enterPictureInPictureMode(params)
                    }
                }) {
                    Icon(
                        Icons.Default.PictureInPictureAlt,
                        contentDescription = "Picture in Picture",
                        tint = White
                    )
                }
            }

            // Bottom info panel
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Black.copy(alpha = 0.7f))
                    .padding(12.dp)
            ) {
                Text(
                    text = detail?.title ?: "",
                    color = White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Episode $episodeNumber",
                    color = OnSurfaceVariant,
                    fontSize = 12.sp
                )

                if (streamSources.size > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Quality:",
                        color = OnSurfaceVariant,
                        fontSize = 11.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(streamSources) { index, source ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (index == selectedQualityIndex) Red500 else DarkSurface3,
                                modifier = Modifier.clickable {
                                    selectedQualityIndex = index
                                    currentUrl = source.url
                                }
                            ) {
                                Text(
                                    text = source.quality,
                                    color = White,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
