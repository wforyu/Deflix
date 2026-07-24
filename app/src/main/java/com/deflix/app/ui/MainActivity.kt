package com.deflix.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.deflix.app.R
import com.deflix.app.ui.detail.DetailScreen
import com.deflix.app.ui.home.HomeScreen
import com.deflix.app.ui.navigation.Screen
import com.deflix.app.ui.player.PlayerScreen
import com.deflix.app.ui.search.SearchScreen
import com.deflix.app.ui.settings.SettingsScreen
import com.deflix.app.ui.theme.DeFlixTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var showSplash by remember { mutableStateOf(true) }
            DeFlixTheme {
                if (showSplash) {
                    SplashScreen(onTimeout = { showSplash = false })
                } else {
                    DeFlixNavHost()
                }
            }
        }
    }
}

@Composable
fun SplashScreen(onTimeout: () -> Unit) {
    var visible by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(1800)
        visible = false
        delay(200)
        onTimeout()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (visible) {
            androidx.compose.animation.AnimatedVisibility(
                visible = visible,
                enter = fadeIn(animationSpec = tween(0)) + androidx.compose.animation.scaleIn(
                    initialScale = 0.3f,
                    animationSpec = tween(1000)
                ),
                exit = fadeOut(animationSpec = tween(500))
            ) {
                Text(
                    text = "D",
                    color = Color(0xFFDC3545),
                    fontSize = 120.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.SansSerif
                )
            }
        }
    }
}

@Composable
fun DeFlixNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
        enterTransition = { fadeIn(tween(300)) },
        exitTransition = { fadeOut(tween(300)) }
    ) {
        composable(Screen.Home.route) {
            HomeScreen(navController = navController)
        }

        composable(
            route = Screen.Detail.route,
            enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300)) },
            exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300)) }
        ) { backStackEntry ->
            val detailUrl = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("detailUrl") ?: "",
                "UTF-8"
            )
            DetailScreen(detailUrl = detailUrl, navController = navController)
        }

        composable(
            route = Screen.Player.route,
            enterTransition = { fadeIn(tween(300)) },
            exitTransition = { fadeOut(tween(300)) }
        ) { backStackEntry ->
            val detailUrl = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("detailUrl") ?: "", "UTF-8"
            )
            val episodeNumber = backStackEntry.arguments?.getString("episodeNumber") ?: ""
            val serverId = backStackEntry.arguments?.getString("serverId") ?: ""
            PlayerScreen(
                detailUrl = detailUrl,
                episodeNumber = episodeNumber,
                serverId = serverId,
                navController = navController
            )
        }

        composable(Screen.Search.route) {
            SearchScreen(navController = navController)
        }

        composable(Screen.Settings.route) {
            SettingsScreen(navController = navController)
        }

        composable(
            route = Screen.All.route,
            enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300)) },
            exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300)) }
        ) { backStackEntry ->
            val filterType = backStackEntry.arguments?.getString("filterType") ?: ""
            val filterValue = backStackEntry.arguments?.getString("filterValue") ?: ""
            com.deflix.app.ui.home.AllScreen(filterType = filterType, filterValue = filterValue, navController = navController)
        }
    }
}
