package com.coolestmadona.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.coolestmadona.app.ui.PermissionGateHost
import com.coolestmadona.app.ui.theme.CoolestmadonaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CoolestmadonaTheme {
                PermissionGateHost()
            }
        }
    }
}
