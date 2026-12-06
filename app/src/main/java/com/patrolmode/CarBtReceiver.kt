package com.patrolmode

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModelProvider
import com.patrolmode.data.Settings

/**
 * Wakes the app when the phone joins the car's own Bluetooth (radio / hands-free),
 * which happens every time the Patrol is switched on. Then it connects to the OBD
 * adapter and runs the start-up check, even if the app was closed.
 */
class CarBtReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        val settings = Settings(context)
        val car = settings.carBtAddress ?: return
        if (dev?.address != car || settings.adapterAddress == null) return

        val app = context.applicationContext as PatrolApp
        val ar = settings.arabic
        // Keep the process alive with the foreground service; Android may refuse this from
        // the background, in which case a tap on the notification opens the app and it connects.
        val started = DriveService.start(app, if (ar) "السيارة اشتغلت – قاعد أتصل وأفحص…" else "Car started – connecting and checking…").isSuccess
        if (started) {
            val vm = ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[CarViewModel::class.java]
            vm.carBluetoothConnected()
        } else {
            DriveService.alert(app, if (ar) "🚗 السيارة اشتغلت" else "🚗 Car started",
                if (ar) "اضغط هني عشان أفحص السيارة" else "Tap to check the car")
        }
    }
}
