package com.sangam.alerts

import android.content.Context
import kotlinx.datetime.Instant
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.days

/** Remembers which alerts are on, since when, and what was already reported. */
class AlertStore(context: Context) {
    private val settings = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private val reported = context.getSharedPreferences("alerts_seen", Context.MODE_PRIVATE)

    val since: Map<AlertKind, Instant>
        get() = AlertKind.entries.filter { it.name in settings }.associateWith { Instant.fromEpochMilliseconds(settings.getLong(it.name, 0)) }

    fun turnOn(kinds: Set<AlertKind>, now: Instant) {
        val already = since
        settings.edit().apply {
            AlertKind.entries.forEach { if (it !in kinds) remove(it.name) else if (it !in already) putLong(it.name, now.toEpochMilliseconds()) }
            remove(CHECKED)
        }.apply()
    }

    /** The update that was last looked at. */
    var checked: String?
        get() = settings.getString(CHECKED, null)
        set(value) = settings.edit().putString(CHECKED, value).apply()

    val seen: Set<String> get() = reported.all.keys

    val recent: List<PastAlert>
        get() = settings.getString(RECENT, null)?.let { runCatching { Json.decodeFromString<List<PastAlert>>(it) }.getOrNull() }.orEmpty()

    fun markShown(alert: Alert, now: Instant) {
        val past = PastAlert(alert.title, alert.lines.joinToString("\n"), now, alert.opens.toLink())
        settings.edit().putString(RECENT, Json.encodeToString((listOf(past) + recent).filter { it.at > now - KEEP }.take(MAX_RECENT))).apply()
        val expired = (now - KEEP).toEpochMilliseconds()
        reported.edit().apply {
            reported.all.forEach { (key, at) -> if ((at as Long) < expired) remove(key) }
            alert.keys.forEach { putLong(it, now.toEpochMilliseconds()) }
        }.apply()
    }

    private companion object {
        const val CHECKED = "checked"
        const val RECENT = "recent"
        const val MAX_RECENT = 20
        val KEEP = 30.days
    }
}
