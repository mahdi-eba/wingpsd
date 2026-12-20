package com.wingart.psdeditor.psd

import android.graphics.Bitmap
import com.wingart.psdeditor.model.Blend
import com.wingart.psdeditor.model.Ids
import com.wingart.psdeditor.model.Layer
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Inflater

class PsdException(message: String) : Exception(message)

class PsdResult(
    val width: Int,
    val height: Int,
    val layers: List<Layer>,
    val badLayers: Int,
    val step: Int
)

/**
 * پارسر PSD بر اساس مستندات رسمی Adobe.
 * پشتیبانی: RGB / Grayscale / CMYK، عمق ۸ و ۱۶ بیت، فشرده‌سازی Raw / RLE / ZIP،
 * ماسک لایه، حالت‌های ترکیب پایه، نام یونیکد و گروه‌ها (به صورت تخت).
 */
object PsdParser {

    private class Ch(val id: Int, val length: Int)

    private class Rec(
        val top: Int, val left: Int, val bottom: Int, val right: Int,
        val channels: List<Ch>, val blendKey: String, val opacity: Int, val flags: Int,
        val name: String, val section: Int,
        val hasMask: Boolean, val mTop: Int, val mLeft: Int, val mBottom: Int, val mRight: Int,
        val mDefault: Int, val mFlags: Int
    ) {
        val visible: Boolean get() = (flags and 2) == 0
    }

    private fun ByteArray?.u(i: Int, def: Int): Int = if (this == null) def else this[i].toInt() and 0xFF

    fun parse(file: File, maxPixels: Long = 12_000_000L): PsdResult {
        RandomAccessFile(file, "r").use { raf ->
            val b = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
            return parse(b, maxPixels)
        }
    }

    private fun skip(b: ByteBuffer, n: Int) {
        b.position(b.position() + n)
    }

    private fun ascii(b: ByteBuffer, n: Int): String {
        val a = ByteArray(n)
        b.get(a)
        return String(a, Charsets.ISO_8859_1)
    }

    private fun parse(b: ByteBuffer, maxPixels: Long): PsdResult {
        if (b.capacity() < 30) throw PsdException("فایل خیلی کوچک یا خراب است")
        if (ascii(b, 4) != "8BPS") throw PsdException("این فایل PSD نیست")
        val version = b.short.toInt()
        if (version == 2) throw PsdException("فرمت PSB (فایل خیلی بزرگ) پشتیبانی نمی‌شود")
        if (version != 1) throw PsdException("نسخه‌ی PSD ناشناخته است")
        skip(b, 6)
        val nCh = b.short.toInt() and 0xFFFF
        val height = b.int
        val width = b.int
        val depth = b.short.toInt()
        val mode = b.short.toInt()
        if (width <= 0 || height <= 0) throw PsdException("ابعاد فایل نامعتبر است")
        if (depth != 8 && depth != 16) throw PsdException("عمق رنگ $depth بیت پشتیبانی نمی‌شود (فقط ۸ و ۱۶ بیت)")
        if (mode != 1 && mode != 3 && mode != 4) {
            throw PsdException("مدل رنگی این فایل پشتیبانی نمی‌شود (فقط RGB، خاکستری و CMYK)")
        }
        val total = width.toLong() * height.toLong()
        var step = 1
        while (total / (step.toLong() * step.toLong()) > maxPixels) step++

        val cm = b.int
        skip(b, cm)
        val ir = b.int
        skip(b, ir)
        val miLen = b.int
        val miStart = b.position()
        val miEnd = miStart + miLen

        val out = ArrayList<Layer>()
        var bad = 0
        if (miLen > 0) {
            try {
                val liLen = b.int
                val liStart = b.position()
                if (liLen > 0) {
                    bad = parseLayerBody(b, depth, mode, step, out)
                } else if (depth == 16) {
                    // در فایل‌های ۱۶ بیتی لایه‌ها داخل بلوک Lr16 هستند
                    b.position(liStart + liLen)
                    val gm = b.int
                    skip(b, gm)
                    while (b.position() + 12 <= miEnd) {
                        ascii(b, 4)
                        val key = ascii(b, 4)
                        val len = b.int
                        val start = b.position()
                        if (key == "Lr16") {
                            bad = parseLayerBody(b, depth, mode, step, out)
                            break
                        }
                        b.position(nextBlock(b, start, len, miEnd))
                    }
                }
            } catch (e: OutOfMemoryError) {
                throw e
            } catch (e: Exception) {
                out.clear()
                bad = -1
            }
        }

        if (out.isEmpty()) {
            b.position(miEnd)
            val bmp = parseComposite(b, nCh, width, height, depth, mode, step)
            out.add(Layer(Ids.next(), "Background", bmp, 0, 0))
        }
        return PsdResult((width + step - 1) / step, (height + step - 1) / step, out, bad, step)
    }

    private fun isSig(b: ByteBuffer, pos: Int): Boolean {
        if (pos < 0 || pos + 4 > b.limit()) return false
        val s = String(byteArrayOf(b.get(pos), b.get(pos + 1), b.get(pos + 2), b.get(pos + 3)), Charsets.ISO_8859_1)
        return s == "8BIM" || s == "8B64"
    }

    private fun nextBlock(b: ByteBuffer, start: Int, len: Int, limit: Int): Int {
        var next = start + len
        if (next + 4 <= limit && !isSig(b, next)) {
            for (pad in 1..3) {
                if (isSig(b, next + pad)) {
                    next += pad
                    break
                }
            }
        }
        return minOf(next, limit)
    }

    // ---------------------------------------------------------------- layers

    private fun parseLayerBody(b: ByteBuffer, depth: Int, mode: Int, step: Int, out: MutableList<Layer>): Int {
        var count = b.short.toInt()
        if (count < 0) count = -count
        if (count == 0) return 0
        val recs = ArrayList<Rec>(count)
        repeat(count) { recs.add(readRecord(b)) }
        var pos = b.position()
        val built = arrayOfNulls<Layer>(count)
        var bad = 0
        for ((i, r) in recs.withIndex()) {
            val starts = IntArray(r.channels.size)
            for (k in r.channels.indices) {
                starts[k] = pos
                pos += r.channels[k].length
            }
            if (r.section != 0) continue
            try {
                built[i] = buildLayer(b, r, starts, depth, mode, step)
            } catch (e: Exception) {
                bad++
                built[i] = Layer(Ids.next(), r.name, null, 0, 0)
            }
        }
        // گروه‌ها: از بالا به پایین؛ سرگروه (۱ یا ۲) وارد پشته و جداکننده (۳) از پشته خارج می‌شود
        val stack = ArrayList<Boolean>()
        for (i in recs.indices.reversed()) {
            val r = recs[i]
            when (r.section) {
                1, 2 -> stack.add(r.visible)
                3 -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> {
                    val l = built[i]
                    if (l != null) l.visible = r.visible && stack.all { it }
                }
            }
        }
        for (l in built) if (l != null) out.add(l)
        return bad
    }

    private fun readRecord(b: ByteBuffer): Rec {
        val top = b.int
        val left = b.int
        val bottom = b.int
        val right = b.int
        val n = b.short.toInt() and 0xFFFF
        val chs = ArrayList<Ch>(n)
        repeat(n) {
            val id = b.short.toInt()
            val len = b.int
            chs.add(Ch(id, len))
        }
        skip(b, 4) // 8BIM
        val key = ascii(b, 4)
        val opacity = b.get().toInt() and 0xFF
        b.get() // clipping
        val flags = b.get().toInt() and 0xFF
        b.get() // filler
        val extraLen = b.int
        val extraEnd = b.position() + extraLen

        val maskLen = b.int
        var hasMask = false
        var mt = 0
        var ml = 0
        var mb = 0
        var mr = 0
        var md = 0
        var mf = 0
        if (maskLen >= 20) {
            val mStart = b.position()
            mt = b.int
            ml = b.int
            mb = b.int
            mr = b.int
            md = b.get().toInt() and 0xFF
            mf = b.get().toInt() and 0xFF
            hasMask = true
            b.position(mStart + maskLen)
        } else {
            skip(b, maskLen)
        }
        val brLen = b.int
        skip(b, brLen)

        val nameLen = b.get().toInt() and 0xFF
        val nameBytes = ByteArray(nameLen)
        b.get(nameBytes)
        val padded = ((1 + nameLen + 3) / 4) * 4
        skip(b, padded - (1 + nameLen))
        var name = String(nameBytes, Charsets.ISO_8859_1)

        var section = 0
        while (b.position() + 12 <= extraEnd) {
            ascii(b, 4)
            val k = ascii(b, 4)
            val len = b.int
            val start = b.position()
            if (k == "luni" && len >= 4) {
                val chars = b.int
                if (chars >= 0 && chars * 2 <= len - 4) {
                    val sb = ByteArray(chars * 2)
                    b.get(sb)
                    name = String(sb, Charsets.UTF_16BE)
                }
            } else if (k == "lsct" && len >= 4) {
                section = b.int
            }
            b.position(nextBlock(b, start, len, extraEnd))
        }
        b.position(extraEnd)
        return Rec(top, left, bottom, right, chs, key, opacity, flags, name, section, hasMask, mt, ml, mb, mr, md, mf)
    }

    private fun buildLayer(b: ByteBuffer, r: Rec, starts: IntArray, depth: Int, mode: Int, step: Int): Layer {
        val w = r.right - r.left
        val h = r.bottom - r.top
        val layer = Layer(Ids.next(), r.name, null, Math.floorDiv(r.left, step), Math.floorDiv(r.top, step))
        layer.opacity = r.opacity / 255f
        layer.blend = Blend.fromKey(r.blendKey)
        layer.visible = r.visible
        if (w <= 0 || h <= 0) return layer

        val ow = (w + step - 1) / step
        val oh = (h + step - 1) / step
        val planes = HashMap<Int, ByteArray>()
        var maskPlane: ByteArray? = null
        var mow = 0
        var moh = 0
        val maskUsable = r.hasMask && (r.mFlags and 2) == 0 && r.mRight > r.mLeft && r.mBottom > r.mTop
        for ((k, ch) in r.channels.withIndex()) {
            if (ch.length < 2) continue
            if (ch.id == -2) {
                if (maskUsable) {
                    val mw = r.mRight - r.mLeft
                    val mh = r.mBottom - r.mTop
                    maskPlane = decodeChannel(b, starts[k], ch.length, mw, mh, depth, step)
                    mow = (mw + step - 1) / step
                    moh = (mh + step - 1) / step
                }
            } else if (ch.id in -1..3) {
                planes[ch.id] = decodeChannel(b, starts[k], ch.length, w, h, depth, step)
            }
        }
        val px = composePixels(ow * oh, mode, planes)
        val mp = maskPlane
        if (mp != null) {
            for (oy in 0 until oh) {
                val dy = r.top + oy * step - r.mTop
                for (ox in 0 until ow) {
                    val dx = r.left + ox * step - r.mLeft
                    val mv = if (dx < 0 || dy < 0 || dx / step >= mow || dy / step >= moh) {
                        r.mDefault
                    } else {
                        mp[(dy / step) * mow + dx / step].toInt() and 0xFF
                    }
                    val i = oy * ow + ox
                    val a = px[i] ushr 24
                    px[i] = ((a * mv / 255) shl 24) or (px[i] and 0xFFFFFF)
                }
            }
        }
        layer.bitmap = Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888)
        return layer
    }

    private fun composePixels(n: Int, mode: Int, p: Map<Int, ByteArray>): IntArray {
        val px = IntArray(n)
        val alpha = p[-1]
        when (mode) {
            1 -> {
                val g = p[0]
                for (i in 0 until n) {
                    val v = g.u(i, 0)
                    px[i] = (alpha.u(i, 255) shl 24) or (v shl 16) or (v shl 8) or v
                }
            }
            3 -> {
                val r = p[0]
                val g = p[1]
                val bl = p[2]
                for (i in 0 until n) {
                    px[i] = (alpha.u(i, 255) shl 24) or (r.u(i, 0) shl 16) or (g.u(i, 0) shl 8) or bl.u(i, 0)
                }
            }
            else -> {
                // CMYK در PSD معکوس ذخیره می‌شود (۲۵۵ = بدون جوهر)
                val c = p[0]
                val m = p[1]
                val y = p[2]
                val k = p[3]
                for (i in 0 until n) {
                    val kk = k.u(i, 255)
                    val r = c.u(i, 255) * kk / 255
                    val g = m.u(i, 255) * kk / 255
                    val bl = y.u(i, 255) * kk / 255
                    px[i] = (alpha.u(i, 255) shl 24) or (r shl 16) or (g shl 8) or bl
                }
            }
        }
        return px
    }

    // ------------------------------------------------------------ composite

    private fun parseComposite(b: ByteBuffer, nCh: Int, w: Int, h: Int, depth: Int, mode: Int, step: Int): Bitmap {
        val comp = b.short.toInt() and 0xFFFF
        val bps = depth / 8
        val pos = b.position()
        val needed = when (mode) {
            1 -> 1
            3 -> 3
            else -> 4
        }
        if (nCh < needed) throw PsdException("تعداد کانال‌های تصویر کم است")
        val planes = HashMap<Int, ByteArray>()
        when (comp) {
            0 -> for (c in 0 until needed) {
                planes[c] = decodeRaw(b, pos + c * w * h * bps, w, h, bps, step)
            }
            1 -> {
                val table = pos
                var dp = pos + nCh * h * 2
                for (c in 0 until nCh) {
                    val countsPos = table + c * h * 2
                    if (c < needed) planes[c] = decodeRle(b, countsPos, dp, w, h, bps, step)
                    dp += sumCounts(b, countsPos, h)
                }
            }
            else -> throw PsdException("نوع فشرده‌سازی تصویر ترکیبی پشتیبانی نمی‌شود")
        }
        val ow = (w + step - 1) / step
        val oh = (h + step - 1) / step
        val px = composePixels(ow * oh, mode, planes)
        for (i in px.indices) px[i] = px[i] or (0xFF shl 24)
        return Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888)
    }

    // -------------------------------------------------------------- decoding

    private fun decodeChannel(b: ByteBuffer, start: Int, length: Int, w: Int, h: Int, depth: Int, step: Int): ByteArray {
        val comp = b.getShort(start).toInt() and 0xFFFF
        val dataPos = start + 2
        val dataLen = length - 2
        val bps = depth / 8
        return when (comp) {
            0 -> decodeRaw(b, dataPos, w, h, bps, step)
            1 -> decodeRle(b, dataPos, dataPos + h * 2, w, h, bps, step)
            2 -> decodeZip(b, dataPos, dataLen, w, h, bps, step, false)
            3 -> decodeZip(b, dataPos, dataLen, w, h, bps, step, true)
            else -> throw PsdException("نوع فشرده‌سازی $comp پشتیبانی نمی‌شود")
        }
    }

    private fun decodeRaw(b: ByteBuffer, pos: Int, w: Int, h: Int, bps: Int, step: Int): ByteArray {
        val ow = (w + step - 1) / step
        val oh = (h + step - 1) / step
        val out = ByteArray(ow * oh)
        for (oy in 0 until oh) {
            val rowStart = pos + oy * step * w * bps
            for (ox in 0 until ow) out[oy * ow + ox] = b.get(rowStart + ox * step * bps)
        }
        return out
    }

    private fun sumCounts(b: ByteBuffer, countsPos: Int, h: Int): Int {
        var s = 0
        for (y in 0 until h) s += b.getShort(countsPos + y * 2).toInt() and 0xFFFF
        return s
    }

    private fun decodeRle(b: ByteBuffer, countsPos: Int, dataPos: Int, w: Int, h: Int, bps: Int, step: Int): ByteArray {
        val ow = (w + step - 1) / step
        val oh = (h + step - 1) / step
        val out = ByteArray(ow * oh)
        val rowLen = w * bps
        val row = ByteArray(rowLen)
        var dp = dataPos
        for (y in 0 until h) {
            val cnt = b.getShort(countsPos + y * 2).toInt() and 0xFFFF
            if (y % step == 0) {
                java.util.Arrays.fill(row, 0)
                var ip = dp
                val end = dp + cnt
                var op = 0
                while (ip < end && op < rowLen) {
                    val n = b.get(ip++).toInt()
                    if (n >= 0) {
                        var c = n + 1
                        while (c-- > 0) {
                            val v = b.get(ip++)
                            if (op < rowLen) row[op++] = v
                        }
                    } else if (n != -128) {
                        var c = 1 - n
                        val v = b.get(ip++)
                        while (c-- > 0) {
                            if (op < rowLen) row[op++] = v
                        }
                    }
                }
                val oy = y / step
                for (ox in 0 until ow) out[oy * ow + ox] = row[ox * step * bps]
            }
            dp += cnt
        }
        return out
    }

    private fun decodeZip(
        b: ByteBuffer, dataPos: Int, dataLen: Int, w: Int, h: Int, bps: Int, step: Int, predict: Boolean
    ): ByteArray {
        val src = ByteArray(dataLen)
        val d = b.duplicate()
        d.position(dataPos)
        d.get(src)
        val raw = ByteArray(w * h * bps)
        val inf = Inflater()
        inf.setInput(src)
        var off = 0
        while (off < raw.size) {
            val n = inf.inflate(raw, off, raw.size - off)
            if (n == 0 && (inf.finished() || inf.needsInput() || inf.needsDictionary())) break
            off += n
        }
        inf.end()
        if (predict) {
            for (y in 0 until h) {
                val base = y * w * bps
                if (bps == 1) {
                    for (x in 1 until w) raw[base + x] = (raw[base + x] + raw[base + x - 1]).toByte()
                } else {
                    for (x in 1 until w) {
                        val i = base + x * 2
                        val cur = ((raw[i].toInt() and 0xFF) shl 8) or (raw[i + 1].toInt() and 0xFF)
                        val prev = ((raw[i - 2].toInt() and 0xFF) shl 8) or (raw[i - 1].toInt() and 0xFF)
                        val v = (cur + prev) and 0xFFFF
                        raw[i] = (v shr 8).toByte()
                        raw[i + 1] = v.toByte()
                    }
                }
            }
        }
        val ow = (w + step - 1) / step
        val oh = (h + step - 1) / step
        val out = ByteArray(ow * oh)
        for (oy in 0 until oh) {
            val rowStart = oy * step * w * bps
            for (ox in 0 until ow) out[oy * ow + ox] = raw[rowStart + ox * step * bps]
        }
        return out
    }
}
