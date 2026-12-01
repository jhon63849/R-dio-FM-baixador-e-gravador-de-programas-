package com.example

import com.example.data.local.PresetStations
import com.example.stream.MediaStoreMp3Writer
import com.example.ui.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun presetStations_contain98FmAndRainha97Fm() {
        val presets = PresetStations.defaults
        assertEquals(2, presets.size)
        assertEquals(PresetStations.URL_98_FM, presets[0].sourceUrl)
        assertEquals("98FM", presets[0].filePrefix)
        assertEquals(PresetStations.URL_RAINHA_97_FM, presets[1].sourceUrl)
        assertEquals("Rainha97FM", presets[1].filePrefix)
    }

    @Test
    fun mp3FileName_followsExpectedPrefixAndExtension() {
        val fileName98 = MediaStoreMp3Writer.buildFileName("98FM")
        assertTrue(fileName98.startsWith("98FM_"))
        assertTrue(fileName98.endsWith(".mp3"))

        val fileNameRainha = MediaStoreMp3Writer.buildFileName("Rainha97FM", "Jornal")
        assertTrue(fileNameRainha.startsWith("Rainha97FM_Jornal_"))
        assertTrue(fileNameRainha.endsWith(".mp3"))
    }

    @Test
    fun chronometer_formatsHoursMinutesAndSeconds() {
        assertEquals("00:00:00", FormatUtils.formatChronometer(0L))
        assertEquals("01:02:05", FormatUtils.formatChronometer(3725L))
    }
}
