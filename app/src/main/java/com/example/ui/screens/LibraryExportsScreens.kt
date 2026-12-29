package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AssetType
import com.example.core.ProductionProgress
import com.example.core.ReusableAsset
import com.example.core.StoryProject
import com.example.core.UiState
import com.example.ui.components.CozyEmptyState
import com.example.ui.components.ProductionProgressBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFileSize
import java.io.File

private data class StarterAssetShowcase(
    val resId: Int,
    val name: String,
    val category: String,
    val description: String,
    val cdResId: Int
)

private val STARTER_SHOWCASE = listOf(
    StarterAssetShowcase(
        resId = R.drawable.img_asset_kitchen_1798547228960,
        name = "Rainy Wooden Kitchen",
        category = "Interior · Original",
        description = "Steaming teapot, glowing hearth & rain-streaked garden window.",
        cdResId = R.string.cd_asset_kitchen
    ),
    StarterAssetShowcase(
        resId = R.drawable.img_asset_character_1798547229568,
        name = "Hana — Storyteller",
        category = "Character · Original",
        description = "Soft matcha knit cardigan, calm expression & warm studio rim light.",
        cdResId = R.string.cd_asset_character
    ),
    StarterAssetShowcase(
        resId = R.drawable.img_hero_studio_1798547228094,
        name = "Countryside Rain Cottage",
        category = "Countryside · Original",
        description = "Twilight rice terraces, paper lantern porch & wet stone path.",
        cdResId = R.string.cd_hero_banner
    ),
    StarterAssetShowcase(
        resId = R.drawable.img_auth_banner_1798547228693,
        name = "Golden Hour Village River",
        category = "Countryside · Original",
        description = "Bamboo footbridge, wooden boat, pink lotus & warm dusk clouds.",
        cdResId = R.string.cd_auth_banner
    )
)

@Composable
fun LibraryScreen(
    assetsState: UiState<List<ReusableAsset>>,
    progress: ProductionProgress,
    onGenerateAssetRef: (ReusableAsset) -> Unit,
    onToggleReusable: (ReusableAsset) -> Unit,
    onDeleteAsset: (ReusableAsset) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<AssetType?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ProductionProgressBanner(progress = progress) }
        item {
            StudioSectionHeader(
                title = "Reusable Asset Library",
                subtitle = "Consistent characters, villages, interiors & nature props"
            )
        }
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search characters, villages, interiors...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedType == null,
                    onClick = { selectedType = null },
                    label = { Text("All") }
                )
                AssetType.entries.forEach { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = type },
                        label = { Text(type.label) }
                    )
                }
            }
        }

        // Bundled Original Studio Showcase
        if (searchQuery.isBlank() && selectedType == null) {
            item {
                Text(
                    text = "BUNDLED ORIGINAL ART",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(STARTER_SHOWCASE) { starter ->
                val preview = if (LocalInspectionMode.current) painterResource(starter.resId) else null
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = starter.resId,
                            contentDescription = stringResource(starter.cdResId),
                            placeholder = preview,
                            error = preview,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(starter.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                starter.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                starter.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "YOUR PROJECT ASSETS",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (assetsState) {
            is UiState.Loading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> item {
                Text(assetsState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val filtered = assetsState.data.filter { asset ->
                    val matchesType = selectedType == null || asset.assetType == selectedType?.wireValue
                    val q = searchQuery.trim()
                    val matchesQuery = q.isEmpty() ||
                        asset.name.contains(q, ignoreCase = true) ||
                        asset.category.contains(q, ignoreCase = true) ||
                        asset.summary.contains(q, ignoreCase = true)
                    matchesType && matchesQuery
                }
                if (filtered.isEmpty()) {
                    item {
                        CozyEmptyState(
                            icon = Icons.Outlined.Collections,
                            title = "No saved project assets yet",
                            description = "Analyze a story in the Create tab and Kaze Studio will automatically catalog characters, villages, and props here for reuse."
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { asset ->
                        UserAssetCard(
                            asset = asset,
                            busy = progress.isActive,
                            onGenerateRef = { onGenerateAssetRef(asset) },
                            onToggleReusable = { onToggleReusable(asset) },
                            onDelete = { onDeleteAsset(asset) }
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun UserAssetCard(
    asset: ReusableAsset,
    busy: Boolean,
    onGenerateRef: () -> Unit,
    onToggleReusable: () -> Unit,
    onDelete: () -> Unit
) {
    val file = remember(asset.localImagePath) {
        asset.localImagePath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    label = "${asset.assetType} · ${asset.category}",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete asset",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (file != null) {
                AsyncImage(
                    model = file,
                    contentDescription = asset.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Text(asset.name, style = MaterialTheme.typography.titleMedium)
            if (asset.summary.isNotBlank()) {
                Text(asset.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = "License: ${asset.licenseInfo} · Source: ${asset.sourceLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = asset.reusableFlag, onCheckedChange = { onToggleReusable() })
                    Spacer(Modifier.width(6.dp))
                    Text("Auto-reuse", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onGenerateRef, enabled = !busy) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (file == null) "Generate Ref" else "Regenerate")
                }
            }
        }
    }
}

@Composable
fun ExportsScreen(
    projects: List<StoryProject>,
    savedLocations: Map<String, String>,
    onDownloadMp4: (StoryProject) -> Unit,
    onSaveMp4ToUri: (StoryProject, Uri) -> Unit,
    onOpenMp4: (StoryProject) -> Unit,
    onDownloadSrt: (StoryProject) -> Unit,
    onShareFile: (String, String, String) -> Unit,
    onOpenProject: (String) -> Unit
) {
    val context = LocalContext.current
    var pendingSaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val legacyWritePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingSaveAction?.invoke()
        }
        pendingSaveAction = null
    }

    fun runWithStorageCheck(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            action()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) action() else {
                pendingSaveAction = action
                legacyWritePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    val exportedProjects = remember(projects) {
        projects.filter {
            val mp4Ok = it.exportedVideoPath.isNotBlank() && File(it.exportedVideoPath).exists()
            val srtOk = it.exportedSrtPath.isNotBlank() && File(it.exportedSrtPath).exists()
            mp4Ok || srtOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            StudioSectionHeader(
                title = "Direct Downloads & Exports",
                subtitle = "Save MP4 directly to Gallery & Downloads, or pick any folder"
            )
        }

        if (exportedProjects.isEmpty()) {
            item {
                CozyEmptyState(
                    icon = Icons.Outlined.VideoLibrary,
                    title = "No rendered MP4 exports yet",
                    description = "Open any project in the Produce tab and tap Render MP4 to assemble a downloadable H.264/AAC video with layered ASMR audio and SRT subtitles."
                )
            }
        } else {
            items(exportedProjects, key = { it.id }) { project ->
                ExportVideoCard(
                    project = project,
                    savedNote = savedLocations[project.id],
                    onDownloadMp4 = { runWithStorageCheck { onDownloadMp4(project) } },
                    onSaveMp4ToUri = { uri -> onSaveMp4ToUri(project, uri) },
                    onOpenMp4 = { onOpenMp4(project) },
                    onDownloadSrt = { runWithStorageCheck { onDownloadSrt(project) } },
                    onShareMp4 = {
                        onShareFile(project.exportedVideoPath, "video/mp4", "Share ${project.title}")
                    },
                    onOpenProject = { onOpenProject(project.id) }
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ExportVideoCard(
    project: StoryProject,
    savedNote: String?,
    onDownloadMp4: () -> Unit,
    onSaveMp4ToUri: (Uri) -> Unit,
    onOpenMp4: () -> Unit,
    onDownloadSrt: () -> Unit,
    onShareMp4: () -> Unit,
    onOpenProject: () -> Unit
) {
    val mp4File = remember(project.exportedVideoPath) {
        project.exportedVideoPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }
    val srtFile = remember(project.exportedSrtPath) {
        project.exportedSrtPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri: Uri? ->
        if (uri != null) onSaveMp4ToUri(uri)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusPill(
                    label = savedNote?.let { "SAVED" } ?: "MP4 READY",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            if (!savedNote.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = savedNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (mp4File != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(Uri.fromFile(mp4File))
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    seekTo(1)
                                }
                                setOnErrorListener { _, _, _ -> true }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = formatFileSize(mp4File.length()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = formatDuration(project.totalDurationSec),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "H.264 / AAC",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary Direct Download Button (Downloads + Gallery)
            Button(
                onClick = onDownloadMp4,
                enabled = mp4File != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("download_mp4_${project.id}")
            ) {
                Icon(
                    Icons.Outlined.Download,
                    contentDescription = stringResource(R.string.cd_download_mp4),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Save MP4 to Gallery & Downloads")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { saveAsLauncher.launch(mp4File?.name ?: "kaze_story.mp4") },
                    enabled = mp4File != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_as_mp4_${project.id}")
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save As")
                }
                OutlinedButton(
                    onClick = onOpenMp4,
                    enabled = mp4File != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_mp4_${project.id}")
                ) {
                    Icon(Icons.Outlined.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDownloadSrt,
                    enabled = srtFile != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("download_srt_${project.id}")
                ) {
                    Icon(
                        Icons.Outlined.Subtitles,
                        contentDescription = stringResource(R.string.cd_download_srt),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Save SRT")
                }
                OutlinedButton(
                    onClick = onShareMp4,
                    enabled = mp4File != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("share_mp4_${project.id}")
                ) {
                    Icon(
                        Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.cd_share_export),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
            OutlinedButton(onClick = onOpenProject, modifier = Modifier.fillMaxWidth()) {
                Text("Back to Scenes")
            }
        }
    }
}
