package com.railtrace.app.ui.navigation

sealed interface AppScreen {
    data object Map : AppScreen
    data class MapTrip(val trainNo: String) : AppScreen
    data object Home : AppScreen
    data object Search : AppScreen
    data object History : AppScreen
    data object Settings : AppScreen
    data object Debug : AppScreen
    data object Live : AppScreen
    data class Detail(val trainNo: String, val initialBoardCode: String? = null, val destinationCode: String? = null) : AppScreen
    data class RideDetail(val rideId: Long) : AppScreen
}
