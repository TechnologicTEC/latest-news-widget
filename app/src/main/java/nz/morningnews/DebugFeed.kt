package nz.morningnews

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nz.morningnews.data.Article
import nz.morningnews.data.IconCache
import nz.morningnews.data.Ranker
import nz.morningnews.data.Refresher
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.TimeAgo

/**
 * TEMPORARY (phase 4 check): shows the saved stories straight away, then
 * refreshes. With no internet it keeps showing the saved stories and says
 * when they're from. Replaced by the real feed screen in phase 5.
 */
private data class Snapshot(
    val settings: SettingsStore.Settings,
    val byTopic: Map<String, List<Ranker.Scored>>,
    val widget: List<Ranker.Scored>,
    val icons: Map<String, ImageBitmap>,
)

private suspend fun snapshot(services: Services, now: Long): Snapshot = withContext(Dispatchers.IO) {
    val settings = services.settings.current()
    val saved = services.articles.load()
    val byTopic = settings.topics.associate { it.id to Ranker.forTopic(saved[it.id].orEmpty(), now) }
    val hosts = byTopic.values.flatten().mapNotNull { IconCache.hostOf(it.article.sourceUrl) }.toSet()
    val icons = hosts.mapNotNull { h ->
        services.icons.file(h)?.let { f -> BitmapFactory.decodeFile(f.path)?.let { h to it.asImageBitmap() } }
    }.toMap()
    Snapshot(settings, byTopic, Ranker.forWidget(byTopic), icons)
}

@Composable
fun DebugFeed() {
    val ctx = LocalContext.current
    val services = remember { Services.get(ctx) }
    var snap by remember { mutableStateOf<Snapshot?>(null) }
    var refreshing by remember { mutableStateOf(true) }
    var outcome by remember { mutableStateOf<Refresher.Outcome?>(null) }

    LaunchedEffect(Unit) {
        snap = snapshot(services, System.currentTimeMillis())
        outcome = services.refresher.refresh()
        snap = snapshot(services, System.currentTimeMillis())
        refreshing = false
    }

    val now = System.currentTimeMillis()
    val s = snap
    val names = s?.settings?.topics?.associate { it.id to it.name }.orEmpty()
    val updated = s?.settings?.lastUpdated
    val status = when {
        refreshing && updated == null -> "Fetching stories…"
        refreshing -> "Checking for new stories… (showing stories from ${TimeAgo.clock(now, updated!!)})"
        outcome?.allFailed == true && updated != null ->
            "Can't reach the internet. Showing stories from ${TimeAgo.clock(now, updated)}."
        outcome?.allFailed == true -> "Can't reach the internet, and there are no saved stories yet."
        updated != null -> "Updated ${TimeAgo.clock(now, updated)}" +
            (outcome?.failed?.takeIf { it.isNotEmpty() }?.let { " (couldn't update ${it.size} topics)" } ?: "")
        else -> ""
    }

    @Composable
    fun Story(sc: Ranker.Scored, showTopic: Boolean) {
        val a: Article = sc.article
        val host = IconCache.hostOf(a.sourceUrl)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.link))) }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (showTopic) Text(names[a.topicId].orEmpty().uppercase(), fontSize = 13.sp, color = Color(0xFF1E5BD8))
                Text(a.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1A1A1A))
                Text("${a.source} · ${TimeAgo.long(now, a.publishedAt)}", fontSize = 14.sp, color = Color(0xFF4D4D4D))
            }
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF6F1E7)),
                contentAlignment = Alignment.Center,
            ) {
                val icon = host?.let { s?.icons?.get(it) }
                if (icon != null) {
                    Image(icon, contentDescription = null, modifier = Modifier.size(32.dp))
                } else {
                    Text(a.source.take(1).uppercase(), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4D4D4D))
                }
            }
        }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp),
    ) {
        item { Text("Latest News (test list)", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp)) }
        item { Text(status, fontSize = 16.sp, color = Color(0xFF4D4D4D), modifier = Modifier.padding(top = 4.dp)) }
        if (s != null) {
            if (s.widget.isNotEmpty()) {
                item { Text("Widget would show", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp)) }
                s.widget.forEach { sc -> item { Story(sc, showTopic = true) } }
            }
            s.settings.topics.forEach { topic ->
                val list = s.byTopic[topic.id].orEmpty()
                item { Text(topic.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp)) }
                if (list.isEmpty()) item { Text("No stories saved yet.", fontSize = 16.sp, color = Color(0xFF4D4D4D)) }
                list.forEach { sc -> item { Story(sc, showTopic = false) } }
            }
        }
    }
}
