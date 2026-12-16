package nz.morningnews.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import nz.morningnews.data.AddChannelResult
import nz.morningnews.data.Channel
import nz.morningnews.data.ChannelEditor
import nz.morningnews.data.Region
import nz.morningnews.data.Topic
import nz.morningnews.data.WakeTime
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.Type

/** A white rounded dialog that scrolls, so it still fits with very large text. */
@Composable
private fun AppDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(16.dp)
                .imePadding()
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun DialogTitle(text: String) {
    Text(text, style = Type.topicHeading, color = Colors.text, modifier = Modifier.semantics { heading() })
}

/** Two buttons at the bottom right, e.g. Cancel and Save. */
@Composable
private fun DialogActions(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

/** A choice button: dark with a tick when chosen, outlined when not. */
@Composable
private fun Choice(label: String, chosen: Boolean, onClick: () -> Unit) {
    PillButton(
        if (chosen) "✓ $label" else label,
        onClick,
        kind = if (chosen) ButtonKind.Filled else ButtonKind.Outlined,
    )
}

/**
 * Add or edit a topic (Figma v1 "Edit topic (dialog)"). [topic] is null when adding.
 * [onRemove] is null when adding, since there's nothing to remove yet.
 */
@Composable
fun TopicDialog(
    topic: Topic?,
    onDismiss: () -> Unit,
    onSave: (name: String, query: String, region: Region) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val name = rememberTextFieldState(topic?.name.orEmpty())
    val query = rememberTextFieldState(topic?.query.orEmpty())
    var region by rememberSaveable { mutableStateOf(topic?.region ?: Region.NZ) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    AppDialog(onDismiss) {
        DialogTitle(if (topic == null) "Add a topic" else "Edit topic")
        LabeledField("Name shown", name, placeholder = "e.g. Rugby")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LabeledField("Search words", query, placeholder = "Same as the name", capitalize = false, wrap = true)
            Text(
                "Tip: use quotes for an exact phrase, OR for either word, and a minus sign to leave a word out (e.g. -gossip).",
                style = Type.meta,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("News from", style = Type.meta)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Region.entries.forEach { r -> Choice(r.label, r == region) { region = r } }
            }
        }
        if (!confirmRemove) {
            DialogActions {
                PillButton("Cancel", onDismiss)
                PillButton(
                    "Save",
                    { onSave(name.text.toString(), query.text.toString(), region) },
                    kind = ButtonKind.Filled,
                    enabled = name.text.isNotBlank(),
                )
            }
        }
        if (onRemove != null && topic != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Colors.divider))
            if (confirmRemove) {
                Text("Remove “${topic.name}”? Its stories will no longer show.", style = Type.body)
                DialogActions {
                    PillButton("Keep it", { confirmRemove = false })
                    PillButton("Remove", onRemove, kind = ButtonKind.Danger)
                }
            } else {
                PillButton("Remove this topic", { confirmRemove = true }, Modifier.fillMaxWidth(), kind = ButtonKind.Danger)
            }
        }
    }
}

/** Set the wake-up time (Figma v1 "Wake-up time (dialog)"): hour, minutes, am or pm. */
@Composable
fun WakeTimeDialog(minutes: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val start = WakeTime.parts(minutes)
    val hour = rememberTextFieldState(start.hour12.toString())
    val minute = rememberTextFieldState("%02d".format(start.minute))
    var pm by rememberSaveable { mutableStateOf(start.pm) }
    var showError by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hour.text, minute.text) { showError = false }
    val big = Type.screenTitle.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)

    AppDialog(onDismiss) {
        DialogTitle("Wake-up time")
        Text("Stories will be ready by this time.", style = Type.body.copy(color = Colors.textMuted))
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InputBox(
                hour,
                Modifier.widthIn(min = 84.dp, max = 104.dp).heightIn(min = 64.dp),
                keyboardType = KeyboardType.Number, capitalize = false, textAlign = TextAlign.Center, style = big,
                inputTransformation = clockDigits(12),
            )
            Text(":", style = big)
            InputBox(
                minute,
                Modifier.widthIn(min = 84.dp, max = 104.dp).heightIn(min = 64.dp),
                keyboardType = KeyboardType.Number, capitalize = false, textAlign = TextAlign.Center, style = big,
                inputTransformation = clockDigits(59),
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            Choice("am", !pm) { pm = false }
            Choice("pm", pm) { pm = true }
        }
        if (showError) {
            Text("Please enter a time like 6:30.", style = Type.body, color = Colors.danger)
        }
        DialogActions {
            PillButton("Cancel", onDismiss)
            PillButton(
                "Save",
                {
                    val m = WakeTime.fromInput(hour.text.toString(), minute.text.toString(), pm)
                    if (m == null) showError = true else onSave(m)
                },
                kind = ButtonKind.Filled,
            )
        }
    }
}

/**
 * Add a video channel (Figma v4 "Add a channel"): paste a link from YouTube's
 * Share button. [onAdd] asks YouTube and adds it; the dialog closes once it's
 * added, or says what went wrong.
 */
@Composable
fun AddChannelDialog(onDismiss: () -> Unit, onAdd: suspend (String) -> AddChannelResult) {
    val link = rememberTextFieldState()
    var checking by rememberSaveable { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(link.text) { if (!checking) problem = null }

    AppDialog(onDismiss) {
        DialogTitle("Add a channel")
        Text("On YouTube, open the channel, tap Share, then Copy link. Paste the link here.", style = Type.body)
        LabeledField("Channel link", link, placeholder = "e.g. youtube.com/@Formula1", capitalize = false, wrap = true)
        problem?.let { Text(it, style = Type.body, color = Colors.danger) }
        DialogActions {
            PillButton("Cancel", onDismiss)
            PillButton(
                if (checking) "Checking…" else "Add",
                {
                    checking = true
                    problem = null
                    scope.launch {
                        val result = try {
                            onAdd(link.text.toString())
                        } finally {
                            checking = false
                        }
                        when (result) {
                            is AddChannelResult.Added -> onDismiss()
                            is AddChannelResult.AlreadyThere -> problem = "“${result.channel.name}” is already in your list."
                            AddChannelResult.NotFound -> problem =
                                "Couldn't find a YouTube channel at that link. Check the link, or try the channel's Share button again."
                            AddChannelResult.Offline -> problem = "No internet right now. Please try again once you're back online."
                            AddChannelResult.Full -> problem =
                                "You can have up to ${ChannelEditor.MAX_CHANNELS} channels. Remove one to add another."
                        }
                    }
                },
                kind = ButtonKind.Filled,
                enabled = !checking && link.text.isNotBlank(),
            )
        }
    }
}

/** Remove a video channel, after asking (Figma v4 "Remove a channel"). */
@Composable
fun RemoveChannelDialog(channel: Channel, onDismiss: () -> Unit, onRemove: () -> Unit) {
    AppDialog(onDismiss) {
        DialogTitle("Remove channel")
        Text("Remove “${channel.name}”? Its videos will no longer show.", style = Type.body)
        DialogActions {
            PillButton("Cancel", onDismiss)
            PillButton("Remove", onRemove, kind = ButtonKind.Danger)
        }
    }
}
