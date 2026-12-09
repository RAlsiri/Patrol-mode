package com.patrolmode

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.patrolmode.ui.AlertBanner
import com.patrolmode.ui.ConnectionBar
import com.patrolmode.ui.DashboardScreen
import com.patrolmode.ui.DesertScreen
import com.patrolmode.ui.FaultsScreen
import com.patrolmode.ui.LocalArabic
import com.patrolmode.ui.Palette
import com.patrolmode.ui.PatrolTheme
import com.patrolmode.ui.RoadScreen
import com.patrolmode.ui.SettingsScreen
import com.patrolmode.ui.TripScreen
import com.patrolmode.ui.tr

class MainActivity : ComponentActivity() {

    /** App-wide view model: the car connection survives the screen turning off. */
    private val vm: CarViewModel by lazy {
        androidx.lifecycle.ViewModelProvider(
            application as PatrolApp,
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(application),
        )[CarViewModel::class.java]
    }
    private var pendingBtAction: (() -> Unit)? = null

    private val btPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.BLUETOOTH_CONNECT] == true) pendingBtAction?.invoke()
        pendingBtAction = null
    }

    private var pendingLocAction: (() -> Unit)? = null
    private val locPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) pendingLocAction?.invoke()
        pendingLocAction = null
    }

    /** Runs [action] once location permission is granted. */
    private fun withLocation(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else if (pendingLocAction == null) {
            pendingLocAction = action
            locPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    /** Runs [action] once Bluetooth permission is granted (Android 12+ asks at runtime). */
    private fun withBluetooth(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pendingBtAction = action
            val perms = mutableListOf(Manifest.permission.BLUETOOTH_CONNECT)
            // Alerts over Maps/Waze and with the screen off need notifications (Android 13+).
            if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
            btPermission.launch(perms.toTypedArray())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Phone is mounted in the car: keep the screen on while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Reconnect to the saved adapter automatically when the app opens.
        if (savedInstanceState == null && vm.settings.adapterAddress != null) withBluetooth { vm.autoConnect() }
        // GPS speed, speed cameras and parking need location; start it if already allowed (no prompt here).
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) vm.startLocation()

        setContent {
            val arabic by vm.arabic.collectAsState()
            val daylight by vm.daylight.collectAsState()
            val tick by vm.themeTick.collectAsState()
            val theme = remember(daylight, tick) { vm.currentTheme() }
            remember(theme) { com.patrolmode.ui.Palette.apply(theme); theme }
            androidx.compose.runtime.SideEffect {
                window.statusBarColor = theme.bg.toInt()
                window.navigationBarColor = theme.card.toInt()
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = theme.light
                    isAppearanceLightNavigationBars = theme.light
                }
            }
            CompositionLocalProvider(
                LocalArabic provides arabic,
                LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                PatrolTheme { App(vm, ::withBluetooth, ::withLocation) }
            }
        }
    }
}

private data class Tab(val en: String, val ar: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Dashboard", "الرئيسية", Icons.Filled.Speed),
    Tab("Faults", "الأعطال", Icons.Filled.Build),
    Tab("Road", "الطريق", Icons.Filled.Map),
    Tab("Desert", "البر", Icons.Filled.Landscape),
    Tab("Trip", "الرحلة", Icons.Filled.Route),
    Tab("Power", "الأداء", Icons.Filled.Timer),
)

@androidx.compose.runtime.Composable
private fun App(vm: CarViewModel, requestBt: (() -> Unit) -> Unit, requestLocation: (() -> Unit) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val settingsTab = 99
    Column(Modifier.fillMaxSize().background(Palette.bg).safeDrawingPadding()) {
        ConnectionBar(vm, requestBt, openSettings = { tab = settingsTab })
        AlertBanner(vm)
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> DashboardScreen(vm, openFaults = { tab = 1 })
                1 -> FaultsScreen(vm)
                2 -> RoadScreen(vm, requestLocation)
                3 -> DesertScreen(vm, requestLocation)
                4 -> TripScreen(vm)
                5 -> com.patrolmode.ui.PerformanceScreen(vm)
                else -> SettingsScreen(vm, requestBt)
            }
        }
        NavigationBar(containerColor = Palette.card) {
            tabs.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = tab == i,
                    onClick = { tab = i },
                    icon = { Icon(t.icon, contentDescription = null) },
                    label = { Text(tr(t.en, t.ar), maxLines = 1, fontSize = 11.sp, softWrap = false) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Palette.bg,
                        indicatorColor = Palette.gold,
                        unselectedIconColor = Palette.dim,
                        selectedTextColor = Palette.gold,
                        unselectedTextColor = Palette.dim,
                    ),
                )
            }
        }
    }
}
