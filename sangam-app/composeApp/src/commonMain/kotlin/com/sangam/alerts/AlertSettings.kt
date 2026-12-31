package com.sangam.alerts

/** Which alerts are on. Android provides it; platforms without alerts leave it out. */
interface AlertSettings {
    /** Backed by Compose state, so screens follow changes. */
    val on: Set<AlertKind>

    /** Some alerts are on, but the system does not let the app show notifications. */
    val blocked: Boolean

    /** Newest first. */
    val recent: List<PastAlert>

    fun set(kinds: Set<AlertKind>)
    fun openSystemSettings()
    fun sendTest()
}
