package com.railtrace.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.railtrace.app.tracking.TrackingController
import kotlinx.coroutines.launch

sealed interface AppScreen {
    data object Home : AppScreen
    data object Search : AppScreen
    data object Settings : AppScreen
    data object Debug : AppScreen
    data object Live : AppScreen
    data class Detail(val trainNo: String) : AppScreen
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val ctx = LocalContext.current
    val stack = remember { mutableStateListOf<AppScreen>(AppScreen.Home) }
    val current = stack.lastOrNull() ?: AppScreen.Home
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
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
    val push: (AppScreen) -> Unit = { screen -> stack.add(screen) }
    val selectTab: (AppScreen) -> Unit = { tab ->
        stack.clear()
        stack.add(tab)
    }
    BackHandler(enabled = stack.size > 1) { pop() }

    var pendingStart by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val pending = pendingStart
        pendingStart = null
        if (pending != null) {
            val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!fine) {
                showMsg("Location permission is required to read cell info and GPS")
            } else {
                vm.startRide(pending.first, pending.second) { err ->
                    if (err != null) {
                        showMsg(err)
                    } else {
                        stack.clear()
                        stack.add(AppScreen.Live)
                    }
                }
            }
        }
    }
    val requestStart: (String, Int) -> Unit = { trainNo, boardIdx ->
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            vm.startRide(trainNo, boardIdx) { err ->
                if (err != null) {
                    showMsg(err)
                } else {
                    stack.clear()
                    stack.add(AppScreen.Live)
                }
            }
        } else {
            pendingStart = trainNo to boardIdx
            val perms = ArrayList<String>(3)
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            permLauncher.launch(perms.toTypedArray())
        }
    }

    val active by TrackingController.active.collectAsStateWithLifecycle()
    LaunchedEffect(active, current) {
        // Leaving the live screen mounted after "End ride" would strand the user on an empty
        // screen with no bottom bar, so return to Home once the tracked ride is gone.
        if (current == AppScreen.Live && active == null) {
            stack.clear()
            stack.add(AppScreen.Home)
        }
    }
    val tabScreen = current == AppScreen.Home || current == AppScreen.Search || current == AppScreen.Settings

    Scaffold(
        containerColor = Palette.Bg,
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
            when (val s = current) {
                AppScreen.Home -> HomeScreen(
                    vm = vm,
                    onFindTrain = { selectTab(AppScreen.Search) },
                    onOpenLive = { push(AppScreen.Live) },
                    onOpenSettings = { selectTab(AppScreen.Settings) },
                )

                AppScreen.Search -> SearchScreen(
                    vm = vm,
                    onOpenTrain = { push(AppScreen.Detail(it)) },
                )

                is AppScreen.Detail -> TrainDetailScreen(
                    vm = vm,
                    trainNo = s.trainNo,
                    onBack = pop,
                    onStartRide = requestStart,
                    activeTrainNo = active?.trainNo,
                    onOpenLive = { selectTab(AppScreen.Live) },
                )

                AppScreen.Live -> LiveRideScreen(
                    vm = vm,
                    onBack = pop,
                    onFindTrain = { selectTab(AppScreen.Search) },
                )

                AppScreen.Settings -> SettingsScreen(
                    vm = vm,
                    onOpenDebug = { push(AppScreen.Debug) },
                    showMsg = showMsg,
                )

                AppScreen.Debug -> DebugScreen(
                    vm = vm,
                    onBack = pop,
                )
            }
        }
    }
}

@Composable
private fun AppBottomBar(current: AppScreen, onSelect: (AppScreen) -> Unit) {
    NavigationBar(containerColor = Palette.Surface1, tonalElevation = androidx.compose.ui.unit.Dp.Hairline) {
        AppTab("Home", Icons.Rounded.Home, current == AppScreen.Home) { onSelect(AppScreen.Home) }
        AppTab("Search", Icons.Rounded.Search, current == AppScreen.Search) { onSelect(AppScreen.Search) }
        AppTab("Settings", Icons.Rounded.Settings, current == AppScreen.Settings) { onSelect(AppScreen.Settings) }
    }
}

@Composable
private fun RowScope.AppTab(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = Palette.Amber,
            selectedTextColor = Palette.Amber,
            indicatorColor = Palette.Amber.copy(alpha = 0.14f),
            unselectedIconColor = Palette.Muted,
            unselectedTextColor = Palette.Muted,
        ),
    )
}
