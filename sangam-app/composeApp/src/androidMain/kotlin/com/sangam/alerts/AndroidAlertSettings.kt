package com.sangam.alerts

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sangam.ui.Screen
import kotlinx.datetime.Clock

/** Create it while the activity is being created: it registers for the permission result. */
class AndroidAlertSettings(private val activity: ComponentActivity) : AlertSettings {
    private val store = AlertStore(activity)
    private val askPermission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override var on by mutableStateOf(store.since.keys)
        private set
    override var blocked by mutableStateOf(false)
        private set

    override var recent by mutableStateOf(store.recent)
        private set

    /** Alerts arrive, and notifications can be switched off in Android's settings, while the app is away. */
    fun refresh() {
        recent = store.recent
        blocked = on.isNotEmpty() && !Notifications.allowed(activity)
        AlertJob.sync(activity, on.isNotEmpty())
    }

    override fun set(kinds: Set<AlertKind>) {
        store.turnOn(kinds, Clock.System.now())
        on = kinds
        val mustAsk = kinds.isNotEmpty() && !Notifications.allowed(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (mustAsk) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else refresh()
    }

    override fun openSystemSettings() = activity.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))
    )

    override fun sendTest() = Notifications.show(
        activity, Alert(on.first(), "Alerts are working", listOf("This is how Sangam will tell you."), Screen.Today, setOf("test"))
    )
}
