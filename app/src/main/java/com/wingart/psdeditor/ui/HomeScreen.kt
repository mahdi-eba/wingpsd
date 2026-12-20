package com.wingart.psdeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(onOpenPsd: () -> Unit, onOpenImage: () -> Unit, onNew: (Int, Int, Int?) -> Unit) {
    var showNew by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Ink)) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(Violet.copy(alpha = 0.38f), Color.Transparent), center = Offset(150f, 150f), radius = 950f)
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(Cyan.copy(alpha = 0.18f), Color.Transparent), center = Offset(950f, 2000f), radius = 1100f)
            )
        )
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Spacer(Modifier.height(28.dp))
                Box(
                    Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(AccentBrush),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Layers, null, tint = Ink, modifier = Modifier.size(32.dp)) }
                Spacer(Modifier.height(22.dp))
                Text("Wing PSD", color = TextHi, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text("فایل PSD رو باز کن، لایه‌ها رو ویرایش کن، همین‌جا روی گوشی.", color = TextLo, fontSize = 16.sp, lineHeight = 24.sp)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("لایه‌ها", "ماسک لایه", "حالت‌های ترکیب", "خروجی PSD لایه‌دار").forEach { Chip(it, false) {} }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(30.dp))
                        .background(AccentBrush)
                        .clickable(onClick = onOpenPsd)
                        .padding(22.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = Ink, modifier = Modifier.size(34.dp))
                        Column(Modifier.padding(horizontal = 14.dp)) {
                            Text("باز کردن فایل PSD", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("از حافظه‌ی گوشی یا فایل‌ها", color = Ink.copy(alpha = 0.7f), fontSize = 13.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SmallCard(Icons.Rounded.Create, "بوم جدید", Modifier.weight(1f)) { showNew = true }
                    SmallCard(Icons.Rounded.AddPhotoAlternate, "باز کردن تصویر", Modifier.weight(1f), onOpenImage)
                }
            }
        }
    }
    if (showNew) {
        NewDocDialog(onDismiss = { showNew = false }, onCreate = { w, h, c ->
            showNew = false
            onNew(w, h, c)
        })
    }
}

@Composable
private fun SmallCard(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .clip(shape)
            .background(Panel)
            .border(1.dp, Line, shape)
            .clickable(onClick = onClick)
            .padding(18.dp)
    ) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
