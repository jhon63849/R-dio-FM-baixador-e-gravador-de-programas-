package com.example.ui.screens

import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.RadioStationEntity
import com.example.data.local.ScheduleStatus
import com.example.data.local.ScheduledRecordingEntity
import com.example.ui.FormatUtils
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.MonoFontFamily
import java.util.Calendar

@Composable
fun SchedulerScreen(
    stations: List<RadioStationEntity>,
    schedules: List<ScheduledRecordingEntity>,
    preselectedStationId: Long?,
    onPreselectedConsumed: () -> Unit,
    onCreateSchedule: (
        station: RadioStationEntity,
        startTimeMillis: Long,
        durationMinutes: Int,
        programLabel: String
    ) -> String?,
    onCancelSchedule: (ScheduledRecordingEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var dialogInitialStationId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(preselectedStationId) {
        if (preselectedStationId != null) {
            dialogInitialStationId = preselectedStationId
            showCreateDialog = true
            onPreselectedConsumed()
        }
    }

    val needsExactAlarmPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(AlarmManager::class.java)
            !am.canScheduleExactAlarms()
        } else {
            false
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "scheduler_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.scheduler_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.scheduler_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "scheduler_create_button") {
                Button(
                    onClick = {
                        dialogInitialStationId = stations.firstOrNull()?.id
                        showCreateDialog = true
                    },
                    enabled = stations.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("new_schedule_button"),
                    shape = MaterialTheme.shapes.large
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddAlarm,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.scheduler_new_button),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (needsExactAlarmPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item(key = "exact_alarm_hint") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Precisão de Alarme Exato",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Permita alarmes exatos para iniciar gravações no segundo exato.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                        )
                                    }
                                }
                            ) {
                                Text("Ativar")
                            }
                        }
                    }
                }
            }

            if (schedules.isEmpty()) {
                item(key = "empty_schedules") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = stringResource(R.string.scheduler_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.scheduler_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(
                    items = schedules,
                    key = { it.id }
                ) { item ->
                    ScheduleItemCard(
                        schedule = item,
                        onCancel = { onCancelSchedule(item) }
                    )
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showCreateDialog && stations.isNotEmpty()) {
        CreateScheduleDialog(
            stations = stations,
            initialStationId = dialogInitialStationId,
            onDismiss = { showCreateDialog = false },
            onConfirm = { station, startMillis, durationMin, label ->
                val error = onCreateSchedule(station, startMillis, durationMin, label)
                if (error == null) {
                    showCreateDialog = false
                }
                error
            }
        )
    }
}

@Composable
private fun ScheduleItemCard(
    schedule: ScheduledRecordingEntity,
    onCancel: () -> Unit
) {
    val studioColors = LocalStudioColors.current
    val (statusLabel, statusColor, statusBg) = when (schedule.status) {
        ScheduleStatus.PENDING -> Triple("Agendada", studioColors.dialAmber, studioColors.dialAmberContainer)
        ScheduleStatus.RUNNING -> Triple("Gravando", studioColors.onAirRed, studioColors.onAirRedContainer)
        ScheduleStatus.COMPLETED -> Triple("Concluída", studioColors.signalEmerald, studioColors.signalEmeraldContainer)
        ScheduleStatus.FAILED -> Triple("Falhou", studioColors.onAirRed, studioColors.onAirRedContainer)
        else -> Triple("Cancelada", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("schedule_card_${schedule.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = statusBg
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${schedule.durationMinutes} min",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = schedule.stationName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (schedule.programLabel.isNotBlank()) {
                    Text(
                        text = "Programa: ${schedule.programLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = FormatUtils.formatDateTime(schedule.startTimeMillis),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_schedule_${schedule.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_cancel_schedule),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreateScheduleDialog(
    stations: List<RadioStationEntity>,
    initialStationId: Long?,
    onDismiss: () -> Unit,
    onConfirm: (
        station: RadioStationEntity,
        startTimeMillis: Long,
        durationMinutes: Int,
        programLabel: String
    ) -> String?
) {
    val defaultCal = remember {
        Calendar.getInstance().apply {
            add(Calendar.MINUTE, 5)
        }
    }
    val timePickerState = rememberTimePickerState(
        initialHour = defaultCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = defaultCal.get(Calendar.MINUTE),
        is24Hour = true
    )

    var selectedStation by remember {
        mutableStateOf(
            stations.firstOrNull { it.id == initialStationId } ?: stations.first()
        )
    }
    var isTomorrow by remember { mutableStateOf(false) }
    var selectedDuration by remember { mutableIntStateOf(60) }
    var customDurationText by remember { mutableStateOf("60") }
    var programLabel by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val durationPresets = listOf(15, 30, 60, 90, 120)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(stringResource(R.string.scheduler_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Station selection
                Text(
                    text = stringResource(R.string.scheduler_pick_station),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stations.forEach { station ->
                        FilterChip(
                            selected = selectedStation.id == station.id,
                            onClick = { selectedStation = station },
                            label = {
                                Text(
                                    text = station.frequencyBadge + " • " + station.filePrefix,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                // 2. Day selection
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isTomorrow,
                        onClick = { isTomorrow = false },
                        label = { Text("Hoje") }
                    )
                    FilterChip(
                        selected = isTomorrow,
                        onClick = { isTomorrow = true },
                        label = { Text("Amanhã") }
                    )
                }

                // 3. Time Input (24h)
                Text(
                    text = stringResource(R.string.scheduler_pick_time),
                    style = MaterialTheme.typography.labelLarge
                )
                TimeInput(state = timePickerState)

                // 4. Duration presets + custom minutes
                Text(
                    text = stringResource(R.string.scheduler_pick_duration),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    durationPresets.forEach { mins ->
                        FilterChip(
                            selected = selectedDuration == mins,
                            onClick = {
                                selectedDuration = mins
                                customDurationText = mins.toString()
                                errorText = null
                            },
                            label = { Text("${mins}m") }
                        )
                    }
                }
                OutlinedTextField(
                    value = customDurationText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(3)
                        customDurationText = digits
                        digits.toIntOrNull()?.let { selectedDuration = it }
                        errorText = null
                    },
                    label = { Text("Duração exata em minutos") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_schedule_duration")
                )

                // 5. Optional Program Name
                OutlinedTextField(
                    value = programLabel,
                    onValueChange = { programLabel = it },
                    label = { Text(stringResource(R.string.scheduler_program_label)) },
                    placeholder = { Text("Ex: Jornal das 7") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_schedule_program")
                )

                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cal = Calendar.getInstance().apply {
                        if (isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
                        set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                        set(Calendar.MINUTE, timePickerState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    // If chosen time today already passed, guide the user clearly or bump if tomorrow
                    val minutes = customDurationText.toIntOrNull() ?: selectedDuration
                    errorText = onConfirm(selectedStation, cal.timeInMillis, minutes, programLabel)
                },
                modifier = Modifier.testTag("confirm_schedule_button")
            ) {
                Text(stringResource(R.string.scheduler_save_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
