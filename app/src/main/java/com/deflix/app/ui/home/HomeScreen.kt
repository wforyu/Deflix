package com.deflix.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.deflix.app.data.model.ContentItem
import com.deflix.app.data.model.WatchHistory
import com.deflix.app.data.remote.ScraperClient
import com.deflix.app.ui.navigation.Screen
import com.deflix.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavController) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    val scope = rememberCoroutineScope()
    var sections by remember { mutableStateOf<Map<String, List<ContentItem>>>(emptyMap()) }
    var watchHistory by remember { mutableStateOf<List<WatchHistory>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var baseUrl by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        scope.launch {
            watchHistory = prefs.getWatchHistory()
            try {
                baseUrl = prefs.getBaseUrl()
                val data = withContext(Dispatchers.IO) {
                    ScraperClient.parseHome(baseUrl)
                }
                sections = data
                isLoading = false
            } catch (e: Exception) {
                error = e.message
                isLoading = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "DeFlix",
                        color = Red500,
                        fontWeight = FontWeight.Black,
                        fontSize = 24.sp
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground
                ),
                actions = {
                    IconButton(onClick = { navController.navigate(Screen.Search.route) }) {
                        Icon(Icons.Default.Search, "Search", tint = OnSurface)
                    }
                    IconButton(onClick = { navController.navigate(Screen.Settings.route) }) {
                        Icon(Icons.Default.Settings, "Settings", tint = OnSurface)
                    }
                }
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Red500)
            }
        } else if (error != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Error: $error", color = Color.Red)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            isLoading = true
                            error = null
                            scope.launch {
                                try {
                                    baseUrl = prefs.getBaseUrl()
                                    sections = withContext(Dispatchers.IO) {
                                        ScraperClient.parseHome(baseUrl)
                                    }
                                    isLoading = false
                                } catch (e: Exception) {
                                    error = e.message
                                    isLoading = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Red500)
                    ) {
                        Text("Retry")
                    }
                }
            }
        } else {
            val heroItems = remember(sections) {
                sections.values.flatten().take(5)
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Hero Carousel
                if (heroItems.isNotEmpty()) {
                    item {
                        HeroCarousel(
                            items = heroItems,
                            onItemClick = { item ->
                                navController.navigate(Screen.Detail.createRoute(item.detailUrl))
                            }
                        )
                    }
                }

                // Continue Watching Section
                if (watchHistory.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Lanjutkan Menonton")
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(watchHistory.take(10)) { watch ->
                                ContinueWatchingCard(
                                    watch = watch,
                                    onClick = {
                                        navController.navigate(
                                            Screen.Detail.createRoute(watch.detailUrl)
                                        )
                                    }
                                )
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                }

                sections.forEach { (title, items) ->
                    item {
                        SectionHeader(
                            title = title,
                            onSeeAll = {
                                val filterType = when {
                                    title.contains("Movie", ignoreCase = true) -> "media_type"
                                    title.contains("Serie", ignoreCase = true) -> "media_type"
                                    title.contains("Film", ignoreCase = true) -> "media_type"
                                    else -> ""
                                }
                                val filterValue = when {
                                    title.contains("Movie", ignoreCase = true) -> "movie"
                                    title.contains("Serie", ignoreCase = true) -> "tv"
                                    title.contains("Film", ignoreCase = true) -> "movie"
                                    else -> ""
                                }
                                navController.navigate(Screen.All.createRoute(filterType.ifBlank { "none" }, filterValue.ifBlank { "none" }))
                            }
                        )
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items) { item ->
                                ContentCard(item = item, onClick = {
                                    navController.navigate(Screen.Detail.createRoute(item.detailUrl))
                                })
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = OnSurface,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        if (onSeeAll != null) {
            TextButton(onClick = onSeeAll) {
                Text("Lihat Semua", color = Red500, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HeroCarousel(
    items: List<ContentItem>,
    onItemClick: (ContentItem) -> Unit
) {
    if (items.isEmpty()) return

    val pagerState = rememberPagerState(pageCount = { items.size })

    LaunchedEffect(pagerState) {
        while (true) {
            delay(4000)
            val nextPage = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(
                page = nextPage,
                animationSpec = tween(durationMillis = 600)
            )
        }
    }

    val currentItem by remember {
        derivedStateOf {
            if (items.isNotEmpty()) items[pagerState.currentPage] else null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(520.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { pageIndex ->
            val item = items[pageIndex]
            val pageOffset = (
                (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
            ).coerceIn(-1f, 1f)

            val scale = 1f - (kotlin.math.abs(pageOffset) * 0.15f)
            val alpha = 1f - (kotlin.math.abs(pageOffset) * 0.5f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(item.posterUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Bottom gradient overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            DarkBackground.copy(alpha = 0.5f),
                            DarkBackground
                        ),
                        startY = 0f,
                        endY = Float.POSITIVE_INFINITY
                    )
                )
        )

        // Info overlay
        currentItem?.let { item ->
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 20.dp, vertical = 28.dp)
                    .fillMaxWidth()
            ) {
                if (item.type.isNotBlank()) {
                    Text(
                        text = if (item.type == "Movie") "Film" else "Series",
                        color = OnSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Text(
                    text = item.title,
                    color = White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 32.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.episode.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .background(Red500, RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.episode,
                                color = White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (item.duration.isNotBlank()) {
                        Text(
                            text = item.duration,
                            color = OnSurfaceVariant,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (item.rating.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFFE2A428), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.rating,
                                color = White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (item.quality.isNotBlank()) {
                        Text(
                            text = item.quality,
                            color = OnSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { onItemClick(item) },
                        colors = ButtonDefaults.buttonColors(containerColor = White),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Black,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Putar",
                            color = Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    OutlinedButton(
                        onClick = { onItemClick(item) },
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x66FFFFFF)),
                        shape = RoundedCornerShape(6.dp),
                        border = null,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Info",
                            color = White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        // Page indicators
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(items.size) { index ->
                val isSelected = pagerState.currentPage == index
                val width by animateFloatAsState(
                    targetValue = if (isSelected) 20f else 6f,
                    animationSpec = tween(300),
                    label = "indicator"
                )
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(width.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) Red500 else Color(0x88FFFFFF)
                        )
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(watch: WatchHistory, onClick: () -> Unit) {
    val progress = if (watch.duration > 0) (watch.currentPosition.toFloat() / watch.duration.toFloat()).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier
            .width(160.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(90.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurface3)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(watch.posterUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = watch.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = White,
                    modifier = Modifier.size(24.dp)
                )
            }
            // Progress bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(DarkSurface3)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction = progress)
                        .background(Red500)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = watch.title,
            color = OnSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Ep ${watch.episodeNumber}",
            color = Red500,
            fontSize = 10.sp
        )
    }
}

@Composable
fun ContentCard(item: ContentItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DarkSurface3)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.posterUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.episode.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(Red500, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(item.episode, color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (item.duration.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0x99000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(item.duration, color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (item.rating.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(if (item.episode.isNotBlank()) Alignment.TopEnd else Alignment.TopStart)
                        .padding(6.dp)
                        .background(Color(0xFFE2A428), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(item.rating, color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                        )
                    )
                    .padding(8.dp)
            ) {
                Column {
                    Text(
                        text = item.title,
                        color = White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.quality.isNotBlank()) {
                        Text(
                            text = item.quality,
                            color = OnSurfaceVariant,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContentListItem(item: ContentItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(DarkSurface2, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(item.posterUrl)
                .crossfade(true)
                .build(),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(80.dp)
                .height(110.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(DarkSurface3)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = OnSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.type.isNotBlank()) {
                Text(
                    text = if (item.type == "Movie") "Film" else "Series",
                    color = Red500,
                    fontSize = 12.sp
                )
            }
            if (item.episode.isNotBlank()) {
                Text(
                    text = item.episode,
                    color = OnSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            if (item.duration.isNotBlank()) {
                Text(
                    text = item.duration,
                    color = OnSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            if (item.rating.isNotBlank()) {
                Text(
                    text = item.rating,
                    color = Color(0xFFE2A428),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllScreen(filterType: String, filterValue: String, navController: NavController) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    val scope = rememberCoroutineScope()
    var allItems by remember { mutableStateOf<List<ContentItem>>(emptyList()) }
    var currentPage by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }
    var totalResults by remember { mutableStateOf("") }
    var isLoadingMore by remember { mutableStateOf(false) }
    var isInitialLoading by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        scope.launch {
            try {
                val baseUrl = prefs.getBaseUrl()
                val result = withContext(Dispatchers.IO) {
                    ScraperClient.parseAll(
                        baseUrl = baseUrl,
                        page = 1,
                        genre = if (filterType == "genre") filterValue else "",
                        country = if (filterType == "country") filterValue else "",
                        year = if (filterType == "year") filterValue else "",
                        mediaType = if (filterType == "media_type") filterValue else "",
                        status = if (filterType == "status") filterValue else "",
                        query = if (filterType == "q") filterValue else ""
                    )
                }
                allItems = result.items
                totalPages = result.totalPages
                totalResults = result.totalResults
                currentPage = 1
            } catch (e: Exception) {
                e.printStackTrace()
            }
            isInitialLoading = false
        }
    }

    LaunchedEffect(listState) {
        while (true) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItemCount = listState.layoutInfo.totalItemsCount
            if (lastVisible >= totalItemCount - 5 && !isLoadingMore && currentPage < totalPages && !isInitialLoading) {
                isLoadingMore = true
                val nextPage = currentPage + 1
                try {
                    val baseUrl = prefs.getBaseUrl()
                    val result = withContext(Dispatchers.IO) {
                        ScraperClient.parseAll(
                            baseUrl = baseUrl,
                            page = nextPage,
                            genre = if (filterType == "genre") filterValue else "",
                            country = if (filterType == "country") filterValue else "",
                            year = if (filterType == "year") filterValue else "",
                            mediaType = if (filterType == "media_type") filterValue else "",
                            status = if (filterType == "status") filterValue else "",
                            query = if (filterType == "q") filterValue else ""
                        )
                    }
                    allItems = allItems + result.items
                    currentPage = nextPage
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                isLoadingMore = false
            }
            kotlinx.coroutines.delay(300)
        }
    }

    val title = when (filterType) {
        "genre" -> filterValue
        "country" -> filterValue
        "year" -> filterValue
        "media_type" -> if (filterValue == "movie") "Movies" else "Series"
        "status" -> filterValue.replaceFirstChar { it.uppercase() }
        "q" -> filterValue
        else -> "Semua"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, color = OnSurface, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = OnSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            if (totalResults.isNotBlank()) {
                Text(
                    text = "$totalResults Hasil",
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    fontSize = 13.sp
                )
            }
            if (isInitialLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Red500)
                }
            } else {
                LazyColumn(state = listState) {
                    itemsIndexed(allItems) { index, item ->
                        ContentListItem(item = item, onClick = {
                            navController.navigate(Screen.Detail.createRoute(item.detailUrl))
                        })
                    }
                    if (isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Red500,
                                    modifier = Modifier.size(32.dp),
                                    strokeWidth = 3.dp
                                )
                            }
                        }
                    }
                    if (allItems.isNotEmpty() && !isLoadingMore && currentPage >= totalPages) {
                        item {
                            Text(
                                text = "Semua ${allItems.size} item sudah dimuat",
                                color = OnSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
