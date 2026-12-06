package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.FaceVoiceTheme
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralSoft
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceBorder
import com.example.ui.theme.StudioSurfaceElevated
import com.example.viewmodel.FaceVoiceViewModel
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
object StudioRoute

@Serializable
object GalleryRoute

@Serializable
data class PlayerRoute(val videoId: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: FaceVoiceViewModel = viewModel()
            val langCode by viewModel.languageCode.collectAsStateWithLifecycle()
            val localizedContext = remember(this@MainActivity, langCode) {
                createLocalizedContext(this@MainActivity, langCode)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                FaceVoiceTheme {
                    FaceVoiceAppRoot(
                        viewModel = viewModel,
                        langCode = langCode
                    )
                }
            }
        }
    }
}

private fun createLocalizedContext(base: Context, langCode: String): Context {
    val locale = Locale(langCode)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    val configContext = base.createConfigurationContext(config)
    return object : ContextWrapper(base) {
        override fun getResources(): Resources = configContext.resources
        override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
            return base.createConfigurationContext(overrideConfiguration)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaceVoiceAppRoot(
    viewModel: FaceVoiceViewModel,
    langCode: String
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val isPlayerRoute = currentDest?.hasRoute<PlayerRoute>() == true
    val isGalleryRoute = currentDest?.hasRoute<GalleryRoute>() == true

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val savedVideos by viewModel.savedVideos.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val savedMsg = stringResource(R.string.saved_to_gallery_msg)
    val saveFailMsg = stringResource(R.string.save_gallery_failed)

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(uiState.exportedVideoId) {
        val newId = uiState.exportedVideoId
        if (newId != null) {
            viewModel.clearExportedNavigationTrigger()
            navController.navigate(PlayerRoute(newId))
        }
    }

    val shareProject: (com.example.data.local.VideoProjectEntity) -> Unit = { project ->
        viewModel.buildShareIntent(project.videoPath)?.let { intent ->
            context.startActivity(Intent.createChooser(intent, project.title))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = StudioObsidian,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (!isPlayerRoute) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_kajol_portrait),
                                    contentDescription = stringResource(R.string.app_name),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, StudioCoral, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                            }
                        },
                        actions = {
                            Surface(
                                onClick = { viewModel.toggleLanguage() },
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .testTag("language_toggle_button"),
                                shape = RoundedCornerShape(50),
                                color = StudioSurfaceElevated,
                                border = BorderStroke(1.dp, StudioSurfaceBorder)
                            ) {
                                Text(
                                    text = if (langCode == "bn") {
                                        stringResource(R.string.lang_toggle_en)
                                    } else {
                                        stringResource(R.string.lang_toggle_bn)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioCoral,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = StudioObsidian,
                            titleContentColor = Color.White
                        )
                    )
                }
            },
            bottomBar = {
                if (!useRail && !isPlayerRoute) {
                    NavigationBar(
                        containerColor = StudioSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavigationBarItem(
                            selected = !isGalleryRoute,
                            onClick = {
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_studio)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCoral,
                                selectedTextColor = StudioCoral,
                                indicatorColor = StudioCoralSoft
                            ),
                            modifier = Modifier.testTag("nav_studio_tab")
                        )
                        NavigationBarItem(
                            selected = isGalleryRoute,
                            onClick = {
                                navController.navigate(GalleryRoute) {
                                    popUpTo(StudioRoute)
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_gallery)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCoral,
                                selectedTextColor = StudioCoral,
                                indicatorColor = StudioCoralSoft
                            ),
                            modifier = Modifier.testTag("nav_gallery_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isPlayerRoute) {
                    NavigationRail(
                        containerColor = StudioSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NavigationRailItem(
                            selected = !isGalleryRoute,
                            onClick = {
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_studio)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = StudioCoral,
                                selectedTextColor = StudioCoral,
                                indicatorColor = StudioCoralSoft
                            )
                        )
                        NavigationRailItem(
                            selected = isGalleryRoute,
                            onClick = {
                                navController.navigate(GalleryRoute) {
                                    popUpTo(StudioRoute)
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_gallery)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = StudioCoral,
                                selectedTextColor = StudioCoral,
                                indicatorColor = StudioCoralSoft
                            )
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = StudioRoute,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    composable<StudioRoute> {
                        StudioScreen(
                            uiState = uiState,
                            recordingState = recordingState,
                            viewModel = viewModel
                        )
                    }
                    composable<GalleryRoute> {
                        GalleryScreen(
                            videos = savedVideos,
                            onOpenVideo = { id -> navController.navigate(PlayerRoute(id)) },
                            onGoStudio = {
                                navController.navigate(StudioRoute) {
                                    popUpTo(StudioRoute) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onSaveToGallery = { project ->
                                viewModel.saveVideoToGallery(project.videoPath, savedMsg, saveFailMsg)
                            },
                            onShareVideo = shareProject,
                            onDeleteVideo = { project -> viewModel.deleteVideoProject(project) }
                        )
                    }
                    composable<PlayerRoute> { entry ->
                        val route = entry.toRoute<PlayerRoute>()
                        VideoPlayerScreen(
                            videoId = route.videoId,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onShareVideo = shareProject,
                            onSaveToGallery = { project ->
                                viewModel.saveVideoToGallery(project.videoPath, savedMsg, saveFailMsg)
                            }
                        )
                    }
                }
            }
        }
    }
}
