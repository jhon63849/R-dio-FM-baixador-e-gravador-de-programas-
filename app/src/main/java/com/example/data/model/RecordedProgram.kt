package com.example.data.model

import android.net.Uri

data class RecordedProgram(
    val id: Long,
    val displayName: String,
    val contentUri: Uri,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSeconds: Long,
    val filePath: String? = null
) {
    val sizeMegabytes: Double
        get() = sizeBytes / (1024.0 * 1024.0)
}
