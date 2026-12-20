package com.wingart.psdeditor.psd

import android.graphics.Bitmap
import com.wingart.psdeditor.model.Doc
import com.wingart.psdeditor.model.Layer
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/** نویسنده‌ی PSD ساده: RGB ۸ بیتی، لایه‌دار، بدون فشرده‌سازی، با تصویر ترکیبی شفاف. */
object PsdWriter {

    fun write(doc: Doc, composite: Bitmap, out: OutputStream) {
        val o = DataOutputStream(BufferedOutputStream(out, 1 shl 16))
        val layers = doc.layers.filter { it.bitmap != null }
        val hasLayers = layers.isNotEmpty()

        o.writeBytes("8BPS")
        o.writeShort(1)
        o.write(ByteArray(6))
        o.writeShort(if (hasLayers) 4 else 3)
        o.writeInt(doc.height)
        o.writeInt(doc.width)
        o.writeShort(8)
        o.writeShort(3)
        o.writeInt(0) // color mode data
        o.writeInt(0) // image resources

        if (hasLayers) {
            val recs = layers.map { record(it) }
            var chanBytes = 0L
            for (l in layers) {
                val bm = l.bitmap!!
                chanBytes += 4L * (2L + bm.width.toLong() * bm.height.toLong())
            }
            var liLen = 2L + recs.sumOf { it.size.toLong() } + chanBytes
            val pad = (liLen % 2L).toInt()
            liLen += pad
            o.writeInt((4L + liLen + 4L).toInt())
            o.writeInt(liLen.toInt())
            o.writeShort(-layers.size)
            for (r in recs) o.write(r)
            for (l in layers) writeChannels(o, l.bitmap!!)
            if (pad == 1) o.write(0)
            o.writeInt(0) // global layer mask info
        } else {
            o.writeInt(8)
            o.writeInt(0)
            o.writeInt(0)
        }

        // تصویر ترکیبی: R G B و (در صورت وجود لایه) کانال شفافیت
        val w = composite.width
        val h = composite.height
        val px = IntArray(w * h)
        composite.getPixels(px, 0, w, 0, 0, w, h)
        val buf = ByteArray(w * h)
        o.writeShort(0)
        val shifts = if (hasLayers) intArrayOf(16, 8, 0, 24) else intArrayOf(16, 8, 0)
        for (s in shifts) {
            for (i in px.indices) buf[i] = (px[i] ushr s).toByte()
            o.write(buf)
        }
        o.flush()
    }

    private fun record(l: Layer): ByteArray {
        val bm = l.bitmap!!
        val bw = bm.width
        val bh = bm.height
        val bo = ByteArrayOutputStream()
        val d = DataOutputStream(bo)
        d.writeInt(l.y)
        d.writeInt(l.x)
        d.writeInt(l.y + bh)
        d.writeInt(l.x + bw)
        d.writeShort(4)
        val chLen = 2 + bw * bh
        for (id in intArrayOf(-1, 0, 1, 2)) {
            d.writeShort(id)
            d.writeInt(chLen)
        }
        d.writeBytes("8BIM")
        d.writeBytes(l.blend.key)
        d.writeByte((l.opacity * 255f).roundToInt().coerceIn(0, 255))
        d.writeByte(0)
        d.writeByte(if (l.visible) 0 else 2)
        d.writeByte(0)

        val ascii = l.name.map { if (it.code in 32..126) it else '?' }.joinToString("").take(255)
        val pascalLen = 1 + ascii.length
        val pascalPadded = (pascalLen + 3) / 4 * 4
        val uni = l.name.toByteArray(Charsets.UTF_16BE)
        val luniData = 4 + uni.size
        val luniPadded = (luniData + 3) / 4 * 4
        val extraLen = 4 + 4 + pascalPadded + 12 + luniPadded
        d.writeInt(extraLen)
        d.writeInt(0) // layer mask
        d.writeInt(0) // blending ranges
        d.writeByte(ascii.length)
        d.writeBytes(ascii)
        d.write(ByteArray(pascalPadded - pascalLen))
        d.writeBytes("8BIM")
        d.writeBytes("luni")
        d.writeInt(luniPadded)
        d.writeInt(l.name.length)
        d.write(uni)
        d.write(ByteArray(luniPadded - luniData))
        d.flush()
        return bo.toByteArray()
    }

    private fun writeChannels(o: DataOutputStream, bm: Bitmap) {
        val bw = bm.width
        val bh = bm.height
        val px = IntArray(bw * bh)
        bm.getPixels(px, 0, bw, 0, 0, bw, bh)
        val buf = ByteArray(bw * bh)
        for (shift in intArrayOf(24, 16, 8, 0)) { // A, R, G, B = ids -1, 0, 1, 2
            o.writeShort(0)
            for (i in px.indices) buf[i] = (px[i] ushr shift).toByte()
            o.write(buf)
        }
    }
}
