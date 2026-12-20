package com.wingart.psdeditor.editor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wingart.psdeditor.model.Blend
import com.wingart.psdeditor.model.Compositor
import com.wingart.psdeditor.model.Doc
import com.wingart.psdeditor.model.Ids
import com.wingart.psdeditor.model.Layer
import com.wingart.psdeditor.psd.PsdException
import com.wingart.psdeditor.psd.PsdParser
import com.wingart.psdeditor.psd.PsdResult
import com.wingart.psdeditor.psd.PsdWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Tool(val label: String) {
    MOVE("جابه‌جایی"),
    BRUSH("قلم"),
    ERASER("پاک‌کن"),
    FILL("سطل رنگ"),
    PICKER("قطره‌چکان"),
    TEXT("متن"),
    SHAPE("شکل"),
    CROP("برش")
}

enum class ShapeKind { RECT, ELLIPSE, LINE }
enum class ExportFormat { PSD, PNG, JPG }

data class Adjust(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val hue: Float = 0f
)

fun buildAdjustMatrix(a: Adjust): ColorMatrix {
    val sat = ColorMatrix()
    sat.setSaturation((1f + a.saturation / 100f).coerceAtLeast(0f))

    val rad = Math.toRadians(a.hue.toDouble())
    val cs = Math.cos(rad).toFloat()
    val sn = Math.sin(rad).toFloat()
    val lr = 0.213f
    val lg = 0.715f
    val lb = 0.072f
    val hue = ColorMatrix(
        floatArrayOf(
            lr + cs * (1 - lr) + sn * (-lr), lg + cs * (-lg) + sn * (-lg), lb + cs * (-lb) + sn * (1 - lb), 0f, 0f,
            lr + cs * (-lr) + sn * 0.143f, lg + cs * (1 - lg) + sn * 0.140f, lb + cs * (-lb) + sn * (-0.283f), 0f, 0f,
            lr + cs * (-lr) + sn * (-(1 - lr)), lg + cs * (-lg) + sn * lg, lb + cs * (1 - lb) + sn * lb, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )

    val c = 1f + a.contrast / 100f
    val t = 128f * (1f - c) + a.brightness * 2.55f
    val con = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val m = ColorMatrix()
    m.postConcat(sat)
    m.postConcat(hue)
    m.postConcat(con)
    return m
}

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    // ------------------------------------------------------------ document
    var doc by mutableStateOf<Doc?>(null)
        private set
    var rev by mutableIntStateOf(0)
        private set
    var docSerial by mutableIntStateOf(0)
        private set
    var selected by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    // ------------------------------------------------------------ tools
    var tool by mutableStateOf(Tool.MOVE)
        private set
    var color by mutableIntStateOf(0xFF8B7CFF.toInt())
    var brushSize by mutableFloatStateOf(32f)
    var brushOpacity by mutableFloatStateOf(1f)
    var brushSoftness by mutableFloatStateOf(0.15f)
    var tolerance by mutableFloatStateOf(32f)
    var shapeKind by mutableStateOf(ShapeKind.RECT)
    var shapeFilled by mutableStateOf(true)
    var autoSelect by mutableStateOf(true)

    // ------------------------------------------------------------ ui state
    var busy by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<String?>(null)
    var showLayers by mutableStateOf(false)
    var showAdjust by mutableStateOf(false)
    var textAnchor by mutableStateOf<Offset?>(null)
    var adj by mutableStateOf(Adjust())
        private set

    // ------------------------------------------------------------ viewport
    var viewScale by mutableFloatStateOf(1f)
        private set
    var viewOffset by mutableStateOf(Offset.Zero)
        private set
    var viewSize by mutableStateOf(IntSize.Zero)

    var shapeStart by mutableStateOf<Offset?>(null)
        private set
    var shapeEnd by mutableStateOf<Offset?>(null)
        private set
    var cropRect by mutableStateOf<Rect?>(null)
        private set
    private var cropAnchor: Offset? = null

    // ------------------------------------------------------------ history
    private class Snap(val w: Int, val h: Int, val layers: List<Layer>, val sel: Int)

    private val undoStack = ArrayDeque<Snap>()
    private val redoStack = ArrayDeque<Snap>()
    private var gesturePushed = false
    private var metaPending = false

    private fun bump() {
        rev++
    }

    private fun flags() {
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    private fun snap(d: Doc) = Snap(d.width, d.height, d.layers.map { it.copy() }, selected)

    private fun pushHistory() {
        val d = doc ?: return
        undoStack.addLast(snap(d))
        redoStack.clear()
        while (undoStack.size > 40) undoStack.removeFirst()
        while (undoStack.size > 1 && historyBytes() > 400L * 1024 * 1024) undoStack.removeFirst()
        flags()
    }

    private fun historyBytes(): Long {
        val seen = IdentityHashMap<Bitmap, Boolean>()
        var total = 0L
        for (s in undoStack) for (l in s.layers) {
            val bm = l.bitmap ?: continue
            if (seen.put(bm, true) == null) total += bm.allocationByteCount.toLong()
        }
        return total
    }

    private fun restore(d: Doc, s: Snap) {
        d.width = s.w
        d.height = s.h
        d.layers.clear()
        d.layers.addAll(s.layers.map { it.copy() })
        selected = s.sel.coerceIn(0, max(0, d.layers.lastIndex))
        bump()
    }

    fun undo() {
        val d = doc ?: return
        if (undoStack.isEmpty()) return
        clearPreview()
        redoStack.addLast(snap(d))
        restore(d, undoStack.removeLast())
        flags()
    }

    fun redo() {
        val d = doc ?: return
        if (redoStack.isEmpty()) return
        clearPreview()
        undoStack.addLast(snap(d))
        restore(d, redoStack.removeLast())
        flags()
    }

    private fun rollback() {
        val d = doc ?: return
        if (!gesturePushed || undoStack.isEmpty()) return
        restore(d, undoStack.removeLast())
        gesturePushed = false
        flags()
    }

    // ------------------------------------------------------------ open / new / close
    private fun installDoc(d: Doc) {
        doc = d
        undoStack.clear()
        redoStack.clear()
        flags()
        selected = max(0, d.layers.lastIndex)
        tool = Tool.MOVE
        showLayers = false
        showAdjust = false
        adj = Adjust()
        cropRect = null
        docSerial++
        bump()
    }

    fun closeDoc() {
        doc = null
        undoStack.clear()
        redoStack.clear()
        flags()
    }

    fun newDocument(w: Int, h: Int, bg: Int?) {
        val ww = w.coerceIn(16, 8000)
        val hh = h.coerceIn(16, 8000)
        val layers = mutableListOf<Layer>()
        if (bg != null) {
            val bm = Bitmap.createBitmap(ww, hh, Bitmap.Config.ARGB_8888)
            bm.eraseColor(bg)
            layers.add(Layer(Ids.next(), "پس‌زمینه", bm, 0, 0))
        }
        layers.add(Layer(Ids.next(), "لایه ۱", null, 0, 0))
        installDoc(Doc("بدون‌عنوان", ww, hh, layers))
        selected = layers.lastIndex
        tool = Tool.BRUSH
    }

    fun openUri(uri: Uri) {
        viewModelScope.launch {
            busy = "در حال باز کردن فایل…"
            try {
                val res = withContext(Dispatchers.Default) { loadDocument(uri) }
                installDoc(res.first)
                if (res.second != null) toast = res.second
            } catch (t: Throwable) {
                toast = errorText(t)
            } finally {
                busy = null
            }
        }
    }

    private fun errorText(t: Throwable): String = when (t) {
        is PsdException -> t.message ?: "خطا در خواندن فایل"
        is OutOfMemoryError -> "حافظه‌ی دستگاه کافی نیست"
        else -> "خطا: " + (t.message ?: t.javaClass.simpleName)
    }

    private fun displayName(uri: Uri): String? {
        return try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) c.getString(i) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun loadDocument(uri: Uri): Pair<Doc, String?> {
        val ctx = getApplication<Application>()
        val tmp = File(ctx.cacheDir, "import.tmp")
        val input = ctx.contentResolver.openInputStream(uri) ?: throw PsdException("فایل قابل خواندن نیست")
        input.use { ins -> tmp.outputStream().use { ins.copyTo(it) } }
        val base = (displayName(uri) ?: "Untitled").substringBeforeLast('.')
        val head = ByteArray(4)
        tmp.inputStream().use { it.read(head) }
        if (String(head, Charsets.ISO_8859_1) == "8BPS") {
            var limit = 12_000_000L
            var result: PsdResult? = null
            for (attempt in 0 until 3) {
                try {
                    result = PsdParser.parse(tmp, limit)
                    break
                } catch (e: OutOfMemoryError) {
                    System.gc()
                    limit /= 3
                }
            }
            val r = result ?: throw PsdException("حافظه‌ی دستگاه برای این فایل کافی نیست")
            val notes = ArrayList<String>()
            if (r.step > 1) notes.add("فایل بزرگ بود؛ برای روان ماندن، اندازه‌ی سند ${r.step} برابر کوچک‌تر باز شد")
            if (r.badLayers < 0) notes.add("لایه‌ها خوانده نشد؛ تصویر ترکیبی باز شد")
            else if (r.badLayers > 0) notes.add("${r.badLayers} لایه خوانده نشد")
            return Doc(base, r.width, r.height, r.layers.toMutableList()) to
                (if (notes.isEmpty()) null else notes.joinToString(" • "))
        }
        val bmp = decodeFile(tmp, 4096) ?: throw PsdException("این فایل تصویر یا PSD معتبر نیست")
        return Doc(base, bmp.width, bmp.height, mutableListOf(Layer(Ids.next(), "تصویر", bmp, 0, 0))) to null
    }

    private fun decodeFile(f: File, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (max(o.outWidth, o.outHeight) / s > maxSide) s *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = s
        o2.inPreferredConfig = Bitmap.Config.ARGB_8888
        return BitmapFactory.decodeFile(f.path, o2)
    }

    fun addImageLayer(uri: Uri) {
        val d = doc ?: return
        viewModelScope.launch {
            busy = "در حال افزودن تصویر…"
            try {
                val bmp = withContext(Dispatchers.Default) {
                    val ctx = getApplication<Application>()
                    val tmp = File(ctx.cacheDir, "layer.tmp")
                    val ins = ctx.contentResolver.openInputStream(uri) ?: throw IOException("read")
                    ins.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    decodeFile(tmp, max(d.width, d.height) * 2) ?: throw PsdException("تصویر معتبر نیست")
                }
                var b = bmp
                val fit = min(d.width.toFloat() / b.width, d.height.toFloat() / b.height)
                if (fit < 1f) {
                    b = Bitmap.createScaledBitmap(b, max(1, (b.width * fit).toInt()), max(1, (b.height * fit).toInt()), true)
                }
                pushHistory()
                val l = Layer(Ids.next(), "تصویر", b, (d.width - b.width) / 2, (d.height - b.height) / 2)
                d.layers.add(min(selected + 1, d.layers.size), l)
                selected = d.layers.indexOf(l)
                bump()
            } catch (t: Throwable) {
                toast = errorText(t)
            } finally {
                busy = null
            }
        }
    }

    fun export(uri: Uri, format: ExportFormat) {
        val d = doc ?: return
        viewModelScope.launch {
            busy = "در حال ذخیره…"
            try {
                withContext(Dispatchers.IO) {
                    val os = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                        ?: throw IOException("write")
                    os.use { out ->
                        when (format) {
                            ExportFormat.PSD -> {
                                val comp = Compositor.render(d)
                                PsdWriter.write(d, comp, out)
                            }
                            ExportFormat.PNG -> {
                                val bm = Compositor.render(d)
                                bm.compress(Bitmap.CompressFormat.PNG, 100, out)
                            }
                            ExportFormat.JPG -> {
                                val bm = Compositor.render(d, android.graphics.Color.WHITE)
                                bm.compress(Bitmap.CompressFormat.JPEG, 95, out)
                            }
                        }
                    }
                }
                toast = "ذخیره شد ✅"
            } catch (t: Throwable) {
                toast = "ذخیره نشد: " + errorText(t)
            } finally {
                busy = null
            }
        }
    }

    // ------------------------------------------------------------ viewport
    fun fit(topPx: Float, bottomPx: Float) {
        val d = doc ?: return
        if (viewSize.width == 0 || viewSize.height == 0) return
        val availW = viewSize.width - 32f
        val availH = (viewSize.height - topPx - bottomPx - 16f).coerceAtLeast(64f)
        val s = min(availW / d.width, availH / d.height).coerceIn(0.01f, 16f)
        viewScale = s
        viewOffset = Offset(
            (viewSize.width - d.width * s) / 2f,
            topPx + (availH + 16f - d.height * s) / 2f
        )
    }

    fun panZoom(centroid: Offset, pan: Offset, zoom: Float) {
        val ns = (viewScale * zoom).coerceIn(0.01f, 64f)
        val f = ns / viewScale
        viewOffset = Offset(
            centroid.x - (centroid.x - viewOffset.x) * f + pan.x,
            centroid.y - (centroid.y - viewOffset.y) * f + pan.y
        )
        viewScale = ns
    }

    private fun toDoc(p: Offset) = Offset((p.x - viewOffset.x) / viewScale, (p.y - viewOffset.y) / viewScale)

    // ------------------------------------------------------------ selection / layers
    fun selectedLayer(): Layer? = doc?.layers?.getOrNull(selected)

    fun selectTool(t: Tool) {
        clearPreview()
        tool = t
        cropRect = null
        shapeStart = null
        shapeEnd = null
        showAdjust = false
        showLayers = false
    }

    fun select(i: Int) {
        val d = doc ?: return
        clearPreview()
        selected = i.coerceIn(0, max(0, d.layers.lastIndex))
    }

    fun addLayer() {
        val d = doc ?: return
        pushHistory()
        val l = Layer(Ids.next(), "لایه ${d.layers.size + 1}", null, 0, 0)
        d.layers.add(min(selected + 1, d.layers.size), l)
        selected = d.layers.indexOf(l)
        bump()
    }

    fun duplicateLayer() {
        val d = doc ?: return
        val src = selectedLayer() ?: return
        pushHistory()
        val c = Layer(Ids.next(), src.name + " کپی", src.bitmap, src.x, src.y)
        c.opacity = src.opacity
        c.visible = src.visible
        c.blend = src.blend
        d.layers.add(selected + 1, c)
        selected += 1
        bump()
    }

    fun deleteLayer() {
        val d = doc ?: return
        if (d.layers.size <= 1) {
            toast = "حداقل یک لایه باید بماند"
            return
        }
        pushHistory()
        d.layers.removeAt(selected)
        selected = selected.coerceAtMost(d.layers.lastIndex)
        bump()
    }

    fun moveLayer(dir: Int) {
        val d = doc ?: return
        val to = selected + dir
        if (to < 0 || to > d.layers.lastIndex) return
        pushHistory()
        val l = d.layers.removeAt(selected)
        d.layers.add(to, l)
        selected = to
        bump()
    }

    fun mergeDown() {
        val d = doc ?: return
        if (selected <= 0) {
            toast = "لایه‌ی پایینی وجود ندارد"
            return
        }
        pushHistory()
        val top = d.layers[selected]
        val bottom = d.layers[selected - 1]
        val tb = top.bitmap
        val bb = bottom.bitmap
        if (tb != null && top.visible) {
            var left = top.x
            var topY = top.y
            var right = top.x + tb.width
            var bot = top.y + tb.height
            if (bb != null) {
                left = min(left, bottom.x)
                topY = min(topY, bottom.y)
                right = max(right, bottom.x + bb.width)
                bot = max(bot, bottom.y + bb.height)
            }
            val nb = Bitmap.createBitmap(right - left, bot - topY, Bitmap.Config.ARGB_8888)
            val c = Canvas(nb)
            if (bb != null) c.drawBitmap(bb, (bottom.x - left).toFloat(), (bottom.y - topY).toFloat(), null)
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            p.alpha = (top.opacity * 255f).roundToInt().coerceIn(0, 255)
            p.xfermode = top.blend.xfermode
            c.drawBitmap(tb, (top.x - left).toFloat(), (top.y - topY).toFloat(), p)
            bottom.bitmap = nb
            bottom.x = left
            bottom.y = topY
        }
        d.layers.removeAt(selected)
        selected -= 1
        bump()
    }

    fun toggleVisible(i: Int) {
        val d = doc ?: return
        val l = d.layers.getOrNull(i) ?: return
        pushHistory()
        l.visible = !l.visible
        bump()
    }

    fun rename(name: String) {
        val l = selectedLayer() ?: return
        if (name.isBlank()) return
        pushHistory()
        l.name = name.trim()
        bump()
    }

    fun setOpacity(v: Float) {
        val l = selectedLayer() ?: return
        if (!metaPending) {
            pushHistory()
            metaPending = true
        }
        l.opacity = v.coerceIn(0f, 1f)
        bump()
    }

    fun setBlend(b: Blend) {
        val l = selectedLayer() ?: return
        pushHistory()
        l.blend = b
        bump()
    }

    fun endMeta() {
        metaPending = false
    }

    fun transformLayer(kind: Int) { // 0 افقی، 1 عمودی، 2 چرخش ۹۰
        val l = selectedLayer() ?: return
        val bm = l.bitmap ?: return
        pushHistory()
        val m = Matrix()
        when (kind) {
            0 -> m.postScale(-1f, 1f)
            1 -> m.postScale(1f, -1f)
            else -> m.postRotate(90f)
        }
        val cx = l.x + bm.width / 2f
        val cy = l.y + bm.height / 2f
        val nb = Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, m, true)
        l.bitmap = nb
        l.x = (cx - nb.width / 2f).roundToInt()
        l.y = (cy - nb.height / 2f).roundToInt()
        bump()
    }

    // ------------------------------------------------------------ heavy work helper
    private fun heavy(msg: String, block: () -> Unit) {
        viewModelScope.launch {
            busy = msg
            try {
                withContext(Dispatchers.Default) { block() }
            } catch (t: Throwable) {
                toast = errorText(t)
            } finally {
                busy = null
                bump()
            }
        }
    }

    // ------------------------------------------------------------ pixel editing
    private class Edit(val layer: Layer, val base: Bitmap, val work: Bitmap) {
        val canvas = Canvas(work)
    }

    /** قبل از هر ویرایش پیکسلی: تاریخچه + گسترش لایه تا اندازه‌ی بوم + کپی قابل‌نوشتن (copy-on-write). */
    private fun beginPixelEdit(): Edit? {
        val d = doc ?: return null
        val l = d.layers.getOrNull(selected) ?: return null
        pushHistory()
        val old = l.bitmap
        val base: Bitmap
        if (old == null) {
            base = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
            l.x = 0
            l.y = 0
        } else {
            val left = min(0, l.x)
            val top = min(0, l.y)
            val right = max(d.width, l.x + old.width)
            val bottom = max(d.height, l.y + old.height)
            if (right - left != old.width || bottom - top != old.height) {
                val nb = Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888)
                Canvas(nb).drawBitmap(old, (l.x - left).toFloat(), (l.y - top).toFloat(), null)
                l.x = left
                l.y = top
                base = nb
            } else {
                base = old
            }
        }
        val work = base.copy(Bitmap.Config.ARGB_8888, true) ?: throw OutOfMemoryError()
        l.bitmap = work
        return Edit(l, base, work)
    }

    // ----- قلم و پاک‌کن
    private var edit: Edit? = null
    private val fullPath = Path()
    private val seg = Path()
    private var lastPt = Offset.Zero
    private var prevMid = Offset.Zero
    private var strokePaint: Paint? = null
    private var fullRedraw = false
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    private fun makeStrokePaint(): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = brushSize
        if (tool == Tool.ERASER) {
            val a = (brushOpacity * 255f).roundToInt().coerceIn(1, 255)
            p.color = android.graphics.Color.argb(a, 0, 0, 0)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        } else {
            val a = (android.graphics.Color.alpha(color) * brushOpacity).roundToInt().coerceIn(1, 255)
            p.color = (color and 0x00FFFFFF) or (a shl 24)
        }
        if (brushSoftness > 0.02f) {
            p.maskFilter = BlurMaskFilter(max(0.5f, brushSize * brushSoftness * 0.5f), BlurMaskFilter.Blur.NORMAL)
        }
        return p
    }

    private fun strokeStart(p: Offset) {
        val e = beginPixelEdit() ?: return
        gesturePushed = true
        edit = e
        val sp = makeStrokePaint()
        strokePaint = sp
        fullRedraw = brushOpacity < 0.99f
        val lx = p.x - e.layer.x
        val ly = p.y - e.layer.y
        fullPath.reset()
        fullPath.moveTo(lx, ly)
        fullPath.lineTo(lx + 0.01f, ly)
        lastPt = Offset(lx, ly)
        prevMid = lastPt
        if (fullRedraw) redrawFull() else e.canvas.drawPoint(lx, ly, sp)
        bump()
    }

    private fun strokeMove(p: Offset) {
        val e = edit ?: return
        val sp = strokePaint ?: return
        val cur = Offset(p.x - e.layer.x, p.y - e.layer.y)
        val mid = Offset((lastPt.x + cur.x) / 2f, (lastPt.y + cur.y) / 2f)
        fullPath.quadTo(lastPt.x, lastPt.y, mid.x, mid.y)
        if (fullRedraw) {
            redrawFull()
        } else {
            seg.reset()
            seg.moveTo(prevMid.x, prevMid.y)
            seg.quadTo(lastPt.x, lastPt.y, mid.x, mid.y)
            e.canvas.drawPath(seg, sp)
        }
        prevMid = mid
        lastPt = cur
        bump()
    }

    private fun strokeEnd() {
        val e = edit ?: return
        val sp = strokePaint ?: return
        fullPath.lineTo(lastPt.x, lastPt.y)
        if (fullRedraw) {
            redrawFull()
        } else {
            seg.reset()
            seg.moveTo(prevMid.x, prevMid.y)
            seg.lineTo(lastPt.x, lastPt.y)
            e.canvas.drawPath(seg, sp)
        }
        edit = null
        strokePaint = null
        gesturePushed = false
        bump()
    }

    private fun redrawFull() {
        val e = edit ?: return
        val sp = strokePaint ?: return
        val r = RectF()
        fullPath.computeBounds(r, true)
        val pad = brushSize * (1f + brushSoftness) + 4f
        r.inset(-pad, -pad)
        e.canvas.save()
        e.canvas.clipRect(r)
        e.canvas.drawBitmap(e.base, 0f, 0f, srcPaint)
        e.canvas.drawPath(fullPath, sp)
        e.canvas.restore()
    }

    // ----- سطل رنگ
    private fun fillAt(p: Offset) {
        val e = beginPixelEdit() ?: return
        val sx = floor(p.x - e.layer.x).toInt()
        val sy = floor(p.y - e.layer.y).toInt()
        val fillColor = color
        val tol = tolerance.toInt()
        heavy("در حال پر کردن…") { floodFill(e.work, sx, sy, fillColor, tol) }
    }

    private fun floodFill(bm: Bitmap, sx: Int, sy: Int, fill: Int, tol: Int) {
        val w = bm.width
        val h = bm.height
        if (sx < 0 || sy < 0 || sx >= w || sy >= h) return
        val px = IntArray(w * h)
        bm.getPixels(px, 0, w, 0, 0, w, h)
        val target = px[sy * w + sx]
        val ta = target ushr 24
        val tr = (target shr 16) and 0xFF
        val tg = (target shr 8) and 0xFF
        val tb = target and 0xFF
        fun match(c: Int): Boolean =
            abs((c ushr 24) - ta) <= tol && abs(((c shr 16) and 0xFF) - tr) <= tol &&
                abs(((c shr 8) and 0xFF) - tg) <= tol && abs((c and 0xFF) - tb) <= tol

        val visited = BooleanArray(w * h)
        var stack = IntArray(4096)
        var sp = 0
        stack[sp++] = sy * w + sx
        while (sp > 0) {
            val idx = stack[--sp]
            if (visited[idx] || !match(px[idx])) continue
            val y = idx / w
            val x = idx % w
            var lx = x
            while (lx > 0 && !visited[y * w + lx - 1] && match(px[y * w + lx - 1])) lx--
            var rx = x
            while (rx < w - 1 && !visited[y * w + rx + 1] && match(px[y * w + rx + 1])) rx++
            for (i in lx..rx) {
                visited[y * w + i] = true
                px[y * w + i] = fill
            }
            for (ny in intArrayOf(y - 1, y + 1)) {
                if (ny < 0 || ny >= h) continue
                var inSpan = false
                for (i in lx..rx) {
                    val j = ny * w + i
                    val ok = !visited[j] && match(px[j])
                    if (ok && !inSpan) {
                        if (sp == stack.size) stack = stack.copyOf(sp * 2)
                        stack[sp++] = j
                        inSpan = true
                    } else if (!ok) {
                        inSpan = false
                    }
                }
            }
        }
        bm.setPixels(px, 0, w, 0, 0, w, h)
    }

    // ----- قطره‌چکان
    private fun pickColorAt(p: Offset) {
        val d = doc ?: return
        val x = floor(p.x).toInt()
        val y = floor(p.y).toInt()
        if (x < 0 || y < 0 || x >= d.width || y >= d.height) return
        val bm = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        c.translate(-x.toFloat(), -y.toFloat())
        Compositor.drawLayers(c, d.layers)
        val px = bm.getPixel(0, 0)
        if (android.graphics.Color.alpha(px) > 0) {
            color = android.graphics.Color.rgb(
                android.graphics.Color.red(px), android.graphics.Color.green(px), android.graphics.Color.blue(px)
            )
        }
    }

    // ----- جابه‌جایی
    private var accX = 0f
    private var accY = 0f

    private fun pickLayerAt(p: Offset) {
        val d = doc ?: return
        for (i in d.layers.indices.reversed()) {
            val l = d.layers[i]
            val bm = l.bitmap ?: continue
            if (!l.visible) continue
            val lx = floor(p.x - l.x).toInt()
            val ly = floor(p.y - l.y).toInt()
            if (lx in 0 until bm.width && ly in 0 until bm.height &&
                android.graphics.Color.alpha(bm.getPixel(lx, ly)) > 10
            ) {
                if (i != selected) {
                    clearPreview()
                    selected = i
                }
                return
            }
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val l = selectedLayer() ?: return
        accX += dx
        accY += dy
        val ix = accX.toInt()
        val iy = accY.toInt()
        if (ix != 0 || iy != 0) {
            l.x += ix
            l.y += iy
            accX -= ix
            accY -= iy
            bump()
        }
    }

    // ----- شکل
    private fun shapePaint(): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = color
        p.style = if (shapeFilled && shapeKind != ShapeKind.LINE) Paint.Style.FILL else Paint.Style.STROKE
        p.strokeWidth = brushSize
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        return p
    }

    private fun drawShape(c: Canvas, a: Offset, b: Offset, p: Paint) {
        val l = min(a.x, b.x)
        val t = min(a.y, b.y)
        val r = max(a.x, b.x)
        val bt = max(a.y, b.y)
        when (shapeKind) {
            ShapeKind.RECT -> c.drawRect(l, t, r, bt, p)
            ShapeKind.ELLIPSE -> c.drawOval(l, t, r, bt, p)
            ShapeKind.LINE -> c.drawLine(a.x, a.y, b.x, b.y, p)
        }
    }

    private fun commitShape() {
        val a = shapeStart ?: return
        val b = shapeEnd ?: return
        shapeStart = null
        shapeEnd = null
        if (abs(a.x - b.x) < 2f && abs(a.y - b.y) < 2f) return
        val e = beginPixelEdit() ?: return
        drawShape(
            e.canvas,
            Offset(a.x - e.layer.x, a.y - e.layer.y),
            Offset(b.x - e.layer.x, b.y - e.layer.y),
            shapePaint()
        )
        bump()
    }

    /** برای رسم پیش‌نمایش شکل و ناحیه‌ی برش؛ مختصات سند. */
    fun drawOverlays(c: Canvas) {
        val a = shapeStart
        val b = shapeEnd
        if (a != null && b != null) drawShape(c, a, b, shapePaint())
        val cr = cropRect
        val d = doc
        if (cr != null && d != null) {
            val w = d.width.toFloat()
            val h = d.height.toFloat()
            val l = cr.left.coerceIn(0f, w)
            val t = cr.top.coerceIn(0f, h)
            val r = cr.right.coerceIn(0f, w)
            val bt = cr.bottom.coerceIn(0f, h)
            val dim = Paint()
            dim.color = 0xAA000000.toInt()
            c.drawRect(0f, 0f, w, t, dim)
            c.drawRect(0f, bt, w, h, dim)
            c.drawRect(0f, t, l, bt, dim)
            c.drawRect(r, t, w, bt, dim)
            val line = Paint(Paint.ANTI_ALIAS_FLAG)
            line.style = Paint.Style.STROKE
            line.color = android.graphics.Color.WHITE
            line.strokeWidth = 2f / viewScale
            c.drawRect(l, t, r, bt, line)
        }
    }

    // ----- برش بوم
    fun applyCrop() {
        val d = doc ?: return
        val r = cropRect ?: return
        val l = max(0, r.left.toInt())
        val t = max(0, r.top.toInt())
        val rr = min(d.width, r.right.toInt())
        val bb = min(d.height, r.bottom.toInt())
        if (rr - l < 8 || bb - t < 8) {
            toast = "ناحیه‌ی برش خیلی کوچک است"
            return
        }
        pushHistory()
        for (ly in d.layers) {
            ly.x -= l
            ly.y -= t
        }
        d.width = rr - l
        d.height = bb - t
        cropRect = null
        docSerial++
        bump()
    }

    fun cancelCrop() {
        cropRect = null
    }

    // ----- متن
    fun addText(text: String, sizePx: Float, bold: Boolean) {
        val d = doc ?: return
        val at = textAnchor ?: return
        textAnchor = null
        if (text.isBlank()) return
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.color = color
        tp.textSize = sizePx
        tp.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        var widest = 1f
        for (line in text.split("\n")) widest = max(widest, Layout.getDesiredWidth(line, tp))
        val w = ceil(widest).toInt() + 4
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val pad = ceil(sizePx * 0.2f).toInt()
        val bm = Bitmap.createBitmap(layout.width + pad * 2, layout.height + pad * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bm)
        c.translate(pad.toFloat(), pad.toFloat())
        layout.draw(c)
        pushHistory()
        val l = Layer(Ids.next(), text.lines().first().take(20), bm, (at.x - bm.width / 2f).roundToInt(), (at.y - bm.height / 2f).roundToInt())
        d.layers.add(min(selected + 1, d.layers.size), l)
        selected = d.layers.indexOf(l)
        tool = Tool.MOVE
        bump()
    }

    // ------------------------------------------------------------ adjustments & filters
    fun setAdjust(a: Adjust) {
        adj = a
        val l = selectedLayer() ?: return
        if (l.bitmap == null) return
        l.filter = if (a == Adjust()) null else ColorMatrixColorFilter(buildAdjustMatrix(a))
        bump()
    }

    private fun clearPreview() {
        doc?.layers?.forEach { it.filter = null }
        adj = Adjust()
    }

    fun adjustCancel() {
        clearPreview()
        bump()
    }

    private fun bake(src: Bitmap, f: ColorFilter): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint()
        p.colorFilter = f
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }

    fun adjustApply() {
        val l = selectedLayer() ?: return
        val bm = l.bitmap
        if (bm == null) {
            toast = "این لایه خالی است"
            return
        }
        if (adj == Adjust()) return
        val f = ColorMatrixColorFilter(buildAdjustMatrix(adj))
        pushHistory()
        l.filter = null
        adj = Adjust()
        heavy("در حال اعمال تنظیمات…") { l.bitmap = bake(bm, f) }
    }

    fun applyMatrix(m: ColorMatrix) {
        val l = selectedLayer() ?: return
        val bm = l.bitmap
        if (bm == null) {
            toast = "این لایه خالی است"
            return
        }
        val f = ColorMatrixColorFilter(m)
        pushHistory()
        l.filter = null
        adj = Adjust()
        heavy("در حال اعمال فیلتر…") { l.bitmap = bake(bm, f) }
    }

    private fun scaled(src: Bitmap, w: Int, h: Int, smooth: Boolean): Bitmap =
        Bitmap.createScaledBitmap(src, max(1, w), max(1, h), smooth)

    private fun blurPass(src: Bitmap, factor: Float): Bitmap {
        var cur = src
        var rem = factor
        while (rem > 2f) {
            cur = scaled(cur, cur.width / 2, cur.height / 2, true)
            rem /= 2f
        }
        cur = scaled(cur, (src.width / factor).toInt(), (src.height / factor).toInt(), true)
        return scaled(cur, src.width, src.height, true)
    }

    fun applyBlur(radius: Float) {
        val l = selectedLayer() ?: return
        val bm = l.bitmap
        if (bm == null) {
            toast = "این لایه خالی است"
            return
        }
        pushHistory()
        l.filter = null
        val f = (radius / 2f).coerceAtLeast(1.5f)
        heavy("در حال محو کردن…") { l.bitmap = blurPass(blurPass(bm, f), f * 0.6f + 1f) }
    }

    fun applyPixelate(size: Float) {
        val l = selectedLayer() ?: return
        val bm = l.bitmap
        if (bm == null) {
            toast = "این لایه خالی است"
            return
        }
        pushHistory()
        l.filter = null
        heavy("در حال پیکسلی کردن…") {
            val small = scaled(bm, (bm.width / size).toInt(), (bm.height / size).toInt(), true)
            l.bitmap = scaled(small, bm.width, bm.height, false)
        }
    }

    // ------------------------------------------------------------ gestures (from canvas)
    private var downScreen = Offset.Zero

    fun gestureStart(t: Tool, screen: Offset) {
        gesturePushed = false
        downScreen = screen
        val p = toDoc(screen)
        when (t) {
            Tool.MOVE -> {
                if (autoSelect) pickLayerAt(p)
                pushHistory()
                gesturePushed = true
                accX = 0f
                accY = 0f
            }
            Tool.BRUSH, Tool.ERASER -> strokeStart(p)
            Tool.FILL -> fillAt(p)
            Tool.PICKER -> pickColorAt(p)
            Tool.TEXT -> {}
            Tool.SHAPE -> {
                shapeStart = p
                shapeEnd = p
            }
            Tool.CROP -> {
                cropAnchor = p
                cropRect = null
            }
        }
    }

    fun gestureMove(t: Tool, screen: Offset, delta: Offset) {
        val p = toDoc(screen)
        when (t) {
            Tool.MOVE -> moveBy(delta.x / viewScale, delta.y / viewScale)
            Tool.BRUSH, Tool.ERASER -> strokeMove(p)
            Tool.PICKER -> pickColorAt(p)
            Tool.SHAPE -> shapeEnd = p
            Tool.CROP -> {
                val a = cropAnchor
                if (a != null) cropRect = Rect(min(a.x, p.x), min(a.y, p.y), max(a.x, p.x), max(a.y, p.y))
            }
            else -> {}
        }
    }

    fun gestureEnd(t: Tool, screen: Offset) {
        when (t) {
            Tool.BRUSH, Tool.ERASER -> strokeEnd()
            Tool.SHAPE -> commitShape()
            Tool.TEXT -> {
                if ((screen - downScreen).getDistance() < 6f) textAnchor = toDoc(screen)
            }
            Tool.MOVE -> gesturePushed = false
            else -> {}
        }
    }

    fun gestureCancel(t: Tool) {
        when (t) {
            Tool.BRUSH, Tool.ERASER -> {
                edit = null
                strokePaint = null
                rollback()
            }
            Tool.MOVE -> rollback()
            Tool.SHAPE -> {
                shapeStart = null
                shapeEnd = null
            }
            Tool.CROP -> cropRect = null
            else -> {}
        }
    }
}
