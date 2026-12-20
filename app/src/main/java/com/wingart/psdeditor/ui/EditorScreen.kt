package com.wingart.psdeditor.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawIntoCanvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wingart.psdeditor.editor.EditorViewModel
import com.wingart.psdeditor.editor.ExportFormat
import com.wingart.psdeditor.editor.ShapeKind
import com.wingart.psdeditor.editor.Tool
import com.wingart.psdeditor.model.Compositor

class EditorActions(
    val addImage: () -> Unit,
    val openOther: () -> Unit,
    val export: (ExportFormat) -> Unit
)

private fun toolIcon(t: Tool): ImageVector = when (t) {
    Tool.MOVE -> Icons.Rounded.OpenWith
    Tool.BRUSH -> Icons.Rounded.Brush
    Tool.ERASER -> Icons.Rounded.Backspace
    Tool.FILL -> Icons.Rounded.FormatColorFill
    Tool.PICKER -> Icons.Rounded.Colorize
    Tool.TEXT -> Icons.Rounded.TextFields
    Tool.SHAPE -> Icons.Rounded.Category
    Tool.CROP -> Icons.Rounded.Crop
}

private fun checkerPaint(): Paint {
    val bm = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bm)
    c.drawColor(0xFF23232D.toInt())
    val p = Paint()
    p.color = 0xFF2C2C38.toInt()
    c.drawRect(0f, 0f, 12f, 12f, p)
    c.drawRect(12f, 12f, 24f, 24f, p)
    val out = Paint()
    out.shader = BitmapShader(bm, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    return out
}

private suspend fun PointerInputScope.canvasGestures(vm: EditorViewModel) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tool = vm.tool
        val slop = viewConfiguration.touchSlop
        var multi = false
        var started = false
        var last = down.position
        do {
            val event = awaitPointerEvent()
            val pressedCount = event.changes.count { it.pressed }
            if (pressedCount >= 2) {
                if (!multi) {
                    multi = true
                    if (started) vm.gestureCancel(tool)
                }
                vm.panZoom(event.calculateCentroid(), event.calculatePan(), event.calculateZoom())
                event.changes.forEach { it.consume() }
            } else if (!multi) {
                val c = event.changes.first()
                val moved = (c.position - down.position).getDistance() > slop
                if (!started && (moved || !c.pressed)) {
                    started = true
                    vm.gestureStart(tool, down.position)
                    last = down.position
                }
                if (started) {
                    vm.gestureMove(tool, c.position, c.position - last)
                    last = c.position
                }
                c.consume()
            }
        } while (event.changes.any { it.pressed })
        if (!multi) {
            if (!started) vm.gestureStart(tool, down.position)
            vm.gestureEnd(tool, last)
        }
    }
}

@Composable
private fun CanvasView(vm: EditorViewModel) {
    val checker = remember { checkerPaint() }
    val selPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0xFF8B7CFF.toInt()
        }
    }
    val framePaint = remember {
        Paint().apply {
            style = Paint.Style.STROKE
            color = 0x33FFFFFF
        }
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .onSizeChanged { vm.viewSize = it }
            .pointerInput(Unit) { canvasGestures(vm) }
    ) {
        val d = vm.doc ?: return@Canvas
        val tick = vm.rev
        val s = vm.viewScale
        val o = vm.viewOffset
        val w = d.width.toFloat()
        val h = d.height.toFloat()
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.clipRect(o.x, o.y, o.x + w * s, o.y + h * s)
            nc.drawPaint(checker)
            nc.restore()

            nc.save()
            nc.translate(o.x, o.y)
            nc.scale(s, s)
            val layerCount = nc.saveLayer(0f, 0f, w, h, null)
            Compositor.drawLayers(nc, d.layers)
            nc.restoreToCount(layerCount)

            framePaint.strokeWidth = 1f / s
            nc.drawRect(0f, 0f, w, h, framePaint)

            val sl = d.layers.getOrNull(vm.selected)
            val bm = sl?.bitmap
            if (vm.tool == Tool.MOVE && sl != null && bm != null && tick >= 0) {
                selPaint.strokeWidth = 1.5f / s
                selPaint.pathEffect = DashPathEffect(floatArrayOf(8f / s, 6f / s), 0f)
                nc.drawRect(sl.x.toFloat(), sl.y.toFloat(), (sl.x + bm.width).toFloat(), (sl.y + bm.height).toFloat(), selPaint)
            }
            vm.drawOverlays(nc)
            nc.restore()
        }
    }
}

@Composable
private fun TopIcon(icon: ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, desc, tint = if (enabled) TextHi else TextLo.copy(alpha = 0.4f))
    }
}

@Composable
private fun OptionsBar(vm: EditorViewModel, onPickColor: () -> Unit) {
    val tool = vm.tool
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Panel.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            when (tool) {
                Tool.BRUSH, Tool.ERASER -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tool == Tool.BRUSH) {
                            ColorDot(vm.color, onPickColor)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            LabeledSlider("اندازه", vm.brushSize, 1f..300f, "${vm.brushSize.toInt()}", { vm.brushSize = it })
                            LabeledSlider("شفافیت", vm.brushOpacity, 0.05f..1f, "${(vm.brushOpacity * 100).toInt()}٪", { vm.brushOpacity = it })
                            LabeledSlider("نرمی", vm.brushSoftness, 0f..1f, "${(vm.brushSoftness * 100).toInt()}٪", { vm.brushSoftness = it })
                        }
                    }
                }
                Tool.FILL -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(vm.color, onPickColor)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            LabeledSlider("تلورانس", vm.tolerance, 0f..128f, "${vm.tolerance.toInt()}", { vm.tolerance = it })
                            Text("روی ناحیه‌ای که می‌خوای رنگ بشه ضربه بزن", color = TextLo, fontSize = 11.sp)
                        }
                    }
                }
                Tool.PICKER -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(vm.color, onPickColor)
                    Spacer(Modifier.width(12.dp))
                    Text("انگشتت رو روی تصویر بکش تا رنگ برداشته بشه", color = TextLo, fontSize = 13.sp)
                }
                Tool.TEXT -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(vm.color, onPickColor)
                    Spacer(Modifier.width(12.dp))
                    Text("روی بوم ضربه بزن تا متن اضافه بشه", color = TextLo, fontSize = 13.sp)
                }
                Tool.SHAPE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(vm.color, onPickColor)
                        Spacer(Modifier.width(12.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip("مستطیل", vm.shapeKind == ShapeKind.RECT) { vm.shapeKind = ShapeKind.RECT }
                            Chip("بیضی", vm.shapeKind == ShapeKind.ELLIPSE) { vm.shapeKind = ShapeKind.ELLIPSE }
                            Chip("خط", vm.shapeKind == ShapeKind.LINE) { vm.shapeKind = ShapeKind.LINE }
                            Chip(if (vm.shapeFilled) "توپر" else "توخالی", vm.shapeFilled) { vm.shapeFilled = !vm.shapeFilled }
                        }
                    }
                    LabeledSlider("ضخامت", vm.brushSize, 1f..120f, "${vm.brushSize.toInt()}", { vm.brushSize = it })
                }
                Tool.MOVE -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = vm.autoSelect, onCheckedChange = { vm.autoSelect = it })
                    Spacer(Modifier.width(10.dp))
                    Text("انتخاب خودکار لایه با لمس", color = TextHi, fontSize = 13.sp)
                }
                Tool.CROP -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (vm.cropRect == null) "ناحیه‌ی برش رو روی بوم بکش" else "ناحیه انتخاب شد",
                        color = TextLo, fontSize = 13.sp, modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.cancelCrop() }) { Icon(Icons.Rounded.Close, "لغو", tint = TextHi) }
                    Button(
                        onClick = { vm.applyCrop() },
                        enabled = vm.cropRect != null,
                        colors = ButtonDefaults.buttonColors(containerColor = Violet, contentColor = Ink)
                    ) {
                        Icon(Icons.Rounded.Check, null)
                        Spacer(Modifier.width(4.dp))
                        Text("برش")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolBar(vm: EditorViewModel) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Panel.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, Line)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            ToolItem(Icons.Rounded.Layers, "لایه‌ها", vm.showLayers) {
                vm.showAdjust = false
                vm.showLayers = true
            }
            ToolItem(Icons.Rounded.Tune, "تنظیمات", vm.showAdjust) {
                vm.showLayers = false
                vm.showAdjust = true
            }
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .width(1.dp)
                    .height(48.dp)
                    .align(Alignment.CenterVertically)
                    .background(Line)
            )
            Tool.values().forEach { t ->
                ToolItem(toolIcon(t), t.label, vm.tool == t && !vm.showLayers && !vm.showAdjust) { vm.selectTool(t) }
            }
        }
    }
}

@Composable
fun EditorScreen(vm: EditorViewModel, actions: EditorActions) {
    val d = vm.doc ?: return
    var showColor by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showExit by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val topPx = with(density) { 120.dp.toPx() }
    val bottomPx = with(density) { 300.dp.toPx() }

    LaunchedEffect(vm.docSerial, vm.viewSize) { vm.fit(topPx, bottomPx) }

    BackHandler {
        when {
            vm.showLayers -> vm.showLayers = false
            vm.showAdjust -> vm.showAdjust = false
            else -> showExit = true
        }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        CanvasView(vm)

        // نوار بالا
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Ink, Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopIcon(Icons.Rounded.Home, "خانه") { showExit = true }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(d.name, color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${d.width}×${d.height}  •  ${(vm.viewScale * 100).toInt()}٪", color = TextLo, fontSize = 11.sp)
            }
            TopIcon(Icons.Rounded.Undo, "برگرداندن", vm.canUndo) { vm.undo() }
            TopIcon(Icons.Rounded.Redo, "تکرار", vm.canRedo) { vm.redo() }
            TopIcon(Icons.Rounded.FitScreen, "اندازه‌ی صفحه") { vm.fit(topPx, bottomPx) }
            Box {
                TopIcon(Icons.Rounded.MoreVert, "منو") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Panel2)) {
                    DropdownMenuItem(text = { Text("ذخیره به صورت PSD (لایه‌دار)", color = TextHi) }, onClick = { menu = false; actions.export(ExportFormat.PSD) })
                    DropdownMenuItem(text = { Text("خروجی PNG", color = TextHi) }, onClick = { menu = false; actions.export(ExportFormat.PNG) })
                    DropdownMenuItem(text = { Text("خروجی JPG", color = TextHi) }, onClick = { menu = false; actions.export(ExportFormat.JPG) })
                    DropdownMenuItem(text = { Text("افزودن تصویر به عنوان لایه", color = TextHi) }, onClick = { menu = false; actions.addImage() })
                    DropdownMenuItem(text = { Text("باز کردن فایل دیگر", color = TextHi) }, onClick = { menu = false; actions.openOther() })
                }
            }
        }

        // نوار پایین
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OptionsBar(vm) { showColor = true }
            ToolBar(vm)
        }

        AnimatedVisibility(
            visible = vm.showLayers,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            LayersPanel(vm, { vm.showLayers = false }, actions.addImage) { showRename = true }
        }
        AnimatedVisibility(
            visible = vm.showAdjust,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            AdjustPanel(vm) { vm.showAdjust = false }
        }
    }

    if (showColor) {
        ColorDialog(vm.color, { showColor = false }) {
            vm.color = it
            showColor = false
        }
    }
    if (vm.textAnchor != null) {
        TextDialog(onDismiss = { vm.textAnchor = null }) { text, size, bold -> vm.addText(text, size, bold) }
    }
    if (showRename) {
        RenameDialog(vm.selectedLayer()?.name ?: "", { showRename = false }) {
            vm.rename(it)
            showRename = false
        }
    }
    if (showExit) {
        ConfirmDialog(
            "بستن پروژه؟",
            "تغییراتی که ذخیره نکردی از بین می‌ره. اول از منو (⋮) خروجی بگیر.",
            "بستن",
            { showExit = false }
        ) {
            showExit = false
            vm.closeDoc()
        }
    }
}
