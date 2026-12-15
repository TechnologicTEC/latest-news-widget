package nz.morningnews.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import nz.morningnews.Services
import nz.morningnews.data.Article
import nz.morningnews.data.IconCache
import nz.morningnews.data.TimeAgo
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.TopicColors
import nz.morningnews.ui.theme.Type
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's main screen (Figma: "Compare · Option C revised (underline)"):
 * a strip of topic colours, the header with Refresh, then each topic in its
 * own tinted panel with white story boxes. Tapping a story opens it in the browser.
 */
@Composable
fun FeedScreen(services: Services, onSettings: (() -> Unit)? = null) {
    val settings by services.settings.settings.collectAsState(initial = null)
    val saveCount by services.articles.changes.collectAsState()
    val refreshing by services.refresher.running.collectAsState()
    val saved by produceState<Map<String, List<Article>>?>(null, saveCount) {
        value = withContext(Dispatchers.IO) { services.articles.load() }
    }
    // Ticks every minute so "2 hours ago" stays right while the screen is open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val s = settings
    val a = saved
    val model = remember(s, a, refreshing, now) {
        if (s == null || a == null) null else FeedModel.build(s, a, refreshing, now)
    }
    val ctx = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .background(Colors.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        TopicStrip(model?.sections?.map { it.topic.colorIndex } ?: (0 until 6).toList())
        if (model == null) return@Column
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = WindowInsets.navigationBars.add(WindowInsets(bottom = 32.dp)).asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                Header(model.date, model.status, refreshing, onRefresh = services::refreshNow)
            }
            model.notice?.let { text -> item(key = "notice") { Notice(text) } }
            items(model.sections, key = { it.topic.id }) { section ->
                TopicPanel(section, now, services.icons, iconReload = refreshing) { openLink(ctx, it.link) }
            }
            if (onSettings != null) item(key = "footer") { SettingsLink(onSettings) }
        }
    }
}

/** The thin strip of every topic's colour along the very top. */
@Composable
private fun TopicStrip(colorIndexes: List<Int>) {
    Row(Modifier.fillMaxWidth().height(8.dp)) {
        colorIndexes.forEach { i ->
            Box(Modifier.weight(1f).fillMaxSize().background(TopicColors.of(i).strong))
        }
    }
}

@Composable
private fun Header(date: String, status: String, refreshing: Boolean, onRefresh: () -> Unit) {
    val title = @Composable { modifier: Modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Latest News", style = Type.screenTitle, modifier = Modifier.semantics { heading() })
            Text(date, style = Type.meta)
            if (status.isNotEmpty()) Text(status, style = Type.meta)
        }
    }
    val padding = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp)
    if (LocalDensity.current.fontScale >= 1.5f) {
        // With very large text there's no room side by side, so Refresh goes underneath.
        Column(padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            title(Modifier)
            RefreshButton(refreshing, onRefresh)
        }
    } else {
        Row(
            padding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            title(Modifier.weight(1f))
            RefreshButton(refreshing, onRefresh)
        }
    }
}

@Composable
private fun RefreshButton(refreshing: Boolean, onRefresh: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Colors.surface)
            .border(2.dp, if (refreshing) Colors.textMuted else Colors.outline, RoundedCornerShape(28.dp))
            .clickable(enabled = !refreshing, role = Role.Button, onClick = onRefresh)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("Refresh", style = Type.button, color = if (refreshing) Colors.textMuted else Colors.text)
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = Type.body,
        color = Colors.noticeText,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .background(Colors.noticeBg, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    )
}

@Composable
private fun TopicPanel(
    section: FeedModel.Section,
    now: Long,
    icons: IconCache,
    iconReload: Boolean,
    onOpen: (Article) -> Unit,
) {
    val color = TopicColors.of(section.topic.colorIndex)
    Column(
        Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color.tint)
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                section.topic.name,
                style = Type.topicHeading,
                color = color.strong,
                modifier = Modifier.semantics { heading() },
            )
            Box(Modifier.size(width = 56.dp, height = 5.dp).background(color.strong, RoundedCornerShape(3.dp)))
        }
        section.stories.forEach { story ->
            StoryCard(story, now, icons, iconReload) { onOpen(story) }
        }
        if (section.stories.isEmpty()) {
            Text(
                section.emptyText,
                style = Type.body,
                color = Colors.textMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Colors.surface, RoundedCornerShape(14.dp))
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun StoryCard(story: Article, now: Long, icons: IconCache, iconReload: Boolean, onClick: () -> Unit) {
    val age = TimeAgo.long(now, story.publishedAt)
    val meta = listOf(story.source, age).filter { it.isNotBlank() }.joinToString("  ·  ")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Colors.surface)
            .clickable(onClickLabel = "Open story", role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(story.title, style = Type.headline)
            if (meta.isNotEmpty()) Text(meta, style = Type.meta)
        }
        SiteTile(IconCache.hostOf(story.sourceUrl), story.source, icons, iconReload)
    }
}

/** The 64dp cream tile with the website's icon, or its first letter if there's no icon. */
@Composable
private fun SiteTile(host: String?, source: String, icons: IconCache, reload: Boolean) {
    val bitmap = rememberSiteIcon(host, icons, reload)
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Colors.pageWarm),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
        } else {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Colors.letterTile),
                contentAlignment = Alignment.Center,
            ) {
                // The tile has a fixed size, so its letter doesn't grow with the font size.
                val size = with(LocalDensity.current) { 20.dp.toSp() }
                Text(
                    source.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•",
                    color = Color.White,
                    fontSize = size,
                    lineHeight = size,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Decoded icons, kept for as long as the app is open. */
private val decoded = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun rememberSiteIcon(host: String?, icons: IconCache, reload: Boolean): ImageBitmap? {
    val bitmap by produceState(host?.let { decoded[it] }, host, reload) {
        if (host == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            icons.file(host)
                ?.let { BitmapFactory.decodeFile(it.path) }
                ?.asImageBitmap()
                ?.also { decoded[host] = it }
        }
    }
    return bitmap
}

@Composable
private fun SettingsLink(onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Settings", style = Type.button, textDecoration = TextDecoration.Underline)
        }
    }
}

private fun openLink(ctx: Context, link: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "No web browser found to open this story.", Toast.LENGTH_LONG).show()
    }
}
