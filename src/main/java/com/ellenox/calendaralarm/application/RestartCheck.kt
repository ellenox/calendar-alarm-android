package com.ellenox.calendaralarm.application

/**
 * Whether the OS let the app start after the most recent phone restart.
 *
 * Android drops every alarm on restart; only a boot broadcast lets the app re-arm them. Several
 * manufacturers withhold that broadcast unless the user allows autostart, and no API reports it.
 * The only evidence is indirect: the app is opened after a restart its boot receivers never saw.
 */
enum class RestartCheck {
    /** No restart observed since install, so autostart behaviour is unknown. */
    UNTESTED,

    /** A boot receiver ran after the most recent restart. */
    WORKING,

    /** The phone restarted and the app did not run until it was opened. */
    BLOCKED
}

/** A boot receiver ran during [bootCount]. */
fun recordBootBroadcast(settings: StoredSettings, bootCount: Int): StoredSettings =
    settings.copy(lastBoot = bootCount, restartCheck = RestartCheck.WORKING)

/**
 * The user opened the app during [bootCount]. A restart no boot receiver recorded means the OS
 * withheld the boot broadcast. Opening the app right after a restart can briefly report BLOCKED
 * before the receiver runs; the receiver then records WORKING.
 */
fun recordAppOpened(settings: StoredSettings, bootCount: Int): StoredSettings =
    when (settings.lastBoot) {
        null -> settings.copy(lastBoot = bootCount)
        bootCount -> settings
        else -> settings.copy(lastBoot = bootCount, restartCheck = RestartCheck.BLOCKED)
    }
