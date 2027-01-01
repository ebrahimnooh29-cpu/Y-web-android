package com.rustplay.video

import android.util.Log

/**
 * JNI bridge to the native Rust engine (librustplay_core.so).
 * Provides binary container analysis, SRT subtitle parsing/sync, and fast formatting.
 */
object RustCore {
    private const val TAG = "RustCore"

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("rustplay_core")
        true
    } catch (e: UnsatisfiedLinkError) {
        Log.e(TAG, "Failed to load librustplay_core.so", e)
        false
    }

    @JvmStatic
    external fun getEngineInfo(): String

    @JvmStatic
    external fun formatDuration(milliseconds: Long): String

    @JvmStatic
    external fun formatFileSize(bytes: Long): String

    @JvmStatic
    external fun analyzeVideoHeader(headerBytes: ByteArray): String

    @JvmStatic
    external fun parseSrtSubtitles(srtContent: String): String

    @JvmStatic
    external fun findSubtitleAtTime(srtContent: String, positionMs: Long, offsetMs: Long): String

    fun safeEngineInfo(): String =
        if (isNativeLoaded) getEngineInfo() else "Rust Core Unavailable (Fallback Mode)"

    fun safeFormatDuration(ms: Long): String {
        if (isNativeLoaded) return formatDuration(ms)
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun safeFormatFileSize(bytes: Long): String {
        if (isNativeLoaded) return formatFileSize(bytes)
        val mb = bytes / (1024.0 * 1024.0)
        return "%.1f MB".format(mb)
    }

    fun safeAnalyzeHeader(bytes: ByteArray): String =
        if (isNativeLoaded) analyzeVideoHeader(bytes) else "Native Rust library not loaded."

    fun safeParseSrt(content: String): String =
        if (isNativeLoaded) parseSrtSubtitles(content) else "Native Rust library not loaded."

    fun safeFindSubtitle(content: String, posMs: Long, offsetMs: Long): String =
        if (isNativeLoaded) findSubtitleAtTime(content, posMs, offsetMs) else ""
}
