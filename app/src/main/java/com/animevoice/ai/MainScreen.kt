package com.animevoice.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.log2

// ------------------------------------------------------------------ formatting helpers

private fun formatBytes(bytes: Long): String =
    if (bytes >= 1_000_000_000L) "%.2f GB".format(Locale.US, bytes / 1_000_000_000.0)
    else "%.0f MB".format(Locale.US, bytes / 1_000_000.0)

private fun formatClock(seconds: Float): String {
    val s = seconds.toInt().coerceAtLeast(0)
    return "%d:%02d".format(Locale.US, s / 60, s % 60)
}

// ------------------------------------------------------------------ screen

@Composable
fun MainScreen(vm: MainViewModel, onExport: () -> Unit) {
    val modelState by vm.modelState.collectAsStateWithLifecycle()
    val engine by vm.engineStatus.collectAsStateWithLifecycle()
    val gen by vm.genState.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val playerState by vm.player.state.collectAsStateWithLifecycle()
    val progress by vm.player.progress.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.events.collect { message -> snackbar.showSnackbar(message, duration = SnackbarDuration.Short) }
    }

    var confirmMetered by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmMetered) {
        AlertDialog(
            onDismissRequest = { confirmMetered = false },
            containerColor = AV.CardRaised,
            title = { Text("Download on mobile data?") },
            text = { Text("The voice model is a large download (the model file alone is about 310 MB). A Wi-Fi connection is recommended. You only need to do this once.") },
            confirmButton = {
                TextButton(onClick = { confirmMetered = false; vm.startDownload() }) { Text("Download anyway") }
            },
            dismissButton = { TextButton(onClick = { confirmMetered = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = AV.CardRaised,
            title = { Text("Remove voice model?") },
            text = { Text("This frees storage, but you will need to download the model again before generating voices.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteModel() }) { Text("Remove", color = AV.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        containerColor = AV.Ink,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val r = size.width * 0.95f
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0x447D7AFF), Color.Transparent),
                            center = Offset(size.width * 0.9f, 0f), radius = r,
                        ),
                        radius = r, center = Offset(size.width * 0.9f, 0f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0x33FF6FA5), Color.Transparent),
                            center = Offset(0f, size.height * 0.45f), radius = r,
                        ),
                        radius = r, center = Offset(0f, size.height * 0.45f),
                    )
                }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding(),
                contentPadding = PaddingValues(
                    start = 20.dp, end = 20.dp,
                    top = pad.calculateTopPadding() + 16.dp,
                    bottom = pad.calculateBottomPadding() + 40.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item {
                    Column {
                        Text("AnimeVoice", color = AV.Label, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                        Text("AI voice studio · runs fully offline", color = AV.LabelSecondary, fontSize = 15.sp)
                    }
                }

                item {
                    ModelCard(
                        modelState = modelState,
                        engine = engine,
                        onDownload = { if (vm.isMetered()) confirmMetered = true else vm.startDownload() },
                        onCancel = vm::cancelDownload,
                        onRetryEngine = vm::retryEngine,
                        onRemove = { confirmDelete = true },
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionLabel("VOICES")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(VoicePreset.presets, key = { it.id }) { preset ->
                                PresetCard(preset, preset.id == vm.selected.id) { vm.selectPreset(preset) }
                            }
                        }
                    }
                }

                item {
                    IosCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("SCRIPT", Modifier.weight(1f))
                            Text(
                                "${vm.text.length}/${MainViewModel.MAX_CHARS}",
                                color = AV.LabelSecondary, fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextField(
                            value = vm.text,
                            onValueChange = vm::onTextChange,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            minLines = 3,
                            maxLines = 8,
                            placeholder = { Text("Type the dialogue you want to hear…", color = AV.LabelSecondary) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = AV.CardRaised,
                                unfocusedContainerColor = AV.CardRaised,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                cursorColor = AV.Accent,
                                focusedTextColor = AV.Label,
                                unfocusedTextColor = AV.Label,
                            ),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.onTextChange(vm.selected.sampleLine) }) {
                                Text("Use sample line", color = AV.Accent)
                            }
                        }
                    }
                }

                item {
                    IosCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("TUNE", Modifier.weight(1f))
                            TextButton(onClick = vm::resetTuning) { Text("Reset", color = AV.Accent) }
                        }
                        TuneRow("Speed", "%.2f×".format(Locale.US, vm.speed))
                        Slider(
                            value = vm.speed,
                            onValueChange = vm::onSpeedChange,
                            valueRange = MainViewModel.SPEED_MIN..MainViewModel.SPEED_MAX,
                            colors = sliderColors(),
                        )
                        TuneRow("Pitch", "%+.1f st".format(Locale.US, 12f * log2(vm.pitch)))
                        Slider(
                            value = vm.pitch,
                            onValueChange = vm::onPitchChange,
                            valueRange = MainViewModel.PITCH_MIN..MainViewModel.PITCH_MAX,
                            colors = sliderColors(),
                        )
                    }
                }

                item {
                    val ready = engine is EngineStatus.Ready
                    val running = gen as? GenState.Running
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (running != null) {
                            GradientButton(
                                label = "Generating… %.1f s of audio".format(Locale.US, running.seconds),
                                enabled = false, loading = true, onClick = {},
                            )
                            TextButton(onClick = vm::cancelGeneration, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("Cancel", color = AV.Red)
                            }
                        } else {
                            GradientButton(label = "Generate voice", enabled = ready, onClick = vm::generate)
                            if (!ready) {
                                Text(
                                    when {
                                        engine is EngineStatus.Loading -> "Loading the voice engine…"
                                        modelState is ModelState.Ready -> "The voice engine isn't ready yet."
                                        else -> "Download the voice model above to start generating."
                                    },
                                    color = AV.LabelSecondary, fontSize = 13.sp,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                )
                            }
                        }
                    }
                }

                clip?.let { c ->
                    item {
                        PlayerCard(
                            clip = c,
                            state = playerState,
                            progress = progress,
                            onToggle = vm::togglePlayback,
                            onStop = vm::stopPlayback,
                            onExport = onExport,
                        )
                    }
                }

                item {
                    Text(
                        "Voices are original archetypes generated by the Kokoro AI model — not recordings or copies of any real character or actor.",
                        color = AV.LabelSecondary, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ pieces

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, color = AV.LabelSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = modifier)
}

@Composable
private fun IosCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(AV.Card)
            .border(1.dp, AV.Separator.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) { content() }
}

@Composable
private fun TuneRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = AV.Label, fontSize = 16.sp)
        Text(value, color = AV.LabelSecondary, fontSize = 16.sp)
    }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = AV.Accent,
    inactiveTrackColor = AV.Separator,
)

@Composable
private fun GradientButton(label: String, enabled: Boolean, onClick: () -> Unit, loading: Boolean = false) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(AV.Accent, AV.AccentPink)), alpha = if (enabled || loading) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.5.dp)
            Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PresetCard(preset: VoicePreset, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val base = Modifier
        .width(156.dp)
        .height(176.dp)
        .clip(shape)
        .background(
            if (selected) Brush.verticalGradient(listOf(Color(preset.accentTop), Color(preset.accentBottom)))
            else SolidColor(AV.Card)
        )
    val bordered = if (selected) base else base.border(1.dp, AV.Separator.copy(alpha = 0.6f), shape)
    Box(bordered.clickable(onClick = onClick).padding(14.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(preset.emoji, fontSize = 36.sp)
            Column {
                Text(preset.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(preset.archetype, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(preset.description, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) {
            Box(
                Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center,
            ) { Text("✓", color = Color(preset.accentBottom), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ModelCard(
    modelState: ModelState,
    engine: EngineStatus,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetryEngine: () -> Unit,
    onRemove: () -> Unit,
) {
    IosCard {
        when (modelState) {
            is ModelState.NotInstalled -> {
                Text("Voice model required", color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Download the Kokoro AI voice model once (the model file alone is about 310 MB). After that, voices are generated entirely on your phone with no internet.",
                    color = AV.LabelSecondary, fontSize = 14.sp,
                )
                Spacer(Modifier.height(14.dp))
                GradientButton("Download voice model", enabled = true, onClick = onDownload)
            }

            is ModelState.Downloading -> {
                Text("Downloading voice model…", color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                if (modelState.total > 0) {
                    LinearProgressIndicator(
                        progress = { (modelState.bytes.toFloat() / modelState.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = AV.Accent, trackColor = AV.Separator,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = AV.Accent, trackColor = AV.Separator,
                    )
                }
                Spacer(Modifier.height(8.dp))
                val speed = if (modelState.bytesPerSecond > 0) " · %.1f MB/s".format(Locale.US, modelState.bytesPerSecond / 1_000_000.0) else ""
                val sizeText = if (modelState.total > 0) {
                    "${formatBytes(modelState.bytes)} of ${formatBytes(modelState.total)}" +
                        " (${(modelState.bytes * 100 / modelState.total).toInt()}%)"
                } else formatBytes(modelState.bytes)
                Text(sizeText + speed, color = AV.LabelSecondary, fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text("Pause", color = AV.Accent) }
                }
                Text("Pausing keeps what's downloaded; tapping Download again resumes.", color = AV.LabelSecondary, fontSize = 12.sp)
            }

            is ModelState.Extracting -> {
                Text("Unpacking voice model…", color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { modelState.progress },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = AV.Accent, trackColor = AV.Separator,
                )
                Spacer(Modifier.height(8.dp))
                Text("${(modelState.progress * 100).toInt()}% · this can take a minute", color = AV.LabelSecondary, fontSize = 13.sp)
            }

            is ModelState.Failed -> {
                Text("Couldn't set up the voice model", color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(modelState.message, color = AV.LabelSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                GradientButton("Retry", enabled = true, onClick = onDownload)
            }

            is ModelState.Ready -> when (engine) {
                is EngineStatus.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(AV.Green))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Voice engine ready", color = AV.Label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Kokoro · works offline", color = AV.LabelSecondary, fontSize = 13.sp)
                    }
                    TextButton(onClick = onRemove) { Text("Remove", color = AV.LabelSecondary) }
                }

                is EngineStatus.Failed -> {
                    Text("Voice engine couldn't start", color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(engine.message, color = AV.LabelSecondary, fontSize = 14.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onRemove) { Text("Remove model", color = AV.Red) }
                        TextButton(onClick = onRetryEngine) { Text("Retry", color = AV.Accent) }
                    }
                }

                is EngineStatus.Loading, is EngineStatus.Unloaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = AV.Accent, strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Loading voice engine…", color = AV.Label, fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun PlayerCard(
    clip: GeneratedClip,
    state: AudioPlayer.State,
    progress: Float,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onExport: () -> Unit,
) {
    IosCard {
        SectionLabel("LAST GENERATED")
        Spacer(Modifier.height(6.dp))
        Text(clip.voiceName, color = AV.Label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("“${clip.textPreview}”", color = AV.LabelSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = AV.Accent, trackColor = AV.Separator,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatClock(progress * clip.durationSeconds), color = AV.LabelSecondary, fontSize = 12.sp)
            Text(formatClock(clip.durationSeconds), color = AV.LabelSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(64.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(AV.Accent, AV.AccentPink)))
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                if (state == AudioPlayer.State.Playing) PauseGlyph(Color.White, 26.dp) else PlayGlyph(Color.White, 26.dp)
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(AV.CardRaised)
                    .clickable(enabled = state != AudioPlayer.State.Idle, onClick = onStop),
                contentAlignment = Alignment.Center,
            ) { StopGlyph(if (state != AudioPlayer.State.Idle) AV.Label else AV.LabelSecondary, 18.dp) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(AV.CardRaised)
                    .clickable(onClick = onExport).padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Export WAV", color = AV.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

// ------------------------------------------------------------------ glyphs (drawn, no icon library)

@Composable
private fun PlayGlyph(color: Color, dim: Dp) {
    Canvas(Modifier.size(dim)) {
        val path = Path().apply {
            moveTo(size.width * 0.18f, 0f)
            lineTo(size.width, size.height / 2f)
            lineTo(size.width * 0.18f, size.height)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
private fun PauseGlyph(color: Color, dim: Dp) {
    Canvas(Modifier.size(dim)) {
        val w = size.width * 0.3f
        drawRoundRect(color, Offset(size.width * 0.1f, 0f), Size(w, size.height), CornerRadius(3f, 3f))
        drawRoundRect(color, Offset(size.width * 0.6f, 0f), Size(w, size.height), CornerRadius(3f, 3f))
    }
}

@Composable
private fun StopGlyph(color: Color, dim: Dp) {
    Canvas(Modifier.size(dim)) {
        drawRoundRect(color, Offset.Zero, Size(size.width, size.height), CornerRadius(4f, 4f))
    }
}
