package com.ellenox.calendaralarm.application

/**
 * Manufacturer families whose battery managers can withhold the boot broadcast. Detection only
 * chooses which instructions and settings screens to offer; it never gates scheduling.
 */
enum class PhoneMaker {
    XIAOMI,
    HUAWEI,
    HONOR,
    OPPO,
    REALME,
    ONEPLUS,
    VIVO,
    SAMSUNG,
    ASUS,
    TRANSSION,
    OTHER
}

data class RestartGuide(
    val maker: PhoneMaker,
    val steps: List<String>,
    // Community-maintained per-manufacturer instructions, opened in the browser on request.
    val referencePage: String
)

/** Maps `Build.MANUFACTURER` and `Build.BRAND` to a family; sub-brands share their parent's OS. */
fun phoneMaker(manufacturer: String, brand: String): PhoneMaker {
    val names = "$manufacturer $brand".lowercase()
    return makerNames.entries.firstOrNull { (_, keys) -> keys.any { it in names } }?.key
        ?: PhoneMaker.OTHER
}

// Checked in order: sub-brands such as Honor and realme must win over a shared parent name.
private val makerNames = linkedMapOf(
    PhoneMaker.HONOR to listOf("honor"),
    PhoneMaker.REALME to listOf("realme"),
    PhoneMaker.ONEPLUS to listOf("oneplus"),
    PhoneMaker.XIAOMI to listOf("xiaomi", "redmi", "poco"),
    PhoneMaker.HUAWEI to listOf("huawei"),
    PhoneMaker.OPPO to listOf("oppo"),
    PhoneMaker.VIVO to listOf("vivo", "iqoo"),
    PhoneMaker.SAMSUNG to listOf("samsung"),
    PhoneMaker.ASUS to listOf("asus"),
    PhoneMaker.TRANSSION to listOf("tecno", "infinix", "itel")
)

private const val UNRESTRICTED_STEP =
    "In Calendar Alarm's app info, open Battery and choose Unrestricted (or No restrictions)."

// The status notification returns only if the phone let the app start: an immediate check.
private const val RESTART_STEP =
    "To check, restart your phone and unlock it. Within a minute, the Calendar Alarm " +
        "notification should come back. If it doesn't, your phone is still blocking it."
private const val REFERENCE_SITE = "https://dontkillmyapp.com/"

fun restartGuide(maker: PhoneMaker): RestartGuide {
    val (steps, page) = when (maker) {
        PhoneMaker.XIAOMI -> listOf(
            "Open Security (or Settings › Apps › Permissions) › Autostart and turn on " +
                "Calendar Alarm.",
            "In Calendar Alarm's app info, open Battery saver and choose No restrictions.",
            "Optional: in Recent apps, long-press Calendar Alarm and lock it."
        ) to "xiaomi"
        PhoneMaker.HUAWEI, PhoneMaker.HONOR -> listOf(
            "Open Settings › Battery › App launch (or Phone Manager › App launch).",
            "Find Calendar Alarm, turn off Manage automatically, and allow Auto-launch, " +
                "Secondary launch, and Run in background."
        ) to "huawei"
        PhoneMaker.OPPO, PhoneMaker.REALME, PhoneMaker.ONEPLUS -> listOf(
            "In Calendar Alarm's app info, open Battery usage.",
            "Turn on Allow auto launch (or Auto-launch) and Allow background activity.",
            "If shown, set battery optimisation to Don't optimise."
        ) to maker.name.lowercase()
        PhoneMaker.VIVO -> listOf(
            "Open Settings › Battery › Background power control (or Background power " +
                "consumption management), choose Calendar Alarm, and select Allow background " +
                "power usage.",
            "If your phone has Autostart (Settings › Apps, or i Manager › App manager), turn " +
                "on Calendar Alarm there too."
        ) to "vivo"
        PhoneMaker.SAMSUNG -> listOf(
            UNRESTRICTED_STEP,
            "Open Settings › Battery › Background usage limits › Never sleeping apps and add " +
                "Calendar Alarm.",
            "Make sure Calendar Alarm is not listed under Sleeping or Deep sleeping apps."
        ) to "samsung"
        PhoneMaker.ASUS -> listOf(
            "Open Mobile Manager › Auto-start manager and allow Calendar Alarm.",
            UNRESTRICTED_STEP
        ) to "asus"
        PhoneMaker.TRANSSION -> listOf(
            "Open Phone Master › App auto-start (or Settings › App management › Auto-start) " +
                "and allow Calendar Alarm.",
            UNRESTRICTED_STEP
        ) to "tecno"
        PhoneMaker.OTHER -> listOf(UNRESTRICTED_STEP) to ""
    }
    return RestartGuide(maker, steps + RESTART_STEP, REFERENCE_SITE + page)
}
