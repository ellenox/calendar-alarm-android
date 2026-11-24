package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ellenox.calendaralarm.application.PhoneMaker
import com.ellenox.calendaralarm.application.RestartCheck
import com.ellenox.calendaralarm.application.RestartGuide

@Composable
fun RestartGuideDialog(
    guide: RestartGuide,
    check: RestartCheck,
    openAutostart: () -> Unit,
    close: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    AppDialog("Alarms after restart", close) {
        Text(check.explanation, color = Muted)
        guide.maker.label?.let { Text("Steps for $it phones", fontWeight = FontWeight.SemiBold) }
        guide.steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${index + 1}.", color = Muted)
                Text(step)
            }
        }
        ActionButton(
            if (guide.maker == PhoneMaker.OTHER) "Open app info" else "Open phone settings",
            openAutostart,
            inverted = true
        )
        TextButton(onClick = { uriHandler.openUri(guide.referencePage) }) {
            Text("More help for this phone (opens browser)")
        }
    }
}

@Composable
fun RestartCard(guide: RestartGuide, show: () -> Unit) {
    val maker = guide.maker.label ?: return
    RaisedPanel {
        Text("Keep alarms after restarts", fontWeight = FontWeight.SemiBold)
        Text(
            "$maker phones can stop apps from starting after a restart, which clears alarms. " +
                "Allow Calendar Alarm to start automatically.",
            color = Muted
        )
        ActionButton("Show me how", show)
    }
}

val RestartCheck.label: String
    get() = when (this) {
        RestartCheck.UNTESTED -> "Not tested yet"
        RestartCheck.WORKING -> "Working"
        RestartCheck.BLOCKED -> "Blocked"
    }

val RestartCheck.explanation: String
    get() = when (this) {
        RestartCheck.UNTESTED ->
            "Android clears every alarm when your phone restarts. Calendar Alarm sets them " +
                "again as soon as your phone lets it start. Some phones block this until you " +
                "allow it."
        RestartCheck.WORKING ->
            "After your last restart, Calendar Alarm started on its own and set your alarms " +
                "again."
        RestartCheck.BLOCKED ->
            "After your last restart, your phone kept Calendar Alarm from starting until you " +
                "opened it, so alarms in that time may have been missed. Follow these steps, " +
                "then restart your phone to check."
    }

/** Display name for detected manufacturer families; null when no specific steps exist. */
val PhoneMaker.label: String?
    get() = when (this) {
        PhoneMaker.XIAOMI -> "Xiaomi, Redmi, and POCO"
        PhoneMaker.HUAWEI -> "Huawei"
        PhoneMaker.HONOR -> "Honor"
        PhoneMaker.OPPO -> "OPPO"
        PhoneMaker.REALME -> "realme"
        PhoneMaker.ONEPLUS -> "OnePlus"
        PhoneMaker.VIVO -> "vivo and iQOO"
        PhoneMaker.SAMSUNG -> "Samsung"
        PhoneMaker.ASUS -> "ASUS"
        PhoneMaker.TRANSSION -> "Tecno, Infinix, and itel"
        PhoneMaker.OTHER -> null
    }
