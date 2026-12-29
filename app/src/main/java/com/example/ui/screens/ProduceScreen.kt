package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AsmrMixSettings
import com.example.core.ProductionProgress
import com.example.core.ScenePlan
import com.example.core.SceneVisualStatus
import com.example.core.StoryProject
import com.example.core.UiState
import com.example.ui.components.CozyEmptyState
import com.example.ui.components.EditSceneDialog
import com.example.ui.components.ProductionProgressBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.formatDuration
import java.io.File

@Composable
fun ProduceScreen(
    projects: List<StoryProject>,
    selectedProject: StoryProject?,
    scenesState: UiState<List<ScenePlan>>,
    asmrMix: AsmrMixSettings,
    isPreviewingAsmr: Boolean,
    progress: ProductionProgress,
    onSelectProject: (String) -> Unit,
    onNewProject: () -> Unit,
    onAsmrMixChange: (AsmrMixSettings) -> Unit,
    onToggleAsmrPreview: (List<String>) -> Unit,
    onGenerateSingleScene: (StoryProject, ScenePlan) -> Unit,
    onGenerateAllPending: (StoryProject, List<ScenePlan>) -> Unit,
    onPreviewVoice: (String, String, String) -> Unit,
    onUpdateScene: (String, String, String, Long, String) -> Unit,
    onExportMp4: (StoryProject, List<ScenePlan>) -> Unit
) {
    var editingScene by remember { mutableStateOf<ScenePlan?>(null) }

    val scenes = (scenesState as? UiState.Success)?.data ?: emptyList()

    if (selectedProject == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (projects.isEmpty()) {
                CozyEmptyState(
                    icon = Icons.Outlined.MovieCreation,
                    title = "No project selected",
                    description = "Create a new story storyboard first, then paint scenes, mix ASMR audio, and assemble your MP4 video here.",
                    actionLabel = "Create Story",
                    onAction = onNewProject,
                    testTag = "produce_create_story_button"
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StudioSectionHeader("Choose a project to produce")
                    projects.take(6).forEach { proj ->
                        Card(
                            onClick = { onSelectProject(proj.id) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(proj.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${proj.sceneCount} scenes · ${formatDuration(proj.totalDurationSec)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ProductionProgressBanner(progress = progress)
        }

        // Project Selector Strip
        if (projects.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    projects.forEach { proj ->
                        FilterChip(
                            selected = proj.id == selectedProject.id,
                            onClick = { onSelectProject(proj.id) },
                            label = { Text(proj.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }

        // Project Overview Header
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = selectedProject.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (selectedProject.visualMood.isNotBlank()) {
                        Text(
                            text = selectedProject.visualMood,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusPill(
                            label = "${scenes.size} scenes",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        StatusPill(
                            label = "${selectedProject.characterCount} chars",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        StatusPill(
                            label = formatDuration(scenes.sumOf { it.durationSec }),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onGenerateAllPending(selectedProject, scenes) },
                            enabled = !progress.isActive && scenes.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("paint_all_scenes_button")
                        ) {
                            Icon(Icons.Outlined.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Paint All", maxLines = 1)
                        }
                        Button(
                            onClick = { onExportMp4(selectedProject, scenes) },
                            enabled = !progress.isActive && scenes.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("assemble_mp4_button")
                        ) {
                            Icon(Icons.Outlined.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Render MP4", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Live ASMR Soundscape Mixer Card
        item {
            AsmrMixerCard(
                mix = asmrMix,
                isPreviewing = isPreviewingAsmr,
                onMixChange = onAsmrMixChange,
                onTogglePreview = {
                    val cues = scenes.flatMap { it.asmrSounds }.distinct()
                    onToggleAsmrPreview(cues)
                }
            )
        }

        // Scene-by-Scene Breakdown Header
        item {
            StudioSectionHeader(
                title = "Scene Production",
                subtitle = "Paint, edit narration, or regenerate any single scene"
            )
        }

        when (scenesState) {
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Text(
                        text = scenesState.message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            is UiState.Success -> {
                items(scenesState.data, key = { it.id }) { scene ->
                    SceneProductionCard(
                        scene = scene,
                        busy = progress.isActive,
                        onPaint = { onGenerateSingleScene(selectedProject, scene) },
                        onPreviewVoice = {
                            val text = listOf(scene.narration, scene.dialogue)
                                .filter { it.isNotBlank() }.joinToString(" ")
                            onPreviewVoice(text, selectedProject.language, selectedProject.voiceProfile)
                        },
                        onEdit = { editingScene = scene }
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    editingScene?.let { scene ->
        EditSceneDialog(
            scene = scene,
            onDismiss = { editingScene = null },
            onSave = { nar, dur, dlg ->
                onUpdateScene(selectedProject.id, scene.id, nar, dur, dlg)
                editingScene = null
            }
        )
    }
}

@Composable
private fun AsmrMixerCard(
    mix: AsmrMixSettings,
    isPreviewing: Boolean,
    onMixChange: (AsmrMixSettings) -> Unit,
    onTogglePreview: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("ASMR Soundscape Mixer", style = MaterialTheme.typography.titleMedium)
                }
                Surface(
                    onClick = onTogglePreview,
                    shape = RoundedCornerShape(50.dp),
                    color = if (isPreviewing) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    modifier = Modifier.testTag("asmr_preview_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(if (isPreviewing) R.string.cd_stop_preview else R.string.cd_play_preview),
                            modifier = Modifier.size(16.dp),
                            tint = if (isPreviewing) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPreviewing) "Stop" else "Listen",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPreviewing) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
            MixerSliderRow("Rain & Drops", mix.rainVolume) { onMixChange(mix.copy(rainVolume = it)) }
            MixerSliderRow("Wind, River & Crickets", mix.natureVolume) { onMixChange(mix.copy(natureVolume = it)) }
            MixerSliderRow("Kettle & Hearth", mix.fireCookingVolume) { onMixChange(mix.copy(fireCookingVolume = it)) }
            MixerSliderRow("Soft Ambient Pad", mix.musicPadVolume) { onMixChange(mix.copy(musicPadVolume = it)) }
            MixerSliderRow("Voice Narration", mix.narrationVolume) { onMixChange(mix.copy(narrationVolume = it)) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Burn subtitles into MP4", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = mix.burnSubtitles,
                    onCheckedChange = { onMixChange(mix.copy(burnSubtitles = it)) }
                )
            }
        }
    }
}

@Composable
private fun MixerSliderRow(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(128.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${(value * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun SceneProductionCard(
    scene: ScenePlan,
    busy: Boolean,
    onPaint: () -> Unit,
    onPreviewVoice: () -> Unit,
    onEdit: () -> Unit
) {
    val visualStatus = SceneVisualStatus.fromWire(scene.visualStatus)
    val imageFile = remember(scene.localImagePath) {
        scene.localImagePath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }
    val (pillBg, pillFg) = when (visualStatus) {
        SceneVisualStatus.READY -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        SceneVisualStatus.GENERATING -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        SceneVisualStatus.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        SceneVisualStatus.PENDING -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scene_card_${scene.sceneNumber}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        label = "SC ${scene.sceneNumber}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingDot = false
                    )
                    StatusPill(label = visualStatus.label, containerColor = pillBg, contentColor = pillFg)
                }
                Text(
                    text = "${scene.durationSec}s · ${scene.cameraMovement}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (imageFile != null) {
                AsyncImage(
                    model = imageFile,
                    contentDescription = stringResource(R.string.cd_scene_artwork),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (visualStatus == SceneVisualStatus.GENERATING) "Painting scene..." else "No artwork yet — tap Paint Scene",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (scene.imageError.isNotBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = scene.imageError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Text(scene.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (scene.narration.isNotBlank()) {
                Text(
                    text = scene.narration,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (scene.asmrSounds.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    scene.asmrSounds.forEach { cue ->
                        StatusPill(
                            label = cue,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            leadingDot = false
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPaint,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("regenerate_scene_${scene.sceneNumber}")
                ) {
                    Icon(
                        imageVector = if (imageFile == null) Icons.Outlined.Brush else Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_regenerate_scene),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (imageFile == null) "Paint" else "Regenerate", maxLines = 1)
                }
                IconButton(onClick = onPreviewVoice) {
                    Icon(
                        imageVector = Icons.Outlined.RecordVoiceOver,
                        contentDescription = stringResource(R.string.cd_play_preview),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit scene narration",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
