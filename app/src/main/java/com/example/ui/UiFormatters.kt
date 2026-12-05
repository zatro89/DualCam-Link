package com.example.ui

import java.util.Locale
import kotlin.math.abs

object UiFormatters {
    fun formatTimecode(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatZoom(ratio: Float): String {
        return if (ratio < 10f) {
            String.format(Locale.US, "%.1fx", ratio)
        } else {
            String.format(Locale.US, "%.0fx", ratio)
        }
    }

    fun formatEv(evIndex: Int, evStep: Float): String {
        val evValue = evIndex * evStep
        if (abs(evValue) < 0.05f) return "0.0 EV"
        val sign = if (evValue > 0f) "+" else "-"
        return String.format(Locale.US, "%s%.1f EV", sign, abs(evValue))
    }

    fun formatStorageGb(gb: Double): String {
        return String.format(Locale.US, "%.1f GB", gb.coerceAtLeast(0.0))
    }
}
