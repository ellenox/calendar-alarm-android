package com.ellenox.calendaralarm.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ellenox.calendaralarm.R

@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (title.isNotBlank()) {
            Text(title, color = Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Line),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp
        ) {
            Column(
                Modifier.background(
                    Brush.linearGradient(listOf(Raised, MaterialTheme.colorScheme.surface))
                ),
                content = content
            )
        }
    }
}

@Composable
fun SettingsOptionRow(
    title: String,
    value: String = "",
    @DrawableRes leading: Int? = null,
    valueColor: Color = Muted,
    valueWeight: FontWeight = FontWeight.Normal,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val action = if (onClick == null) {
        Modifier
    } else {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(action).heightIn(min = 58.dp)
                .padding(horizontal = 18.dp, vertical = 17.dp)
        ) {
            val valueWidth = maxWidth * 0.48f
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                leading?.let {
                    Icon(
                        painterResource(it),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = Ink
                    )
                }
                Text(title, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                if (value.isNotEmpty()) {
                    Text(
                        value,
                        Modifier.widthIn(max = valueWidth),
                        color = valueColor,
                        fontSize = 14.sp,
                        fontWeight = valueWeight,
                        textAlign = TextAlign.End
                    )
                }
                if (onClick != null && showChevron) {
                    Icon(
                        painterResource(R.drawable.ic_design_chevron),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = Muted
                    )
                }
            }
        }
        HorizontalDivider(color = Line)
    }
}

@Composable
fun SettingsRow(title: String, value: String = "", onClick: (() -> Unit)? = null) {
    val action = if (onClick == null) {
        Modifier
    } else {
        Modifier.clickable(
            role = Role.Button,
            onClick = onClick
        )
    }
    Column {
        Row(
            Modifier.fillMaxWidth().then(action).padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title)
                if (value.isNotEmpty()) {
                    Text(
                        value,
                        color = Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (onClick != null) Text("›", color = Muted)
        }
        HorizontalDivider(
            color = Line.copy(alpha = 0.55f),
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
fun AppDialog(
    title: String,
    close: () -> Unit,
    safeInsets: WindowInsets = WindowInsets.safeDrawing,
    showDone: Boolean = true,
    doneLabel: String = "Done",
    headerLabel: String = "",
    showClose: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(Modifier.windowInsetsPadding(safeInsets)) {
            val dialogMaxHeight = maxHeight * 0.85f
            Surface(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(20.dp),
                shape = RoundedCornerShape(26.dp),
                color = Paper,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp
            ) {
                Column(
                    Modifier.heightIn(
                        max = dialogMaxHeight
                    ).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (headerLabel.isNotEmpty()) {
                                    Text(headerLabel, color = Muted, fontSize = 14.sp)
                                }
                                Text(title, style = MaterialTheme.typography.titleLarge)
                            }
                            if (showClose) {
                                IconButton(onClick = close, modifier = Modifier.size(44.dp)) {
                                    Icon(
                                        painterResource(R.drawable.ic_design_close),
                                        contentDescription = "Close",
                                        modifier = Modifier.size(22.dp),
                                        tint = Ink
                                    )
                                }
                            }
                        }
                        content()
                    }
                    if (showDone) ActionButton(doneLabel, close, inverted = doneLabel != "Done")
                }
            }
        }
    }
}

@Composable
fun ChoiceRow(label: String, description: String = "", selected: Boolean, select: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = select)
            .heightIn(min = 48.dp).padding(vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(
            selected,
            onClick = null,
            modifier = Modifier.padding(top = 3.dp).size(20.dp),
            colors = RadioButtonDefaults.colors(selectedColor = Ink, unselectedColor = Muted)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            if (description.isNotEmpty()) {
                Text(
                    description,
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
