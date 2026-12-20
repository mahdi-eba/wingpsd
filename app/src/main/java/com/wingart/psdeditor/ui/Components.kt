package com.wingart.psdeditor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** اسلایدر سبک و سفارشی (ارتفاع کم، مناسب پنل‌های فشرده). */
@Composable
fun FlatSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onDone: () -> Unit = {},
    trackBrush: Brush? = null
) {
    val density = LocalDensity.current
    val pad = with(density) { 12.dp.toPx() }
    var width by remember { mutableFloatStateOf(1f) }
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val span = range.endInclusive - range.start
    fun toValue(x: Float): Float {
        val f = ((x - pad) / (width - 2 * pad).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return range.start + f * span
    }
    val frac = if (span == 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)

    Box(
        modifier
            .height(30.dp)
            .onSizeChanged { width = it.width.toFloat() }
            .pointerInput(range) {
                detectTapGestures { o ->
                    change(toValue(o.x))
                    done()
                }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> change(toValue(o.x)) },
                    onDragEnd = { done() },
                    onDragCancel = { done() },
                    onHorizontalDrag = { c, _ ->
                        c.consume()
                        change(toValue(c.position.x))
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val th = 6.dp.toPx()
            val usable = size.width - 2 * pad
            val x = pad + usable * frac
            val corner = CornerRadius(th / 2f, th / 2f)
            if (trackBrush != null) {
                drawRoundRect(
                    brush = trackBrush,
                    topLeft = Offset(pad, cy - th / 2f),
                    size = Size(usable, th),
                    cornerRadius = corner
                )
            } else {
                drawRoundRect(
                    color = Line,
                    topLeft = Offset(pad, cy - th / 2f),
                    size = Size(usable, th),
                    cornerRadius = corner
                )
                drawRoundRect(
                    brush = AccentBrush,
                    topLeft = Offset(pad, cy - th / 2f),
                    size = Size((x - pad).coerceAtLeast(0.1f), th),
                    cornerRadius = corner
                )
            }
            drawCircle(Color.White, 10.dp.toPx(), Offset(x, cy))
            drawCircle(Violet, 6.dp.toPx(), Offset(x, cy))
        }
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextLo, fontSize = 12.sp, modifier = Modifier.width(54.dp), maxLines = 1)
        FlatSlider(value, onChange, Modifier.weight(1f), range, onDone)
        Text(
            display,
            color = TextHi,
            fontSize = 12.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
            maxLines = 1
        )
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) Violet.copy(alpha = 0.25f) else Panel2)
            .border(1.dp, if (selected) Violet else Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text, color = if (selected) TextHi else TextLo, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
fun ActionBtn(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) TextHi else TextLo.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp)
        )
        Text(label, fontSize = 11.sp, color = TextLo, maxLines = 1)
    }
}

@Composable
fun ToolItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .then(if (selected) Modifier.background(AccentBrush) else Modifier.background(Panel2)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Ink else TextHi,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            label,
            fontSize = 10.sp,
            color = if (selected) TextHi else TextLo,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

@Composable
fun ColorDot(color: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .border(2.dp, TextHi, CircleShape)
            .padding(3.dp)
            .clip(CircleShape)
            .background(Color(color))
            .clickable(onClick = onClick)
    )
}
