package nz.morningnews.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Colours from the Figma file (page "v3 – refined"). Light only. */
object Colors {
    val surface = Color(0xFFFFFFFF)
    val text = Color(0xFF1A1A1A)
    val textMuted = Color(0xFF4D4D4D)
    val outline = Color(0xFF1A1A1A)
    val pageWarm = Color(0xFFF5F2ED)
    val letterTile = Color(0xFF5E6369)
    val noticeBg = Color(0xFFFFF1CC)
    val noticeText = Color(0xFF4F3A00)
    val danger = Color(0xFFA1231B)
    val divider = Color(0xFFD6D0C6)
    /** The Videos panel: a neutral warm grey, since the topic colours are all taken (Figma v4). */
    val videoTint = Color(0xFFF1EEE8)
    /** Behind a video picture that hasn't arrived yet. */
    val pictureBlank = Color(0xFFDDD8CF)
    /** The "chosen" state of a choice button: dark, like the widget's "See all" button. */
    val chosen = Color(0xFF1A1A1A)
}

/** A topic's colour: [strong] for its name, underline and widget label; [tint] for its panel. */
@Immutable
data class TopicColor(val strong: Color, val tint: Color)

object TopicColors {
    val all = listOf(
        TopicColor(Color(0xFFC62828), Color(0xFFFDECEA)), // red
        TopicColor(Color(0xFFB35400), Color(0xFFFFF0DC)), // orange
        TopicColor(Color(0xFF00796B), Color(0xFFDDF3EF)), // teal
        TopicColor(Color(0xFF1E5BD8), Color(0xFFE3ECFD)), // blue
        TopicColor(Color(0xFF2E7D32), Color(0xFFE4F3E5)), // green
        TopicColor(Color(0xFF7B3FA0), Color(0xFFF2E7F8)), // purple
        TopicColor(Color(0xFFAD1457), Color(0xFFFCE4EC)), // spare: pink
        TopicColor(Color(0xFF455A64), Color(0xFFECEFF1)), // spare: slate
    )

    fun of(index: Int): TopicColor = all[Math.floorMod(index, all.size)]
}

/**
 * Text styles. Sizes are in sp, so they follow the phone's font size.
 * Version 1.1 made them smaller than the Figma design: on a Galaxy A35 the
 * 1.0 sizes showed only one or two stories per screen.
 */
object Type {
    val screenTitle = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = Colors.text)
    val meta = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, color = Colors.textMuted)
    val button = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = Colors.text)
    val topicHeading = TextStyle(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val headline = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = Colors.text)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, color = Colors.text)
}

@Composable
fun LatestNewsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Colors.text,
            onPrimary = Colors.surface,
            background = Colors.surface,
            onBackground = Colors.text,
            surface = Colors.surface,
            onSurface = Colors.text,
            outline = Colors.outline,
        ),
        content = content,
    )
}
