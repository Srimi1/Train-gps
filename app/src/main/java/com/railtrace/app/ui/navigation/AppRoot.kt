package com.railtrace.app.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.railtrace.app.tracking.TrackingController
import com.railtrace.app.ui.AppViewModel
import com.railtrace.app.ui.map.RailMapScreen
import com.railtrace.app.ui.components.OnboardingSheet
import com.railtrace.app.ui.components.rememberReducedMotion
import com.railtrace.app.ui.screens.DebugScreen
import com.railtrace.app.ui.screens.HomeScreen
import com.railtrace.app.ui.screens.LiveRideScreen
import com.railtrace.app.ui.screens.RideHistoryDetailScreen
import com.railtrace.app.ui.screens.RideHistoryScreen
import com.railtrace.app.ui.screens.SearchScreen
import com.railtrace.app.ui.screens.SettingsScreen
import com.railtrace.app.ui.screens.TrainDetailScreen
import com.railtrace.app.ui.theme.RailTheme
import kotlinx.coroutines.launch

private data class StartRequest(val train: String, val boarding: Int, val alarm: Int?)

@Composable
fun AppRoot(
    vm: AppViewModel,
    openLiveTrigger: Int = 0,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = RailTheme.colors
    val reducedMotion = rememberReducedMotion()
    val stack = remember { mutableStateListOf<AppScreen>(AppScreen.Map) }
    val current = stack.lastOrNull() ?: AppScreen.Map
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val showOnboarding by vm.showOnboarding.collectAsStateWithLifecycle()

    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }

    val showMsg: (String) -> Unit = remember {
        { msg ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(msg)
            }
        }
    }
    val pop: () -> Unit = {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    val push: (AppScreen) -> Unit = { screen ->
        if (stack.lastOrNull() != screen) stack.add(screen)
    }
    val selectTab: (AppScreen) -> Unit = { tab ->
        stack.clear()
        stack.add(tab)
    }
    BackHandler(enabled = stack.size > 1) { pop() }

    var pendingStart by remember { mutableStateOf<StartRequest?>(null) }
    fun granted(permission: String) = ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
    fun begin(request: StartRequest) {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            showMsg("Allow precise location to start onboard tracking.")
            return
        }
        if (request.alarm != null && !TrackingController.canNotifyAlarm(ctx)) {
            showMsg("Enable station alarm notifications in Android settings, or turn the alarm off.")
            return
        }
        vm.startRide(request.train, request.boarding) { err ->
            if (err != null) showMsg(err)
            else {
                request.alarm?.let { vm.setWakeUpAlarm(it, 0.0, 1) }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                stack.clear()
                stack.add(AppScreen.Home)
                stack.add(AppScreen.Live)
            }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val request = pendingStart
        pendingStart = null
        if (request != null) begin(request)
    }
    val requestStart: (String, Int, Int?) -> Unit = { train, board, alarm ->
        val request = StartRequest(train, board, alarm)
        val permissions = mutableListOf<String>()
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            permissions += Manifest.permission.ACCESS_FINE_LOCATION
            permissions += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (permissions.isNotEmpty() || alarm != null) && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        if (permissions.isEmpty()) begin(request) else {
            pendingStart = request
            permLauncher.launch(permissions.toTypedArray())
        }
    }

    val active by TrackingController.active.collectAsStateWithLifecycle()

    // Notification deep-link: jump directly to LiveRideScreen whenever tapped.
    LaunchedEffect(openLiveTrigger, active?.rideId) {
        if (openLiveTrigger > 0 && active != null && current != AppScreen.Live) {
            stack.clear()
            stack.add(AppScreen.Home)
            stack.add(AppScreen.Live)
        }
    }

    // Leave LiveRideScreen cleanly if ride ends from notification or End Ride action.
    LaunchedEffect(active, current) {
        if (current == AppScreen.Live && active == null) {
            stack.clear()
            stack.add(AppScreen.Home)
            vm.refreshHome()
        }
    }

    val tabScreen = isTopLevel(current)

    Scaffold(
        containerColor = colors.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabScreen) {
                AppBottomBar(current = current, onSelect = selectTab)
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(100)) togetherWith fadeOut(tween(100))
                    } else {
                        val isTabSwitch = isTopLevel(initialState) && isTopLevel(targetState)
                        if (isTabSwitch) {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                        } else {
                            (fadeIn(tween(210)) + slideInHorizontally(tween(210)) { it / 16 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(140)) { -it / 20 })
                        }
                    }
                },
                label = "screenTransition",
            ) { screen ->
                when (screen) {
                    AppScreen.Map -> RailMapScreen(onOpenTrain = { train, board, destination -> push(AppScreen.Detail(train, board, destination)) })
                    is AppScreen.MapTrip -> RailMapScreen(
                        initialTrain = screen.trainNo,
                        onBack = pop,
                        onOpenTrain = { number, board, destination ->
                            if (number == screen.trainNo && board == null && destination == null) pop()
                            else push(AppScreen.Detail(number, board, destination))
                        },
                    )
                    AppScreen.Home -> HomeScreen(
                        vm = vm,
                        onFindTrain = { query ->
                            pendingSearchQuery = query
                            selectTab(AppScreen.Search)
                        },
                        onOpenTrain = { trainNo -> push(AppScreen.Detail(trainNo)) },
                        onOpenLive = { push(AppScreen.Live) },
                        onOpenRideDetail = { rideId -> push(AppScreen.RideDetail(rideId)) },
                        onOpenHistory = { selectTab(AppScreen.History) },
                        onOpenSettings = { selectTab(AppScreen.Settings) },
                    )

                    AppScreen.Search -> SearchScreen(
                        vm = vm,
                        initialQuery = pendingSearchQuery,
                        onInitialQueryConsumed = { pendingSearchQuery = null },
                        onOpenTrain = { trainNo, boardCode -> push(AppScreen.Detail(trainNo, boardCode)) },
                        showMsg = showMsg,
                    )

                    AppScreen.History -> RideHistoryScreen(
                        vm = vm,
                        onOpenRide = { rideId -> push(AppScreen.RideDetail(rideId)) },
                        onFindTrain = { selectTab(AppScreen.Search) },
                    )

                    is AppScreen.RideDetail -> RideHistoryDetailScreen(
                        vm = vm,
                        rideId = screen.rideId,
                        onBack = pop,
                        onTrackAgain = { trainNo, boardCode -> push(AppScreen.Detail(trainNo, boardCode)) },
                        onDeleted = {
                            showMsg("Ride removed from history")
                            pop()
                        },
                    )

                    is AppScreen.Detail -> TrainDetailScreen(
                        vm = vm,
                        trainNo = screen.trainNo,
                        initialBoardCode = screen.initialBoardCode,
                        destinationCode = screen.destinationCode,
                        onBack = pop,
                        onStartRide = requestStart,
                        onOpenMap = { push(AppScreen.MapTrip(screen.trainNo)) },
                        activeTrainNo = active?.trainNo,
                        onOpenLive = { push(AppScreen.Live) },
                        showMsg = showMsg,
                    )

                    AppScreen.Live -> LiveRideScreen(
                        vm = vm,
                        onBack = pop,
                        onFindTrain = { selectTab(AppScreen.Search) },
                        showMsg = showMsg,
                    )

                    AppScreen.Settings -> SettingsScreen(
                        vm = vm,
                        onOpenDebug = { push(AppScreen.Debug) },
                        showMsg = showMsg,
                    )

                    AppScreen.Debug -> DebugScreen(
                        vm = vm,
                        onBack = pop,
                        showMsg = showMsg,
                    )
                }
            }
        }
    }

    if (showOnboarding) {
        OnboardingSheet(onDismiss = { vm.dismissOnboarding() })
    }
}

private fun isTopLevel(screen: AppScreen): Boolean =
    screen == AppScreen.Map || screen == AppScreen.Home ||
        screen == AppScreen.Search ||
        screen == AppScreen.History ||
        screen == AppScreen.Settings

@Composable
private fun AppBottomBar(current: AppScreen, onSelect: (AppScreen) -> Unit) {
    val colors = RailTheme.colors
    androidx.compose.foundation.layout.Column {
        androidx.compose.material3.HorizontalDivider(color = colors.outline, thickness = 1.dp)
        NavigationBar(containerColor = colors.surface1, tonalElevation = 0.dp) {
            AppTab("Map", Icons.Rounded.Map, current == AppScreen.Map) { onSelect(AppScreen.Map) }
            AppTab("Home", Icons.Rounded.Home, current == AppScreen.Home) { onSelect(AppScreen.Home) }
            AppTab("Search", Icons.Rounded.Search, current == AppScreen.Search) { onSelect(AppScreen.Search) }
            AppTab("History", Icons.Rounded.History, current == AppScreen.History) { onSelect(AppScreen.History) }
            AppTab("Settings", Icons.Rounded.Settings, current == AppScreen.Settings) { onSelect(AppScreen.Settings) }
        }
    }
}

@Composable
private fun RowScope.AppTab(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = RailTheme.colors
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = colors.onAmber,
            selectedTextColor = colors.amber,
            indicatorColor = colors.amber,
            unselectedIconColor = colors.muted,
            unselectedTextColor = colors.muted,
        ),
    )
}
