package com.wingart.psdeditor.ui

import android.graphics.Color as AColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun ColorDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { AColor.colorToHSV(initial, it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    var a by remember { mutableFloatStateOf(AColor.alpha(initial) / 255f) }
    val rgb = AColor.HSVToColor(floatArrayOf(h, s, v))
    val cur = (rgb and 0x00FFFFFF) or ((a * 255f).roundToInt().coerceIn(0, 255) shl 24)
    val hueColors = remember { (0..6).map { Color(AColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) } }
    val palette = remember {
        listOf(
            0xFF000000, 0xFFFFFFFF, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835,
            0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF8B7CFF, 0xFFD81B60
        ).map { it.toInt() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("انتخاب رنگ", color = TextHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF3A3A48))
                        .background(Color(cur))
                )
                LabeledSlider(
                    "رنگ", h, 0f..360f, "${h.roundToInt()}°", { h = it }
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("طیف", color = TextLo, fontSize = 12.sp, modifier = Modifier.size(width = 54.dp, height = 16.dp))
                    FlatSlider(h, { h = it }, Modifier.weight(1f), 0f..360f, trackBrush = Brush.horizontalGradient(hueColors))
                    Box(Modifier.size(44.dp, 1.dp))
                }
                LabeledSlider("اشباع", s, 0f..1f, "${(s * 100).roundToInt()}٪", { s = it })
                LabeledSlider("روشنایی", v, 0f..1f, "${(v * 100).roundToInt()}٪", { v = it })
                LabeledSlider("شفافیت", a, 0f..1f, "${(a * 100).roundToInt()}٪", { a = it })
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    palette.forEach { c ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .border(1.dp, Line, CircleShape)
                                .background(Color(c))
                                .clickable {
                                    val t = FloatArray(3)
                                    AColor.colorToHSV(c, t)
                                    h = t[0]
                                    s = t[1]
                                    v = t[2]
                                }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(cur) }) { Text("تأیید", color = Violet) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = TextLo) } }
    )
}

@Composable
fun TextDialog(onDismiss: () -> Unit, onAdd: (String, Float, Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var size by remember { mutableFloatStateOf(96f) }
    var bold by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("افزودن متن", color = TextHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("متن") },
                    modifier = Modifier.fillMaxWidth()
                )
                LabeledSlider("اندازه", size, 16f..400f, "${size.roundToInt()}", { size = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = bold, onCheckedChange = { bold = it })
                    Text("ضخیم", color = TextHi)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(text, size, bold) }) { Text("افزودن", color = Violet) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = TextLo) } }
    )
}

@Composable
fun RenameDialog(initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("نام لایه", color = TextHi) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onOk(text) }) { Text("تأیید", color = Violet) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = TextLo) } }
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(title, color = TextHi) },
        text = { Text(body, color = TextLo) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Violet) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = TextLo) } }
    )
}

@Composable
fun NewDocDialog(onDismiss: () -> Unit, onCreate: (Int, Int, Int?) -> Unit) {
    var w by remember { mutableStateOf("1080") }
    var h by remember { mutableStateOf("1080") }
    var bg by remember { mutableIntStateOf(0) }
    val presets = remember {
        listOf(
            Triple("پست ۱۰۸۰×۱۰۸۰", 1080, 1080),
            Triple("استوری ۱۰۸۰×۱۹۲۰", 1080, 1920),
            Triple("افقی ۱۹۲۰×۱۰۸۰", 1920, 1080),
            Triple("۲۰۴۸×۲۰۴۸", 2048, 2048)
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("بوم جدید", color = TextHi) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (label, pw, ph) ->
                        Chip(label, w == pw.toString() && h == ph.toString()) {
                            w = pw.toString()
                            h = ph.toString()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = w,
                        onValueChange = { w = it.filter(Char::isDigit).take(4) },
                        label = { Text("عرض") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = h,
                        onValueChange = { h = it.filter(Char::isDigit).take(4) },
                        label = { Text("ارتفاع") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("سفید", bg == 0) { bg = 0 }
                    Chip("شفاف", bg == 1) { bg = 1 }
                    Chip("مشکی", bg == 2) { bg = 2 }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val color: Int? = when (bg) {
                    0 -> 0xFFFFFFFF.toInt()
                    2 -> 0xFF000000.toInt()
                    else -> null
                }
                onCreate(w.toIntOrNull() ?: 1080, h.toIntOrNull() ?: 1080, color)
            }) { Text("ساخت", color = Violet) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = TextLo) } }
    )
}
