package com.sangam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sangam.alerts.AndroidAlertSettings
import com.sangam.alerts.alertScreen
import com.sangam.ui.App
import com.sangam.ui.Screen

class MainActivity : ComponentActivity() {
    private lateinit var alerts: AndroidAlertSettings
    private var opened by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        alerts = AndroidAlertSettings(this)
        if (savedInstanceState == null) opened = intent.alertScreen()
        setContent { App(alerts, opened, onOpened = { opened = null }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened = intent.alertScreen()
    }

    override fun onResume() {
        super.onResume()
        alerts.refresh()
    }
}
