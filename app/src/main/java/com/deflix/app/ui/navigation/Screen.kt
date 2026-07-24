package com.deflix.app.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Detail : Screen("detail/{detailUrl}") {
        fun createRoute(detailUrl: String) = "detail/${java.net.URLEncoder.encode(detailUrl, "UTF-8")}"
    }
    object Player : Screen("player/{detailUrl}/{episodeNumber}/{serverId}") {
        fun createRoute(detailUrl: String, episodeNumber: String, serverId: String) =
            "player/${java.net.URLEncoder.encode(detailUrl, "UTF-8")}/$episodeNumber/$serverId"
    }
    object Search : Screen("search")
    object Settings : Screen("settings")
    object All : Screen("all/{filterType}/{filterValue}") {
        fun createRoute(filterType: String, filterValue: String) = "all/$filterType/$filterValue"
    }
}
