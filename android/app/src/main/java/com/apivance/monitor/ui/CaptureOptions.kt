package com.apivance.monitor.ui

import android.content.Intent
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Opciones de arranque para documentar la app con capturas reproducibles desde adb, sin tocar la pantalla:
 *   adb shell am start -n com.apivance.monitor/.MainActivity --es destination HISTORY --ei scroll 3
 * - destination: DASHBOARD | HIVE | HISTORY | SETTINGS
 * - scroll: elemento inicial de la lista (Panel, Historial, Ajustes) o píxeles × 100 en Colmena
 * - tab: pestaña inicial de Colmena (0 diagnóstico, 1 sensores, 2 técnico)
 * - autoplay: inicia el estetoscopio digital al abrir
 * Sin extras, la app se comporta con normalidad.
 */
data class CaptureOptions(val scroll: Int = 0, val tab: Int = 0, val autoplay: Boolean = false) {
    companion object {
        fun from(intent: Intent?) = CaptureOptions(
            scroll = intent?.getIntExtra("scroll", 0)?.coerceAtLeast(0) ?: 0,
            tab = intent?.getIntExtra("tab", 0)?.coerceIn(0, 2) ?: 0,
            autoplay = intent?.getBooleanExtra("autoplay", false) ?: false,
        )
    }
}

val LocalCaptureOptions = staticCompositionLocalOf { CaptureOptions() }
