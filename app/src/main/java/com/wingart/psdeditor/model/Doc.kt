package com.wingart.psdeditor.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Xfermode
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

enum class Blend(val key: String, val label: String, mode: PorterDuff.Mode?) {
    NORMAL("norm", "عادی", null),
    MULTIPLY("mul ", "ضرب", PorterDuff.Mode.MULTIPLY),
    SCREEN("scrn", "صفحه", PorterDuff.Mode.SCREEN),
    OVERLAY("over", "همپوشانی", PorterDuff.Mode.OVERLAY),
    DARKEN("dark", "تیره‌تر", PorterDuff.Mode.DARKEN),
    LIGHTEN("lite", "روشن‌تر", PorterDuff.Mode.LIGHTEN),
    ADD("lddg", "افزودن", PorterDuff.Mode.ADD);

    val xfermode: Xfermode? = mode?.let { PorterDuffXfermode(it) }

    companion object {
        fun fromKey(k: String): Blend = values().firstOrNull { it.key == k } ?: NORMAL
    }
}

object Ids {
    private val n = AtomicInteger(0)
    fun next(): Int = n.incrementAndGet()
}

/** یک لایه؛ bitmap فقط ناحیه‌ی خود لایه را نگه می‌دارد و در (x, y) روی بوم قرار می‌گیرد. */
class Layer(
    val id: Int,
    var name: String,
    var bitmap: Bitmap?,
    var x: Int = 0,
    var y: Int = 0
) {
    var opacity: Float = 1f
    var visible: Boolean = true
    var blend: Blend = Blend.NORMAL

    /** فقط برای پیش‌نمایش زنده‌ی تنظیمات؛ هیچ‌وقت در تاریخچه کپی نمی‌شود. */
    var filter: ColorFilter? = null

    fun copy(): Layer {
        val c = Layer(id, name, bitmap, x, y)
        c.opacity = opacity
        c.visible = visible
        c.blend = blend
        return c
    }
}

class Doc(var name: String, var width: Int, var height: Int, val layers: MutableList<Layer>)

object Compositor {
    fun drawLayers(canvas: Canvas, layers: List<Layer>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (l in layers) {
            val bm = l.bitmap ?: continue
            if (!l.visible) continue
            p.alpha = (l.opacity * 255f).roundToInt().coerceIn(0, 255)
            p.xfermode = l.blend.xfermode
            p.colorFilter = l.filter
            canvas.drawBitmap(bm, l.x.toFloat(), l.y.toFloat(), p)
        }
    }

    fun render(doc: Doc, background: Int? = null): Bitmap {
        val bm = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        if (background != null) c.drawColor(background)
        drawLayers(c, doc.layers)
        return bm
    }
}
