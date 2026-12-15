package nz.morningnews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import nz.morningnews.data.WakeTime
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.Type

/** The kinds of button in the design. All are at least 56dp tall with a pill shape. */
enum class ButtonKind { Filled, Outlined, Text, Danger }

@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Outlined,
    enabled: Boolean = true,
    underline: Boolean = false,
) {
    val shape = RoundedCornerShape(28.dp)
    val textColor = when {
        !enabled -> Colors.textMuted
        kind == ButtonKind.Filled -> Colors.surface
        kind == ButtonKind.Danger -> Colors.danger
        else -> Colors.text
    }
    var m = modifier.heightIn(min = 56.dp).clip(shape)
    m = when (kind) {
        ButtonKind.Filled -> m.background(if (enabled) Colors.chosen else Colors.divider)
        ButtonKind.Outlined -> m.background(Colors.surface).border(2.dp, if (enabled) Colors.outline else Colors.divider, shape)
        ButtonKind.Danger -> m.background(Colors.surface).border(2.dp, Colors.danger, shape)
        ButtonKind.Text -> m
    }
    Box(
        m.clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = Type.button,
            color = textColor,
            textAlign = TextAlign.Center,
            textDecoration = if (underline) TextDecoration.Underline else null,
        )
    }
}

/** A section title with the short underline used on the feed's topic panels. */
@Composable
fun SectionHeading(text: String, color: Color = Colors.text, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = Type.topicHeading, color = color, modifier = Modifier.semantics { heading() })
        Box(Modifier.size(width = 56.dp, height = 5.dp).background(color, RoundedCornerShape(3.dp)))
    }
}

/** A text box with its label above, 56dp tall, dark 2dp outline. */
@Composable
fun LabeledField(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    capitalize: Boolean = true,
    wrap: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) Text(label, style = Type.meta)
        InputBox(
            state, Modifier.fillMaxWidth(), placeholder, capitalize = capitalize,
            lineLimits = if (wrap) TextFieldLineLimits.MultiLine(1, 4) else TextFieldLineLimits.SingleLine,
            inputTransformation = if (wrap) NoNewLines else null,
        )
    }
}

@Composable
fun InputBox(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalize: Boolean = true,
    textAlign: TextAlign = TextAlign.Start,
    style: TextStyle = Type.body,
    inputTransformation: InputTransformation? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
) {
    BasicTextField(
        state = state,
        modifier = modifier,
        inputTransformation = inputTransformation,
        lineLimits = lineLimits,
        textStyle = style.copy(color = Colors.text, textAlign = textAlign),
        cursorBrush = SolidColor(Colors.text),
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            keyboardType = keyboardType,
            imeAction = ImeAction.Done,
            autoCorrectEnabled = false,
        ),
        decorator = { inner ->
            Box(
                Modifier
                    .heightIn(min = 56.dp)
                    .border(2.dp, Colors.outline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style, color = Colors.textMuted, textAlign = textAlign, modifier = Modifier.fillMaxWidth())
                }
                inner()
            }
        },
    )
}

/** Search words are one line; wrapping only helps to read long ones. */
private val NoNewLines = InputTransformation {
    if (asCharSequence().contains('\n')) revertAllChanges()
}

/**
 * For the hour and minute boxes: digits only, and typing over a number
 * replaces it (see [WakeTime.keepTyped]), so nobody has to delete first.
 */
fun clockDigits(max: Int) = InputTransformation {
    val typed = asCharSequence().toString()
    if (!typed.all(Char::isDigit)) {
        revertAllChanges()
        return@InputTransformation
    }
    val kept = WakeTime.typedInto(originalText.toString(), typed, max)
    if (kept != typed) {
        replace(0, length, kept)
        placeCursorAtEnd()
    }
}
