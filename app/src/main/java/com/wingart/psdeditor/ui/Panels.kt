package com.wingart.psdeditor.ui

import android.graphics.ColorMatrix
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wingart.psdeditor.editor.Adjust
import com.wingart.psdeditor.editor.EditorViewModel
import com.wingart.psdeditor.model.Blend
import com.wingart.psdeditor.model.Layer
import kotlin.math.roundToInt

@Composable
private fun Handle() {
    Box(
        Modifier
            .width(40.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Line)
    )
}

@Composable
private fun LayerThumb(l: Layer) {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color2),
        contentAlignment = Alignment.Center
    ) {
        val bm = l.bitmap
        if (bm != null) {
            Image(
                bitmap = bm.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

private val Color2 = androidx.compose.ui.graphics.Color(0xFF2A2A36)

@Composable
fun LayersPanel(vm: EditorViewModel, onClose: () -> Unit, onAddImage: () -> Unit, onRename: () -> Unit) {
    val d = vm.doc ?: return
    val rev = vm.rev
    val sel = d.layers.getOrNull(vm.selected)
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = Panel,
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)
                .heightIn(max = 560.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Handle() }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "لایه‌ها (${d.layers.size})",
                    color = TextHi,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "بستن", tint = TextHi) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                ActionBtn(Icons.Rounded.Add, "لایه جدید") { vm.addLayer() }
                ActionBtn(Icons.Rounded.AddPhotoAlternate, "تصویر", onClick = onAddImage)
                ActionBtn(Icons.Rounded.ContentCopy, "کپی") { vm.duplicateLayer() }
                ActionBtn(Icons.Rounded.MergeType, "ادغام") { vm.mergeDown() }
                ActionBtn(Icons.Rounded.ArrowUpward, "بالا") { vm.moveLayer(1) }
                ActionBtn(Icons.Rounded.ArrowDownward, "پایین") { vm.moveLayer(-1) }
                ActionBtn(Icons.Rounded.Edit, "نام", onClick = onRename)
                ActionBtn(Icons.Rounded.Flip, "آینه افقی") { vm.transformLayer(0) }
                ActionBtn(Icons.Rounded.Flip, "آینه عمودی") { vm.transformLayer(1) }
                ActionBtn(Icons.Rounded.RotateRight, "چرخش") { vm.transformLayer(2) }
                ActionBtn(Icons.Rounded.Delete, "حذف") { vm.deleteLayer() }
            }
            if (sel != null) {
                LabeledSlider(
                    "شفافیت", sel.opacity, 0f..1f, "${(sel.opacity * 100).roundToInt()}٪",
                    { vm.setOpacity(it) }, { vm.endMeta() }
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Blend.values().forEach { b -> Chip(b.label, sel.blend == b) { vm.setBlend(b) } }
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                val shown = d.layers.asReversed()
                itemsIndexed(shown, key = { _, l -> l.id }) { di, l ->
                    val real = d.layers.lastIndex - di
                    val isSel = real == vm.selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isSel) Violet.copy(alpha = 0.18f) else Panel2)
                            .clickable { vm.select(real) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LayerThumb(l)
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                l.name, color = TextHi, fontSize = 14.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val bm = l.bitmap
                            val size = if (bm == null) "خالی" else "${bm.width}×${bm.height}"
                            Text(
                                "$size  •  ${l.blend.label}  •  ${(l.opacity * 100).roundToInt()}٪",
                                color = TextLo, fontSize = 11.sp, maxLines = 1
                            )
                        }
                        IconButton(onClick = { vm.toggleVisible(real) }) {
                            Icon(
                                if (l.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                "نمایش",
                                tint = if (l.visible) TextHi else TextLo
                            )
                        }
                    }
                }
            }
            if (rev < 0) Spacer(Modifier.height(0.dp))
        }
    }
}

private data class Preset(val name: String, val matrix: () -> ColorMatrix)

@Composable
fun AdjustPanel(vm: EditorViewModel, onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var blur by remember { androidx.compose.runtime.mutableFloatStateOf(8f) }
    var pix by remember { androidx.compose.runtime.mutableFloatStateOf(12f) }
    DisposableEffect(Unit) { onDispose { vm.adjustCancel() } }
    val a = vm.adj
    val presets = remember {
        listOf(
            Preset("وارونه") {
                ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
            },
            Preset("سیاه‌وسفید") { ColorMatrix().also { it.setSaturation(0f) } },
            Preset("سپیا") {
                ColorMatrix(floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
            },
            Preset("گرم") {
                ColorMatrix(floatArrayOf(1.1f, 0f, 0f, 0f, 12f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0.88f, 0f, -12f, 0f, 0f, 0f, 1f, 0f))
            },
            Preset("سرد") {
                ColorMatrix(floatArrayOf(0.9f, 0f, 0f, 0f, -10f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.12f, 0f, 14f, 0f, 0f, 0f, 1f, 0f))
            }
        )
    }
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = Panel,
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Handle() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Chip("رنگ و نور", tab == 0) { tab = 0 }
                Spacer(Modifier.width(8.dp))
                Chip("فیلتر", tab == 1) { tab = 1 }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "بستن", tint = TextHi) }
            }
            Spacer(Modifier.height(6.dp))
            if (tab == 0) {
                LabeledSlider("روشنایی", a.brightness, -100f..100f, "${a.brightness.roundToInt()}", { vm.setAdjust(a.copy(brightness = it)) })
                LabeledSlider("کنتراست", a.contrast, -100f..100f, "${a.contrast.roundToInt()}", { vm.setAdjust(a.copy(contrast = it)) })
                LabeledSlider("اشباع", a.saturation, -100f..100f, "${a.saturation.roundToInt()}", { vm.setAdjust(a.copy(saturation = it)) })
                LabeledSlider("طیف رنگ", a.hue, -180f..180f, "${a.hue.roundToInt()}°", { vm.setAdjust(a.copy(hue = it)) })
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { p -> Chip(p.name, false) { vm.applyMatrix(p.matrix()) } }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { vm.setAdjust(Adjust()) }) { Text("بازنشانی", color = TextLo) }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { vm.adjustApply() },
                        enabled = a != Adjust(),
                        colors = ButtonDefaults.buttonColors(containerColor = Violet, contentColor = Ink)
                    ) { Text("اعمال روی لایه") }
                }
            } else {
                LabeledSlider("شعاع", blur, 2f..60f, "${blur.roundToInt()}", { blur = it })
                Button(
                    onClick = { vm.applyBlur(blur) },
                    colors = ButtonDefaults.buttonColors(containerColor = Panel2, contentColor = TextHi),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("محو کردن (بلور)") }
                Spacer(Modifier.height(10.dp))
                LabeledSlider("اندازه", pix, 3f..80f, "${pix.roundToInt()}", { pix = it })
                Button(
                    onClick = { vm.applyPixelate(pix) },
                    colors = ButtonDefaults.buttonColors(containerColor = Panel2, contentColor = TextHi),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("پیکسلی کردن") }
            }
        }
    }
}
