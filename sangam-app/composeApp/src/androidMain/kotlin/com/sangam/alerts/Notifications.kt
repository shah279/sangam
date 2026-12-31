package com.sangam.alerts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.sangam.MainActivity
import com.sangam.R
import com.sangam.ui.Screen

object Notifications {
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun allowed(context: Context) = manager(context).areNotificationsEnabled()

    fun show(context: Context, alert: Alert) {
        post(context, alert.keys.sorted().joinToString(), alert.kind, alert.opens) {
            setContentTitle(alert.title)
            setContentText(alert.lines.first())
            setStyle(Notification.BigTextStyle().bigText(alert.lines.joinToString("\n")))
        }
        // Without its own summary, Android stacks alerts under one that only opens the app and clears them all.
        post(context, GROUP, alert.kind, Screen.Alerts) {
            setGroupSummary(true)
            setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        }
    }

    private fun post(context: Context, tag: String, kind: AlertKind, opens: Screen, content: Notification.Builder.() -> Unit) {
        val open = PendingIntent.getActivity(
            context, tag.hashCode(),
            Intent(context, MainActivity::class.java).putLink(opens.toLink()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // One channel per kind, so each can also be tuned in Android's own settings.
        manager(context).createNotificationChannel(NotificationChannel(kind.name, kind.title, NotificationManager.IMPORTANCE_DEFAULT))
        manager(context).notify(
            tag, 0,
            Notification.Builder(context, kind.name)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(context.getColor(R.color.notification))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setGroup(GROUP)
                .apply(content)
                .build()
        )
    }
}

private const val GROUP = "alerts"
private const val SCREEN = "screen"
private const val ID = "id"
private const val NAME = "name"

private fun Intent.putLink(link: AlertLink): Intent = putExtra(SCREEN, link.screen).putExtra(ID, link.id).putExtra(NAME, link.name)

/** The screen a tapped alert asks for, or null for a normal launch. */
fun Intent.alertScreen(): Screen? {
    if (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    val screen = getStringExtra(SCREEN) ?: return null
    return AlertLink(screen, getStringExtra(ID).orEmpty(), getStringExtra(NAME).orEmpty()).toScreen()
}
