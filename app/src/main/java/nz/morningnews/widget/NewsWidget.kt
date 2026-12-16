package nz.morningnews.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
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
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nz.morningnews.MainActivity
import nz.morningnews.R
import nz.morningnews.Services
import nz.morningnews.ui.theme.Colors
import nz.morningnews.ui.theme.TopicColors

/**
 * The home-screen widget (Figma "Home screen · White with colour strip"):
 * a strip of topic colours, a white header with "See all", then the best
 * stories with the best videos mixed in (Figma "Widget · 1"). Small (4×2)
 * shows a story and a video; medium (4×4) shows 4 stories and 2 videos with
 * their source. With no videos it's 2 and 5 stories. Always light. Tapping a
 * story opens it in the browser, a video in the YouTube app.
 *
 * Every redraw is one-off ([updateAll]): the widget is drawn once and handed
 * to the home screen. Glance's usual way keeps a background job (and so the
 * phone) awake for about 45 seconds after each redraw, in case the widget
 * changes again; this widget doesn't need that.
 */
class NewsWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    /** What one render needs: the model, and a tile (or video) picture for each row, by link. */
    private class Data(val model: WidgetModel, val tiles: Map<String, Bitmap>)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = load(context)
        provideContent { Content(data) }
    }

    private suspend fun load(context: Context): Data = withContext(Dispatchers.IO) {
        val services = Services.get(context)
        val model = WidgetModel.build(
            services.settings.current(),
            services.articles.load(),
            System.currentTimeMillis(),
            savedVideos = services.videos.load(),
        )
        // Only the rows either size shows: each picture is sent to the home screen.
        val shown = (model.rows(small = false) + model.rows(small = true)).distinctBy { it.link }
        val tiles = shown.associate { row ->
            row.link to if (row.videoId != null) {
                VideoPictures.draw(context, services.thumbs.file(row.videoId))
            } else {
                SiteIcons.draw(context, row.host?.let(services.icons::file), row.letter)
            }
        }
        Data(model, tiles)
    }

    @Composable
    private fun Content(data: Data) {
        val small = LocalSize.current.height < MEDIUM.height
        val model = data.model
        val rows = model.rows(small)
        // The outer box is the thin outline: it shows 1.5dp around the white card.
        Box(
            GlanceModifier.fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(20.dp)
                .background(ImageProvider(R.drawable.widget_outline))
                .padding(1.5.dp),
        ) {
            Card(data, model, rows, small)
        }
    }

    @Composable
    private fun Card(data: Data, model: WidgetModel, rows: List<WidgetModel.Row>, small: Boolean) {
        Column(
            GlanceModifier.fillMaxSize()
                .cornerRadius(18.5.dp)
                .background(ImageProvider(R.drawable.widget_background)),
        ) {
            Strip(model.strip)
            Header(model.status)
            Divider()
            if (rows.isEmpty()) {
                Text(
                    model.emptyText.orEmpty(),
                    modifier = GlanceModifier.fillMaxWidth().padding(14.dp),
                    style = TextStyle(color = color(Colors.text), fontSize = 15.sp),
                )
            } else {
                // No side padding on the list itself, so its scroll bar runs along the card's edge
                // instead of over the website icons. Each row pads itself.
                LazyColumn(GlanceModifier.fillMaxSize().padding(bottom = 4.dp)) {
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
            GlanceModifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    "Latest News",
                    style = TextStyle(color = color(Colors.text), fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                if (status.isNotEmpty()) {
                    // Up to 3 lines, so the time still shows at the largest font size.
                    Text(status, style = TextStyle(color = color(Colors.textMuted), fontSize = 12.sp), maxLines = 3)
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(
                GlanceModifier
                    .background(ImageProvider(R.drawable.widget_button))
                    .cornerRadius(20.dp)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
                    .clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "See all",
                    style = TextStyle(color = color(Color.White), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun Story(row: WidgetModel.Row, tile: Bitmap?, small: Boolean, last: Boolean) {
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(row.link))
        Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(open)).padding(start = 12.dp, end = 14.dp)) {
            Row(
                GlanceModifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        row.topic,
                        style = TextStyle(
                            color = color(if (row.isVideo) Colors.text else TopicColors.of(row.colorIndex).strong),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(1.dp))
                    Text(
                        row.title,
                        style = TextStyle(color = color(Colors.text), fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2,
                    )
                    if (!small) {
                        Spacer(GlanceModifier.height(1.dp))
                        Text(row.meta, style = TextStyle(color = color(Colors.textMuted), fontSize = 12.sp), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.width(10.dp))
                if (row.isVideo) {
                    VideoPicture(tile)
                } else {
                    SiteTile(tile, small)
                }
            }
            if (!last) Divider()
        }
    }

    /** The video's picture, already rounded and with its play mark (see [VideoPictures]). */
    @Composable
    private fun VideoPicture(picture: Bitmap?) {
        val size = GlanceModifier.size(VideoPictures.WIDTH_DP.dp, VideoPictures.HEIGHT_DP.dp)
        if (picture != null) {
            Image(ImageProvider(picture), contentDescription = null, modifier = size)
        } else {
            Spacer(size)
        }
    }

    @Composable
    private fun SiteTile(tile: Bitmap?, small: Boolean) {
        val tileSize = if (small) 40.dp else 44.dp
        Box(
            GlanceModifier.size(tileSize).background(ImageProvider(R.drawable.widget_tile)),
            contentAlignment = Alignment.Center,
        ) {
            if (tile != null) {
                Image(
                    ImageProvider(tile),
                    contentDescription = null,
                    modifier = GlanceModifier.size(if (small) 24.dp else 26.dp),
                )
            }
        }
    }

    @Composable
    private fun Divider() {
        Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(Colors.divider))
    }

    companion object {
        /** The 4×2 size and up: a story and a video (or 2 stories), no source line. */
        val SMALL = DpSize(180.dp, 100.dp)

        /** The 4×4 size and up: 4 stories and 2 videos (or 5 stories) with their source. */
        val MEDIUM = DpSize(180.dp, 280.dp)

        private fun color(c: Color) = ColorProvider(c)

        /** One redraw at a time: Glance can't draw the same widget twice at once. */
        private val drawing = Mutex()

        /** Redraws every widget on the home screen. Never throws. */
        suspend fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getInstalledProvidersForPackage(context.packageName, null)
                .flatMap { manager.getAppWidgetIds(it.provider).asList() }
            draw(context, ids)
        }

        /** Draws the given widgets once and hands them to the home screen. Never throws. */
        suspend fun draw(context: Context, appWidgetIds: Collection<Int>) = drawing.withLock {
            val manager = AppWidgetManager.getInstance(context)
            val glance = GlanceAppWidgetManager(context)
            for (id in appWidgetIds) {
                try {
                    val views = NewsWidget().compose(context, glance.getGlanceIdBy(id), manager.getAppWidgetOptions(id))
                    manager.updateAppWidget(id, views)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("LatestNews", "Couldn't draw the widget", e)
                }
            }
        }
    }
}

open class NewsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NewsWidget()

    /**
     * A widget was placed, or the hourly redraw (so "2h ago" stays right).
     * Drawn once rather than through Glance's usual 45-second session.
     */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                NewsWidget.draw(context.applicationContext, appWidgetIds.asList())
            } finally {
                pending.finish()
            }
        }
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

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
