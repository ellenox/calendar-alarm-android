package com.ellenox.calendaralarm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ellenox.calendaralarm.R

private val FieldShape = RoundedCornerShape(8.dp)
private val FieldHeight = 44.dp
private const val DOWN_DEGREES = 90f

@Composable
fun GroupLabel(text: String) {
    Text(text, color = Ink, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun FormField(label: String, control: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Ink, style = MaterialTheme.typography.bodyMedium)
        control()
    }
}

@Composable
fun <T> SelectField(
    selected: T,
    options: Map<T, String>,
    description: String,
    select: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val current = options.getValue(selected)
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = FieldHeight).clip(FieldShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, Outline, FieldShape)
                .clickable(role = Role.DropdownList) { open = true }
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    stateDescription = current
                }
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(current, Modifier.weight(1f), Ink, style = MaterialTheme.typography.bodyMedium)
            Icon(
                painterResource(R.drawable.ic_design_chevron),
                contentDescription = null,
                modifier = Modifier.size(16.dp).rotate(DOWN_DEGREES),
                tint = Ink
            )
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        select(value)
                    }
                )
            }
        }
    }
}

@Composable
fun PlainTextField(
    value: String,
    change: (String) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    errorMessage: String? = null
) {
    val style = MaterialTheme.typography.bodyMedium
    BasicTextField(
        value,
        change,
        modifier.heightIn(min = FieldHeight).semantics {
            contentDescription = description
            errorMessage?.let { error(it) }
        },
        singleLine = true,
        textStyle = style.copy(color = Ink),
        cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        decorationBox = { input ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = FieldHeight).clip(FieldShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, Outline, FieldShape)
                    .padding(8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(placeholder, color = Muted, style = style)
                input()
            }
        }
    )
}

@Composable
fun OutlineAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = if (compact) FieldHeight else 48.dp),
        enabled = enabled,
        shape = FieldShape,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink),
        border = BorderStroke(1.dp, Outline),
        contentPadding = if (compact) {
            PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        } else {
            PaddingValues(16.dp)
        }
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun LinkRow(label: String, value: String, onClick: () -> Unit) {
    Column {
        HorizontalDivider(color = Line)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(label, Modifier.weight(1f), Ink, style = MaterialTheme.typography.bodyMedium)
            Text(value, color = Muted, style = MaterialTheme.typography.bodySmall)
            Icon(
                painterResource(R.drawable.ic_design_chevron),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = Muted
            )
        }
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(
            onClick = onClick,
            modifier = Modifier.heightIn(min = FieldHeight),
            colors = ButtonDefaults.textButtonColors(contentColor = Ink),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
