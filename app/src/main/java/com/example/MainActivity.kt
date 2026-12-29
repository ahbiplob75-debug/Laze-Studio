package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.UiState
import com.example.core.configureAppCheck
import com.example.data.StudioRepository
import com.example.data.authStateFlow
import com.example.data.signOut
import com.example.engine.AsmrAudioEngine
import com.example.engine.NarrationEngine
import com.example.engine.StoryAiEngine
import com.example.engine.VideoExportEngine
import com.example.ui.StudioTab
import com.example.ui.StudioViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CreateStoryScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExportsScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ProduceScreen
import com.example.ui.theme.KazeStudioTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            KazeStudioTheme(darkTheme = true) {
                KazeStudioRoot()
            }
        }
    }
}

private data class NavItem(
    val tab: StudioTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_ITEMS = listOf(
    NavItem(StudioTab.STUDIO, R.string.nav_studio, Icons.Filled.Home, Icons.Outlined.Home),
    NavItem(StudioTab.CREATE, R.string.nav_create, Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline),
    NavItem(StudioTab.PRODUCE, R.string.nav_produce, Icons.Filled.MovieCreation, Icons.Outlined.MovieCreation),
    NavItem(StudioTab.LIBRARY, R.string.nav_library, Icons.Filled.Collections, Icons.Outlined.Collections),
    NavItem(StudioTab.EXPORTS, R.string.nav_exports, Icons.Filled.Download, Icons.Outlined.Download)
)

@Composable
private fun KazeStudioRoot() {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val viewModel: StudioViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val db = FirebaseFirestore.getInstance(
                            app.getString(R.string.firestore_database_id)
                        )
                        val asmr = AsmrAudioEngine(app)
                        val narration = NarrationEngine(app)
                        StudioViewModel(
                            repository = StudioRepository(db),
                            aiEngine = StoryAiEngine(app),
                            asmrEngine = asmr,
                            narrationEngine = narration,
                            exportEngine = VideoExportEngine(app, asmr, narration),
                            currentUserId = user.uid
                        )
                    }
                }
            )
            StudioShell(
                viewModel = viewModel,
                userEmail = user.email.orEmpty().ifBlank { user.displayName.orEmpty() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudioShell(
    viewModel: StudioViewModel,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val scenesState by viewModel.scenesState.collectAsStateWithLifecycle()
    val assetsState by viewModel.assetsState.collectAsStateWithLifecycle()
    val todayQuota by viewModel.todayQuota.collectAsStateWithLifecycle()
    val asmrMix by viewModel.asmrMix.collectAsStateWithLifecycle()
    val isPreviewingAsmr by viewModel.isPreviewingAsmr.collectAsStateWithLifecycle()
    val progress by viewModel.productionProgress.collectAsStateWithLifecycle()
    val savedLocations by viewModel.savedLocations.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    val draftScript by viewModel.draftScript.collectAsStateWithLifecycle()
    val draftLanguage by viewModel.draftLanguage.collectAsStateWithLifecycle()
    val draftDuration by viewModel.draftDurationMinutes.collectAsStateWithLifecycle()
    val draftAspect by viewModel.draftAspectRatio.collectAsStateWithLifecycle()
    val draftVoice by viewModel.draftVoiceProfile.collectAsStateWithLifecycle()

    val projects = (projectsState as? UiState.Success)?.data ?: emptyList()
    val selectedProject = remember(projects, selectedProjectId) {
        projects.firstOrNull { it.id == selectedProjectId } ?: projects.firstOrNull()
    }
    val assetCount = (assetsState as? UiState.Success)?.data?.size ?: 0

    val snackbarHostState = remember { SnackbarHostState() }
    var showAccountMenu by remember { mutableStateOf(false) }

    LaunchedEffect(toast) {
        val current = toast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(current.message)
        viewModel.clearToast()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ),
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    actions = {
                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier.testTag("account_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccountCircle,
                                    contentDescription = stringResource(R.string.cd_account_menu),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                if (userEmail.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(userEmail, style = MaterialTheme.typography.bodySmall) },
                                        onClick = { showAccountMenu = false },
                                        enabled = false
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sign_out)) },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        signOut(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }
                )
            },
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val isSelected = selectedTab == item.tab
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        NAV_ITEMS.forEach { item ->
                            val isSelected = selectedTab == item.tab
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        when (selectedTab) {
                            StudioTab.STUDIO -> DashboardScreen(
                                projectsState = projectsState,
                                todayQuota = todayQuota,
                                assetCount = assetCount,
                                onNewProject = { viewModel.selectTab(StudioTab.CREATE) },
                                onOpenProject = viewModel::openProject,
                                onOpenExports = { viewModel.selectTab(StudioTab.EXPORTS) },
                                onDeleteProject = viewModel::deleteProject
                            )

                            StudioTab.CREATE -> CreateStoryScreen(
                                script = draftScript,
                                languageCode = draftLanguage,
                                durationMinutes = draftDuration,
                                aspectRatio = draftAspect,
                                voiceProfile = draftVoice,
                                todayQuota = todayQuota,
                                progress = progress,
                                onScriptChange = viewModel::updateDraftScript,
                                onLanguageChange = viewModel::updateDraftLanguage,
                                onDurationChange = viewModel::updateDraftDuration,
                                onAspectRatioChange = viewModel::updateDraftAspectRatio,
                                onVoiceProfileChange = viewModel::updateDraftVoiceProfile,
                                onGenerateClick = viewModel::analyzeAndCreateProject,
                                onToast = viewModel::showToast
                            )

                            StudioTab.PRODUCE -> ProduceScreen(
                                projects = projects,
                                selectedProject = selectedProject,
                                scenesState = scenesState,
                                asmrMix = asmrMix,
                                isPreviewingAsmr = isPreviewingAsmr,
                                progress = progress,
                                onSelectProject = viewModel::openProject,
                                onNewProject = { viewModel.selectTab(StudioTab.CREATE) },
                                onAsmrMixChange = viewModel::updateAsmrMix,
                                onToggleAsmrPreview = viewModel::toggleAsmrPreview,
                                onGenerateSingleScene = viewModel::generateSingleSceneArtwork,
                                onGenerateAllPending = viewModel::generateAllPendingScenes,
                                onPreviewVoice = viewModel::previewSceneVoice,
                                onUpdateScene = viewModel::updateSceneDetails,
                                onExportMp4 = viewModel::exportProjectVideo
                            )

                            StudioTab.LIBRARY -> LibraryScreen(
                                assetsState = assetsState,
                                progress = progress,
                                onGenerateAssetRef = viewModel::generateAssetReferenceImage,
                                onToggleReusable = viewModel::toggleAssetReusable,
                                onDeleteAsset = viewModel::deleteAsset
                            )

                            StudioTab.EXPORTS -> ExportsScreen(
                                projects = projects,
                                savedLocations = savedLocations,
                                onDownloadMp4 = viewModel::downloadProjectMp4,
                                onSaveMp4ToUri = viewModel::saveProjectMp4ToUri,
                                onOpenMp4 = viewModel::openProjectMp4,
                                onDownloadSrt = viewModel::downloadProjectSrt,
                                onShareFile = viewModel::shareProjectFile,
                                onOpenProject = viewModel::openProject
                            )
                        }
                    }
                }
            }
        }
    }
}
