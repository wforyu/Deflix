package com.deflix.app.ui.player

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.Rational
import android.view.ViewGroup
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.deflix.app.data.local.PreferencesManager
import com.deflix.app.data.model.DetailInfo
import com.deflix.app.data.model.Episode
import com.deflix.app.data.model.StreamSource
import com.deflix.app.data.remote.ScraperClient
import com.deflix.app.data.model.WatchHistory
import com.deflix.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun isAbyssUrl(url: String): Boolean {
    return url.contains("abysscdn.com") || url.contains("abyss.to") || url.contains("abyssplayer.com")
}

@SuppressLint("SetJavaScriptEnabled")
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
    var currentUrl by remember { mutableStateOf("") }
    var autoNext by remember { mutableStateOf(true) }
    var selectedQualityIndex by remember { mutableIntStateOf(0) }
    var currentTokens by remember { mutableStateOf(com.deflix.app.data.model.PageTokens()) }
    val useWebView = remember { mutableStateOf(false) }

    var currentReferer by remember { mutableStateOf("https://abysscdn.com/") }

    val exoPlayer = remember {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://abysscdn.com/",
                    "Origin" to "https://abysscdn.com",
                    "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
            )
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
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
                        baseUrl = baseUrl,
                        context = context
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
                        baseUrl = baseUrl,
                        context = context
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
                useWebView.value = isAbyssUrl(currentUrl)
                Log.d("PlayerScreen", "Playing: ${currentUrl.take(120)}, useWebView=${useWebView.value}")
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
            useWebView.value = isAbyssUrl(currentUrl)
            Log.d("PlayerScreen", "Setting media item: ${currentUrl.take(120)}, useWebView=${useWebView.value}")
            if (!useWebView.value) {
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
            }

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

    val playerListener = remember {
        object : Player.Listener {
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
    }

    DisposableEffect(Unit) {
        exoPlayer.addListener(playerListener)
        onDispose {
            scope.launch {
                prefs.updateWatchPosition(
                    detailUrl, episodeNumber,
                    exoPlayer.currentPosition, exoPlayer.duration
                )
            }
            exoPlayer.removeListener(playerListener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            if (!useWebView.value && exoPlayer.isPlaying) {
                prefs.updateWatchPosition(
                    detailUrl, episodeNumber,
                    exoPlayer.currentPosition, exoPlayer.duration
                )
            }
        }
    }

    // Immersive mode
    LaunchedEffect(Unit) {
        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Black)
            .systemBarsPadding()
    ) {
        // Video player - takes the top portion
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            if (useWebView.value && currentUrl.isNotBlank()) {
                AbyssWebView(
                    url = currentUrl,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            controllerShowTimeoutMs = 3000
                            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Back button - inside video area top-left
            IconButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .statusBarsPadding()
            ) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = White
                )
            }

            // Auto Next + PIP controls - inside video area top-right
            if (!useWebView.value) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .statusBarsPadding(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = {
                        autoNext = !autoNext
                        scope.launch { prefs.setAutoNext(autoNext) }
                    }) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = "Auto Next",
                            tint = if (autoNext) Red500 else OnSurfaceVariant
                        )
                    }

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
            }
        }

        // Info panel - below video, scrollable
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = detail?.title ?: "",
                color = White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (detail?.mediaType == "movie") "Film" else "Episode $episodeNumber",
                color = OnSurfaceVariant,
                fontSize = 14.sp
            )

            if (streamSources.size > 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Quality:",
                    color = OnSurfaceVariant,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(streamSources) { index, source ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (index == selectedQualityIndex) Red500 else DarkSurface3,
                            modifier = Modifier.clickable {
                                selectedQualityIndex = index
                                currentUrl = source.url
                            }
                        ) {
                            Text(
                                text = source.quality,
                                color = White,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AbyssWebView(
    url: String,
    modifier: Modifier = Modifier
) {
    val TAG = "AbyssWebView"
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    allowFileAccess = true
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val newUrl = request?.url?.toString() ?: return false
                        Log.d(TAG, "shouldOverrideUrlLoading: $newUrl")
                        if (newUrl.contains("abyss.to") || newUrl.contains("abysscdn.com") || newUrl.contains("sssrr.org")) {
                            return false
                        }
                        return false
                    }
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        Log.d(TAG, "onPageStarted: $url")
                    }
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        Log.d(TAG, "onPageFinished: $url")
                        view?.evaluateJavascript(
                            """
                            (function() {
                                var vid = document.querySelector('video');
                                if (vid) {
                                    vid.play();
                                    vid.style.width = '100%';
                                    vid.style.height = '100%';
                                }
                            })();
                            """.trimIndent(), null
                        )
                    }
                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        Log.e(TAG, "WebView error: ${error?.description} for ${request?.url}")
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(webView: WebView?, filePathCallback: ValueCallback<Array<Uri>>?, fileChooserParams: FileChooserParams?): Boolean {
                        return super.onShowFileChooser(webView, filePathCallback, fileChooserParams)
                    }
                }
                Log.d(TAG, "Loading abyss URL: $url")
                loadUrl(url)
            }
        },
        modifier = modifier
    )
}
