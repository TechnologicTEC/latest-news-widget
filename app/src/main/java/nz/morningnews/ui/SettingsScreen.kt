package nz.morningnews.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nz.morningnews.Services
import nz.morningnews.data.Channel
import nz.morningnews.data.ChannelEditor
import nz.morningnews.data.Region
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.TimeAgo
import nz.morningnews.data.Topic
import nz.morningnews.data.TopicEditor
import nz.morningnews.data.WakeTime
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.TopicColors
import nz.morningnews.ui.theme.Type

/** "NZ news", "US news"… as shown under each topic. */
fun Region.newsLabel(): String = when (this) {
    Region.NZ -> "NZ news"
    Region.US -> "US news"
    Region.UK -> "UK news"
    Region.AU -> "Australian news"
}

/**
 * Settings (Figma v1 "Settings", restyled to the v3 colours): the topics with
 * Edit buttons, Add a topic, the wake-up time, and when stories were last fetched.
 */
@Composable
fun SettingsScreen(services: Services, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val settings by services.settings.settings.collectAsState(initial = null)
    val refreshing by services.refresher.running.collectAsState()
    // Which dialog is open: a topic id, "new" for Add a topic, or null.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var wakeOpen by rememberSaveable { mutableStateOf(false) }
    var addingChannel by rememberSaveable { mutableStateOf(false) }
    // The channel whose Remove was tapped, by id.
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val s = settings ?: return

    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val dir = LocalLayoutDirection.current
    LazyColumn(
        // The list stops below the status bar, so nothing scrolls under the clock.
        Modifier
            .fillMaxSize()
            .background(Colors.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contentPadding = PaddingValues(
            start = insets.calculateStartPadding(dir) + 16.dp,
            end = insets.calculateEndPadding(dir) + 16.dp,
            top = 16.dp,
            bottom = insets.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { PillButton("‹  Back to news", onBack, kind = ButtonKind.Text, modifier = Modifier.padding(start = 0.dp)) }
        item {
            Text("Settings", style = Type.screenTitle, modifier = Modifier.semantics { heading() })
        }
        item { SectionHeading("Your topics") }
        item { Text("Tap Edit to change what each topic searches for.", style = Type.meta) }
        items(s.topics, key = { it.id }) { topic -> TopicRow(topic) { editing = topic.id } }
        item {
            if (TopicEditor.canAdd(s.topics)) {
                PillButton("+  Add a topic", { editing = NEW }, Modifier.fillMaxWidth(), kind = ButtonKind.Filled)
            } else {
                Text(
                    "You can follow up to ${TopicEditor.MAX_TOPICS} topics. Remove one to add another.",
                    style = Type.meta,
                )
            }
        }
        item { SectionHeading("Video channels") }
        item { Text("The newest videos from these channels show in the app and on the widget.", style = Type.meta) }
        items(s.channels, key = { "channel:" + it.id }) { channel -> ChannelRow(channel) { removing = channel.id } }
        item {
            if (ChannelEditor.canAdd(s.channels)) {
                PillButton("+  Add a channel", { addingChannel = true }, Modifier.fillMaxWidth(), kind = ButtonKind.Filled)
            } else {
                Text(
                    "You can have up to ${ChannelEditor.MAX_CHANNELS} channels. Remove one to add another.",
                    style = Type.meta,
                )
            }
        }
        item { SectionHeading("Morning refresh") }
        item { WakeCard(s.wakeMinutes) { wakeOpen = true } }
        item { LastUpdated(s, refreshing, onRefresh = services::refreshNow) }
    }

    editing?.let { id ->
        val topic = s.topics.firstOrNull { it.id == id }
        if (id != NEW && topic == null) return@let // It was just removed.
        TopicDialog(
            topic = topic,
            onDismiss = { editing = null },
            onSave = { name, query, region ->
                services.saveTopic(topic, name, query, region)
                editing = null
            },
            onRemove = topic?.let { t ->
                {
                    services.removeTopic(t.id)
                    editing = null
                }
            },
        )
    }
    if (addingChannel) {
        AddChannelDialog(onDismiss = { addingChannel = false }, onAdd = services::addChannel)
    }
    removing?.let { id ->
        val channel = s.channels.firstOrNull { it.id == id } ?: return@let // Already removed.
        RemoveChannelDialog(
            channel,
            onDismiss = { removing = null },
            onRemove = {
                services.removeChannel(id)
                removing = null
            },
        )
    }
    if (wakeOpen) {
        WakeTimeDialog(
            minutes = s.wakeMinutes,
            onDismiss = { wakeOpen = false },
            onSave = {
                services.setWakeMinutes(it)
                wakeOpen = false
            },
        )
    }
}

private const val NEW = "\u0000new"

@Composable
private fun TopicRow(topic: Topic, onEdit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Colors.surface, RoundedCornerShape(14.dp))
            .border(1.dp, Colors.divider, RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(topic.name, style = Type.headline, color = TopicColors.of(topic.colorIndex).strong)
            Text("${topic.query}  ·  ${topic.region.newsLabel()}", style = Type.meta)
        }
        PillButton("Edit", onEdit)
    }
}

@Composable
private fun ChannelRow(channel: Channel, onRemove: () -> Unit) {
    val box = Modifier
        .fillMaxWidth()
        .background(Colors.surface, RoundedCornerShape(14.dp))
        .border(1.dp, Colors.divider, RoundedCornerShape(14.dp))
        .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
    val text = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(channel.name, style = Type.headline)
            ChannelEditor.linkText(channel)?.let { Text(it, style = Type.meta) }
        }
    }
    if (LocalDensity.current.fontScale >= 1.5f) {
        // With very large text there's no room side by side, so Remove goes underneath.
        Column(box, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            text(Modifier)
            PillButton("Remove", onRemove)
        }
    } else {
        Row(box, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f))
            PillButton("Remove", onRemove)
        }
    }
}

@Composable
private fun WakeCard(minutes: Int, onChange: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Colors.surface, RoundedCornerShape(14.dp))
            .border(1.dp, Colors.divider, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("New stories are fetched just before this time each morning.", style = Type.body)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Wake-up time", style = Type.meta)
                Text(WakeTime.format(minutes), style = Type.screenTitle)
            }
            PillButton("Change", onChange)
        }
    }
}

@Composable
private fun LastUpdated(s: SettingsStore.Settings, refreshing: Boolean, onRefresh: () -> Unit) {
    val now = System.currentTimeMillis()
    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val text = when {
            refreshing -> "Getting new stories…"
            s.lastUpdated != null -> "Last updated ${TimeAgo.clock(now, s.lastUpdated, sayToday = true)}"
            else -> "No stories fetched yet."
        }
        Text(text, style = Type.meta, textAlign = TextAlign.Center)
        PillButton("Refresh now", onRefresh, kind = ButtonKind.Text, enabled = !refreshing, underline = true)
    }
}
