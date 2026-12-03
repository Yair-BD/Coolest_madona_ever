package com.coolestmadona.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.coolestmadona.app.ui.PermissionGateHost
import com.coolestmadona.app.ui.dashboard.DashboardViewModel
import com.coolestmadona.app.ui.headset.HeadsetViewModel
import com.coolestmadona.app.ui.theme.CoolestmadonaTheme

class MainActivity : ComponentActivity() {

    private val dashboardViewModel: DashboardViewModel by viewModels {
        val app = application as CoolestMadonaApplication
        DashboardViewModel.Factory(app.sppBluetoothManager)
    }

    private val headsetViewModel: HeadsetViewModel by viewModels {
        val app = application as CoolestMadonaApplication
        HeadsetViewModel.Factory(app.applicationContext, app.sppBluetoothManager)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CoolestmadonaTheme {
                PermissionGateHost(
                    dashboardViewModel = dashboardViewModel,
                    headsetViewModel = headsetViewModel,
                )
            }
        }
    }
}
