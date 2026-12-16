package nz.morningnews.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import nz.morningnews.ui.theme.Colors
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A video's picture for the widget: 78 × 44dp with rounded corners and a small
 * dark play mark in the middle, or a plain tile with the play mark until the
 * picture is saved. Drawn at the size it's shown (about 234 × 132 px on the
 * A35), because widget pictures are sent to the home screen and big ones are
 * refused.
 */
object VideoPictures {
    const val WIDTH_DP = 78f
    const val HEIGHT_DP = 44f
    private const val RADIUS_DP = 6f

    /** The play mark, as in the app: a black circle at 62% with a white triangle. */
    private const val MARK_DP = 20f
    private const val TRIANGLE_W_DP = 7.5f
    private const val TRIANGLE_H_DP = 8.5f
    private const val MARK_BG = 0x9E000000.toInt()

    fun draw(context: Context, picture: File?): Bitmap {
        val d = context.resources.displayMetrics.density
        val w = (WIDTH_DP * d).roundToInt()
        val h = (HEIGHT_DP * d).roundToInt()
        val radius = RADIUS_DP * d
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val box = RectF(0f, 0f, w.toFloat(), h.toFloat())

        val src = picture?.let { runCatching { decode(it, w, h) }.getOrNull() }
        if (src != null) {
            // Fill the box and trim the overflow (the saved pictures are 16:9, so very little).
            val scale = max(w / src.width.toFloat(), h / src.height.toFloat())
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate((w - src.width * scale) / 2f, (h - src.height * scale) / 2f)
            }
            val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            canvas.drawRoundRect(box, radius, radius, paint)
            src.recycle()
        } else {
            canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Colors.pictureBlank.toArgb() })
        }
        drawPlayMark(canvas, w / 2f, h / 2f, d)
        return out
    }

    /** Decodes [file], skipping pixels when it's at least twice the size it's shown at. */
    private fun decode(file: File, w: Int, h: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun drawPlayMark(canvas: Canvas, cx: Float, cy: Float, d: Float) {
        canvas.drawCircle(cx, cy, MARK_DP * d / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MARK_BG })
        val tw = TRIANGLE_W_DP * d
        val th = TRIANGLE_H_DP * d
        // Nudged right a little, so the triangle looks centred in the circle.
        val left = cx - tw / 2f + 0.8f * d
        val triangle = Path().apply {
            moveTo(left, cy - th / 2f)
            lineTo(left + tw, cy)
            lineTo(left, cy + th / 2f)
            close()
        }
        canvas.drawPath(triangle, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
    }
}
