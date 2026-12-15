package nz.morningnews

import android.content.Intent
import android.net.Uri
import android.util.Xml
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nz.morningnews.data.GoogleNewsRssSource
import nz.morningnews.data.Ranker
import nz.morningnews.data.RssParser
import nz.morningnews.data.StarterTopics
import nz.morningnews.data.TimeAgo
import nz.morningnews.data.Topic
import nz.morningnews.data.UrlConnectionHttp

/**
 * TEMPORARY (phase 3 check): fetches the starter topics and lists what comes back,
 * so real headlines can be checked on the phone. Replaced by the real feed screen in phase 5.
 */
private data class DebugResult(
    val perTopic: List<Pair<Topic, Result<List<Ranker.Scored>>>>,
    val widget: List<Ranker.Scored>,
    val millis: Long,
)

private suspend fun loadAll(): DebugResult = coroutineScope {
    val started = System.currentTimeMillis()
    val source = GoogleNewsRssSource(UrlConnectionHttp(), RssParser { Xml.newPullParser() })
    val now = System.currentTimeMillis()
    val results = StarterTopics.all.chunked(2).flatMap { pair ->
        pair.map { t -> async { t to runCatching { Ranker.forTopic(source.fetch(t), now) } } }.awaitAll()
    }
    val widget = Ranker.forWidget(results.associate { (t, r) -> t.id to r.getOrDefault(emptyList()) })
    DebugResult(results, widget, System.currentTimeMillis() - started)
}

@Composable
fun DebugFeed() {
    var result by remember { mutableStateOf<DebugResult?>(null) }
    LaunchedEffect(Unit) { result = loadAll() }
    val ctx = LocalContext.current
    val now = System.currentTimeMillis()
    val names = StarterTopics.all.associate { it.id to it.name }

    @Composable
    fun Row(s: Ranker.Scored, showTopic: Boolean) {
        val a = s.article
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.link))) }
                .padding(vertical = 8.dp),
        ) {
            if (showTopic) Text(names[a.topicId].orEmpty().uppercase(), fontSize = 13.sp, color = Color(0xFF1E5BD8))
            Text(a.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1A1A1A))
            Text(
                "${a.source} · ${TimeAgo.long(now, a.publishedAt)} · score %.2f · %d outlets".format(s.score, s.outlets),
                fontSize = 14.sp, color = Color(0xFF4D4D4D),
            )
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
        val r = result
        if (r == null) {
            item { Text("Fetching stories…", fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp)) }
        } else {
            item { Text("Fetched ${r.perTopic.size} topics in ${r.millis} ms", fontSize = 14.sp, color = Color(0xFF4D4D4D)) }
            item { Text("Widget would show", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp)) }
            r.widget.forEach { s -> item { Row(s, showTopic = true) } }
            r.perTopic.forEach { (topic, res) ->
                item { Text(topic.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp)) }
                res.fold(
                    onSuccess = { list -> list.forEach { s -> item { Row(s, showTopic = false) } } },
                    onFailure = { e -> item { Text("Couldn't load: ${e.message}", color = Color(0xFFA1231B)) } },
                )
            }
        }
    }
}
