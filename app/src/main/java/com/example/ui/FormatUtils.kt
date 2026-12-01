package com.example.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val ptBr = Locale("pt", "BR")

    fun formatChronometer(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun formatMillisShort(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatMegabytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(ptBr, "%.2f MB", mb)
    }

    fun formatDateTime(millis: Long): String {
        val formatter = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", ptBr)
        return formatter.format(Date(millis))
    }

    fun formatDateSeconds(epochSeconds: Long): String {
        if (epochSeconds <= 0L) return ""
        val formatter = SimpleDateFormat("dd/MM/yyyy • HH:mm", ptBr)
        return formatter.format(Date(epochSeconds * 1000L))
    }
}
