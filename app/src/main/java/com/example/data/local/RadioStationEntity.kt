package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "radio_stations")
data class RadioStationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val subtitle: String,
    val frequencyBadge: String,
    val sourceUrl: String,
    val cachedStreamUrl: String? = null,
    val filePrefix: String,
    val accentKey: String = "amber",
    val isPreset: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

object PresetStations {
    const val URL_98_FM = "https://98fmcampoformoso.com.br/estudio-ao-vivo/"
    const val URL_RAINHA_97_FM = "https://rainhafm.com.br/"

    val defaults: List<RadioStationEntity> = listOf(
        RadioStationEntity(
            id = 1L,
            name = "Rádio 98.1 FM - Campo Formoso",
            subtitle = "Campo Formoso (Nuporanga)",
            frequencyBadge = "98.1 FM",
            sourceUrl = URL_98_FM,
            cachedStreamUrl = null,
            filePrefix = "98FM",
            accentKey = "amber",
            isPreset = true,
            createdAt = 1L
        ),
        RadioStationEntity(
            id = 2L,
            name = "Rádio Rainha 97.3 FM - Senhor do Bonfim",
            subtitle = "Senhor do Bonfim - BA",
            frequencyBadge = "97.3 FM",
            sourceUrl = URL_RAINHA_97_FM,
            cachedStreamUrl = null,
            filePrefix = "Rainha97FM",
            accentKey = "blue",
            isPreset = true,
            createdAt = 2L
        )
    )
}
