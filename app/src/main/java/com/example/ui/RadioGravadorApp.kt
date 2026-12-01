package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.screens.RadiosScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.SchedulerScreen
import com.example.ui.theme.LocalStudioColors

enum class AppDestination(
    val routeId: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    RADIOS(
        routeId = "radios",
        labelRes = R.string.tab_radios,
        selectedIcon = Icons.Rounded.Radio,
        unselectedIcon = Icons.Outlined.Radio
    ),
    SCHEDULER(
        routeId = "scheduler",
        labelRes = R.string.tab_scheduler,
        selectedIcon = Icons.Rounded.Schedule,
        unselectedIcon = Icons.Outlined.Schedule
    ),
    RECORDINGS(
        routeId = "recordings",
        labelRes = R.string.tab_recordings,
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic
    )
}

@Composable
fun RadioGravadorApp(
    viewModel: RadioViewModel = viewModel()
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val schedules by viewModel.schedules.collectAsStateWithLifecycle()
    val liveState by viewModel.liveStudioState.collectAsStateWithLifecycle()
    val recordings by viewModel.recordedPrograms.collectAsStateWithLifecycle()
    val isLoadingRecordings by viewModel.isLoadingRecordings.collectAsStateWithLifecycle()
    val playerState by viewModel.recordingPlayerState.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.RADIOS) }
    var preselectedStationForSchedule by remember { mutableStateOf<Long?>(null) }

    // Request runtime notifications permission on Android 13+ so ForegroundService notification is visible
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service continues safely regardless of permission choice */ }
    )

    // Request legacy external storage write permission ONLY on Android 7-9 (API <= 28)
    val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Fallback to app-specific Music directory if denied */ }
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back press from secondary tabs returns to Radios home tab
    BackHandler(enabled = currentDestination != AppDestination.RADIOS) {
        currentDestination = AppDestination.RADIOS
    }

    val studioColors = LocalStudioColors.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = destination },
                                modifier = Modifier.testTag("nav_${destination.routeId}"),
                                icon = {
                                    DestinationIcon(
                                        destination = destination,
                                        selected = selected,
                                        isLiveRecording = liveState.isRecording,
                                        recordingsCount = recordings.size,
                                        onAirColor = studioColors.onAirRed
                                    )
                                },
                                label = {
                                    Text(text = stringResource(destination.labelRes))
                                }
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
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = destination },
                                modifier = Modifier.testTag("nav_rail_${destination.routeId}"),
                                icon = {
                                    DestinationIcon(
                                        destination = destination,
                                        selected = selected,
                                        isLiveRecording = liveState.isRecording,
                                        recordingsCount = recordings.size,
                                        onAirColor = studioColors.onAirRed
                                    )
                                },
                                label = {
                                    Text(text = stringResource(destination.labelRes))
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentDestination) {
                        AppDestination.RADIOS -> {
                            RadiosScreen(
                                stations = stations,
                                liveState = liveState,
                                onListenAndRecord = viewModel::startListenAndRecord,
                                onListenOnly = viewModel::startListenOnly,
                                onToggleMute = viewModel::toggleLocalMute,
                                onStopLive = viewModel::stopLiveSession,
                                onScheduleForStation = { station ->
                                    preselectedStationForSchedule = station.id
                                    currentDestination = AppDestination.SCHEDULER
                                },
                                onRefreshStreamCache = viewModel::clearCachedStream,
                                onAddCustomStation = viewModel::addCustomStation,
                                onDeleteCustomStation = viewModel::deleteCustomStation
                            )
                        }

                        AppDestination.SCHEDULER -> {
                            SchedulerScreen(
                                stations = stations,
                                schedules = schedules,
                                preselectedStationId = preselectedStationForSchedule,
                                onPreselectedConsumed = { preselectedStationForSchedule = null },
                                onCreateSchedule = viewModel::scheduleRecording,
                                onCancelSchedule = viewModel::cancelOrDeleteSchedule
                            )
                        }

                        AppDestination.RECORDINGS -> {
                            RecordingsScreen(
                                recordings = recordings,
                                isLoading = isLoadingRecordings,
                                playerState = playerState,
                                onRefresh = viewModel::refreshRecordings,
                                onPlayOrToggle = viewModel::playOrToggleRecording,
                                onTogglePlayPause = viewModel::toggleRecordingPlayPause,
                                onSeekTo = viewModel::seekRecordingTo,
                                onRewind15 = viewModel::rewind15Seconds,
                                onForward15 = viewModel::forward15Seconds,
                                onClosePlayer = viewModel::stopRecordingPlayer,
                                onShare = { program ->
                                    val shareIntent = viewModel.buildShareIntent(program)
                                    runCatching { context.startActivity(shareIntent) }
                                },
                                onDelete = viewModel::deleteRecordedProgram
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(
    destination: AppDestination,
    selected: Boolean,
    isLiveRecording: Boolean,
    recordingsCount: Int,
    onAirColor: androidx.compose.ui.graphics.Color
) {
    val iconVector = if (selected) destination.selectedIcon else destination.unselectedIcon
    val label = stringResource(destination.labelRes)

    when {
        destination == AppDestination.RADIOS && isLiveRecording -> {
            BadgedBox(
                badge = { Badge(containerColor = onAirColor) }
            ) {
                Icon(imageVector = iconVector, contentDescription = label)
            }
        }

        destination == AppDestination.RECORDINGS && recordingsCount > 0 -> {
            BadgedBox(
                badge = {
                    Badge {
                        Text(text = recordingsCount.coerceAtMost(99).toString())
                    }
                }
            ) {
                Icon(imageVector = iconVector, contentDescription = label)
            }
        }

        else -> {
            Icon(imageVector = iconVector, contentDescription = label)
        }
    }
}
