package com.patrolmode

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.patrolmode.ui.AlertBanner
import com.patrolmode.ui.ConnectionBar
import com.patrolmode.ui.DashboardScreen
import com.patrolmode.ui.DesertScreen
import com.patrolmode.ui.FaultsScreen
import com.patrolmode.ui.LocalArabic
import com.patrolmode.ui.Palette
import com.patrolmode.ui.PatrolTheme
import com.patrolmode.ui.SettingsScreen
import com.patrolmode.ui.TripScreen
import com.patrolmode.ui.tr

class MainActivity : ComponentActivity() {

    private val vm: CarViewModel by viewModels()
    private var pendingBtAction: (() -> Unit)? = null

    private val btPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingBtAction?.invoke()
        pendingBtAction = null
    }

    /** Runs [action] once Bluetooth permission is granted (Android 12+ asks at runtime). */
    private fun withBluetooth(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pendingBtAction = action
            btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Phone is mounted in the car: keep the screen on while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val arabic by vm.arabic.collectAsState()
            CompositionLocalProvider(
                LocalArabic provides arabic,
                LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                PatrolTheme { App(vm, ::withBluetooth) }
            }
        }
    }
}

private data class Tab(val en: String, val ar: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Dashboard", "الرئيسية", Icons.Filled.Speed),
    Tab("Faults", "الأعطال", Icons.Filled.Build),
    Tab("Desert", "البر", Icons.Filled.Landscape),
    Tab("Trip", "الرحلة", Icons.Filled.Route),
    Tab("Settings", "الإعدادات", Icons.Filled.Settings),
)

@androidx.compose.runtime.Composable
private fun App(vm: CarViewModel, requestBt: (() -> Unit) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Palette.bg).safeDrawingPadding()) {
        ConnectionBar(vm, requestBt)
        AlertBanner(vm)
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> DashboardScreen(vm)
                1 -> FaultsScreen(vm)
                2 -> DesertScreen(vm)
                3 -> TripScreen(vm)
                else -> SettingsScreen(vm, requestBt)
            }
        }
        NavigationBar(containerColor = Palette.card) {
            tabs.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = tab == i,
                    onClick = { tab = i },
                    icon = { Icon(t.icon, contentDescription = null) },
                    label = { Text(tr(t.en, t.ar)) },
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
