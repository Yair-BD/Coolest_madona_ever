package com.coolestmadona.app

import android.app.Application
import com.coolestmadona.app.bluetooth.SppBluetoothManager

class CoolestMadonaApplication : Application() {

    /**
     * Application-scoped Classic Bluetooth SPP manager so configuration changes
     * (screen rotations, dark mode toggles) never tear down an active RFCOMM link.
     */
    val sppBluetoothManager: SppBluetoothManager by lazy {
        SppBluetoothManager(this)
    }

    override fun onTerminate() {
        sppBluetoothManager.shutdown()
        super.onTerminate()
    }
}
