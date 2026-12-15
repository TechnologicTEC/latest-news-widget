package nz.morningnews.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.io.File
import kotlin.math.roundToInt

/**
 * The picture inside each widget tile: the website's icon with rounded
 * corners, or its first letter on a grey square. Drawn as a small bitmap
 * so it looks the same on every Android version and doesn't grow with the
 * font size.
 */
object SiteIcons {
    private const val SIZE_DP = 36f
    private const val RADIUS_DP = 9f
    private const val LETTER_DP = 20f
    private const val LETTER_BG = 0xFF5E6369.toInt()

    fun draw(context: Context, icon: File?, letter: String): Bitmap {
        val d = context.resources.displayMetrics.density
        val px = (SIZE_DP * d).roundToInt()
        val radius = RADIUS_DP * d
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val box = RectF(0f, 0f, px.toFloat(), px.toFloat())

        val src = icon?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        if (src != null) {
            val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(
                Matrix().apply {
                    setRectToRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), box, Matrix.ScaleToFit.FILL)
                },
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            canvas.drawRoundRect(box, radius, radius, paint)
            src.recycle()
        } else {
            canvas.drawRoundRect(box, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LETTER_BG })
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = LETTER_DP * d
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val baseline = px / 2f - (text.ascent() + text.descent()) / 2f
            canvas.drawText(letter, px / 2f, baseline, text)
        }
        return out
    }
}
