package nz.morningnews.debug

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import nz.morningnews.widget.NewsWidget
import nz.morningnews.widget.NewsWidgetReceiver

/** Debug only: asks the launcher to add the widget, so it can be tested without drag-and-drop. */
class PinWidgetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val small = intent.getBooleanExtra("small", false)
        val provider = ComponentName(this, if (small) SmallWidgetReceiver::class.java else NewsWidgetReceiver::class.java)
        getSystemService(AppWidgetManager::class.java).requestPinAppWidget(provider, null, null)
        finish()
    }
}

/** Debug only: the same widget, opening at 4×2. */
class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NewsWidget()
}
