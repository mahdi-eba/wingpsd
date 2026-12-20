package com.wingart.psdeditor

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.wingart.psdeditor.editor.EditorViewModel
import com.wingart.psdeditor.editor.ExportFormat
import com.wingart.psdeditor.ui.EditorActions
import com.wingart.psdeditor.ui.EditorScreen
import com.wingart.psdeditor.ui.HomeScreen
import com.wingart.psdeditor.ui.Ink
import com.wingart.psdeditor.ui.Panel
import com.wingart.psdeditor.ui.TextHi
import com.wingart.psdeditor.ui.Violet
import com.wingart.psdeditor.ui.WingTheme

class MainActivity : ComponentActivity() {
    private val vm: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val openLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) vm.openUri(uri)
        }
        val addImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) vm.addImageLayer(uri)
        }
        val savePsd = registerForActivityResult(ActivityResultContracts.CreateDocument("image/vnd.adobe.photoshop")) { uri ->
            if (uri != null) vm.export(uri, ExportFormat.PSD)
        }
        val savePng = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            if (uri != null) vm.export(uri, ExportFormat.PNG)
        }
        val saveJpg = registerForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
            if (uri != null) vm.export(uri, ExportFormat.JPG)
        }

        if (savedInstanceState == null) handleIntent(intent)

        val actions = EditorActions(
            addImage = { addImageLauncher.launch(arrayOf("image/*")) },
            openOther = { openLauncher.launch(arrayOf("*/*")) },
            export = { f ->
                val base = vm.doc?.name ?: "wing-psd"
                when (f) {
                    ExportFormat.PSD -> savePsd.launch("$base.psd")
                    ExportFormat.PNG -> savePng.launch("$base.png")
                    ExportFormat.JPG -> saveJpg.launch("$base.jpg")
                }
            }
        )

        setContent {
            WingTheme {
                App(
                    vm = vm,
                    actions = actions,
                    onOpenPsd = { openLauncher.launch(arrayOf("*/*")) },
                    onOpenImage = { openLauncher.launch(arrayOf("image/*")) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val data = i?.data
        if (i?.action == Intent.ACTION_VIEW && data != null) vm.openUri(data)
    }
}

@Composable
private fun App(
    vm: EditorViewModel,
    actions: EditorActions,
    onOpenPsd: () -> Unit,
    onOpenImage: () -> Unit
) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toast) {
        val t = vm.toast
        if (t != null) {
            Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
            vm.toast = null
        }
    }
    Box(Modifier.fillMaxSize().background(Ink)) {
        if (vm.doc == null) {
            HomeScreen(onOpenPsd, onOpenImage) { w, h, c -> vm.newDocument(w, h, c) }
        } else {
            EditorScreen(vm, actions)
        }
        val busy = vm.busy
        if (busy != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.clip(RoundedCornerShape(24.dp)).background(Panel).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = Violet, modifier = Modifier.size(40.dp))
                    Text(busy, color = TextHi, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                }
            }
        }
    }
}
