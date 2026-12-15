package nz.morningnews.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import nz.morningnews.MainActivity
import nz.morningnews.R
import nz.morningnews.Services
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.TopicColors

/**
 * The home-screen widget (Figma "Home screen · White with colour strip"):
 * a strip of topic colours, a white header with "See all", then the best
 * stories. Small (4×2) shows 2 stories, medium (4×4) shows 5 with their source.
 * Always light. Tapping a story opens it in the browser.
 */
class NewsWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    /** What one render needs: the model, and a tile picture for each row. */
    private class Data(val version: Int, val model: WidgetModel, val tiles: Map<String, Bitmap>)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent {
            // A refresh bumps the version, so a widget that's already showing reloads.
            val version by changes.collectAsState()
            val data by produceState(first, version) {
                if (version != first.version) value = load(context)
            }
            Content(data)
        }
    }

    private suspend fun load(context: Context): Data = withContext(Dispatchers.IO) {
        val version = changes.value
        val services = Services.get(context)
        val model = WidgetModel.build(services.settings.current(), services.articles.load(), System.currentTimeMillis())
        val tiles = model.rows.associate { row ->
            row.link to SiteIcons.draw(context, row.host?.let(services.icons::file), row.letter)
        }
        Data(version, model, tiles)
    }

    @Composable
    private fun Content(data: Data) {
        val small = LocalSize.current.height < MEDIUM.height
        val model = data.model
        val rows = model.rows.take(if (small) WidgetModel.SMALL_COUNT else WidgetModel.MEDIUM_COUNT)
        Column(
            GlanceModifier.fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(26.dp)
                .background(ImageProvider(R.drawable.widget_background)),
        ) {
            Strip(model.strip)
            Header(model.status)
            Divider()
            if (rows.isEmpty()) {
                Text(
                    model.emptyText.orEmpty(),
                    modifier = GlanceModifier.fillMaxWidth().padding(16.dp),
                    style = TextStyle(color = color(Colors.text), fontSize = 18.sp),
                )
            } else {
                LazyColumn(GlanceModifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 6.dp)) {
                    itemsIndexed(rows, itemId = { i, _ -> i.toLong() }) { i, row ->
                        Story(row, data.tiles[row.link], small, last = i == rows.lastIndex)
                    }
                }
            }
        }
    }

    @Composable
    private fun Strip(colorIndexes: List<Int>) {
        Row(GlanceModifier.fillMaxWidth().height(6.dp)) {
            colorIndexes.forEach { i ->
                Spacer(GlanceModifier.defaultWeight().fillMaxHeight().background(TopicColors.of(i).strong))
            }
        }
    }

    @Composable
    private fun Header(status: String) {
        Row(
            GlanceModifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    "Latest News",
                    style = TextStyle(color = color(Colors.text), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                if (status.isNotEmpty()) {
                    // Up to 3 lines, so the time still shows at the largest font size.
                    Text(status, style = TextStyle(color = color(Colors.textMuted), fontSize = 14.sp), maxLines = 3)
                }
            }
            Spacer(GlanceModifier.width(10.dp))
            Box(
                GlanceModifier
                    .background(ImageProvider(R.drawable.widget_button))
                    .cornerRadius(28.dp)
                    .padding(horizontal = 22.dp, vertical = 14.dp)
                    .clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "See all",
                    style = TextStyle(color = color(Color.White), fontSize = 18.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun Story(row: WidgetModel.Row, tile: Bitmap?, small: Boolean, last: Boolean) {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(row.link))
        Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open))) {
            Row(
                GlanceModifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        row.topic,
                        style = TextStyle(
                            color = color(TopicColors.of(row.colorIndex).strong),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        row.title,
                        style = TextStyle(color = color(Colors.text), fontSize = 18.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2,
                    )
                    if (!small) {
                        Spacer(GlanceModifier.height(2.dp))
                        Text(row.meta, style = TextStyle(color = color(Colors.textMuted), fontSize = 14.sp), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.width(12.dp))
                val tileSize = if (small) 56.dp else 64.dp
                Box(
                    GlanceModifier.size(tileSize).background(ImageProvider(R.drawable.widget_tile)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (tile != null) {
                        Image(
                            ImageProvider(tile),
                            contentDescription = null,
                            modifier = GlanceModifier.size(if (small) 31.dp else 36.dp),
                        )
                    }
                }
            }
            if (!last) Divider()
        }
    }

    @Composable
    private fun Divider() {
        Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(Colors.divider))
    }

    companion object {
        /** The 4×2 size and up: 2 stories, no source line. */
        val SMALL = DpSize(180.dp, 100.dp)

        /** The 4×4 size and up: 5 stories with their source. */
        val MEDIUM = DpSize(180.dp, 280.dp)

        private val changes = MutableStateFlow(0)

        private fun color(c: Color) = ColorProvider(c)

        /** Redraws every widget on the home screen. Never throws. */
        suspend fun updateAll(context: Context) {
            changes.update { it + 1 }
            try {
                NewsWidget().updateAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("LatestNews", "Couldn't update the widget", e)
            }
        }

        /** For the system's regular widget update: newer "2h ago" times. */
        internal fun markChanged() = changes.update { it + 1 }
    }
}

class NewsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NewsWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        NewsWidget.markChanged()
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    /** The first widget was placed: make sure stories get fetched, even if the app was never opened. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Services.get(context).apply {
            scheduleAll()
            refreshIfStale()
        }
    }
}
