package com.nexo.nativeapp.ui.components

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True on phones where the live blur costs frames: Android's own
 * low-RAM devices and phones with about 4 GB of memory or less.
 */
val LocalLiteEffects = staticCompositionLocalOf { false }

private const val LITE_MEMORY_BYTES = 4L * 1024 * 1024 * 1024

fun prefersLiteEffects(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
    manager.isLowRamDevice || memory.totalMem <= LITE_MEMORY_BYTES
}.getOrDefault(false)
