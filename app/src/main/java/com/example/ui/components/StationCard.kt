package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.RadioStationEntity
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.MonoFontFamily

@Composable
fun StationCard(
    station: RadioStationEntity,
    isActiveStation: Boolean,
    isRecordingThisStation: Boolean,
    onListenAndRecord: () -> Unit,
    onListenOnly: () -> Unit,
    onScheduleClick: () -> Unit,
    onRefreshStream: () -> Unit,
    onDeleteCustom: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val accent = when (station.accentKey) {
        "blue" -> studioColors.stationBlue
        "emerald" -> studioColors.signalEmerald
        else -> studioColors.dialAmber
    }
    val accentContainer = when (station.accentKey) {
        "blue" -> studioColors.stationBlueContainer
        "emerald" -> studioColors.signalEmeraldContainer
        else -> studioColors.dialAmberContainer
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("station_card_${station.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isActiveStation) 1.5.dp else 1.dp,
            color = if (isRecordingThisStation) {
                studioColors.onAirRed.copy(alpha = 0.8f)
            } else if (isActiveStation) {
                accent.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row: Frequency Badge + Info + Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accentContainer,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 11.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = station.frequencyBadge,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge,
                                color = accent
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = station.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = station.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onScheduleClick,
                        modifier = Modifier.testTag("schedule_station_${station.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Agendar gravação para ${station.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!station.isPreset && onDeleteCustom != null) {
                        IconButton(
                            onClick = onDeleteCustom,
                            modifier = Modifier.testTag("delete_station_${station.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_station),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // URL & Auto-detected stream indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = station.sourceUrl
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .trimEnd('/'),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!station.cachedStreamUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        onClick = onRefreshStream,
                        shape = RoundedCornerShape(50),
                        color = studioColors.signalEmeraldContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = studioColors.signalEmerald,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Stream pronto",
                                style = MaterialTheme.typography.labelSmall,
                                color = studioColors.signalEmerald
                            )
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Redetectar stream",
                                tint = studioColors.signalEmerald,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            // Primary Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onListenAndRecord,
                    modifier = Modifier
                        .weight(1.45f)
                        .height(48.dp)
                        .testTag("record_station_${station.id}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecordingThisStation) {
                            studioColors.onAirRed
                        } else {
                            accent
                        },
                        contentColor = if (isRecordingThisStation) {
                            Color.White
                        } else {
                            Color(0xFF0B111A)
                        }
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRecordingThisStation) "Gravando..." else stringResource(R.string.listen_and_record),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onListenOnly,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("listen_station_${station.id}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.listen_only),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
