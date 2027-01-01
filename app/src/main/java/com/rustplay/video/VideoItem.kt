package com.rustplay.video

import android.net.Uri

data class VideoItem(
    val id: Long,
    val title: String,
    val uri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}x${height}" else "HD"
}
