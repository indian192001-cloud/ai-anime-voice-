package com.animevoice.ai

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            AnimeVoiceTheme {
                val modelState by viewModel.modelState.collectAsStateWithLifecycle()

                // Keep the screen awake while the large model downloads/unpacks.
                val busy = modelState is ModelState.Downloading || modelState is ModelState.Extracting
                DisposableEffect(busy) {
                    if (busy) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                }

                val exportLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("audio/x-wav")
                ) { uri -> if (uri != null) viewModel.exportWav(uri) }

                var report by remember { mutableStateOf(CrashReporter.consumeReport(this@MainActivity)) }
                val shownReport = report
                if (shownReport != null) {
                    val clipboard = LocalClipboardManager.current
                    AlertDialog(
                        onDismissRequest = { report = null },
                        containerColor = AV.CardRaised,
                        title = { Text("The app closed unexpectedly last time") },
                        text = {
                            Text(
                                shownReport,
                                fontSize = 11.sp,
                                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(shownReport)) }) { Text("Copy") }
                        },
                        dismissButton = { TextButton(onClick = { report = null }) { Text("Close") } },
                    )
                }

                MainScreen(
                    vm = viewModel,
                    onExport = { exportLauncher.launch(viewModel.suggestedFileName()) },
                )
            }
        }
    }
}
