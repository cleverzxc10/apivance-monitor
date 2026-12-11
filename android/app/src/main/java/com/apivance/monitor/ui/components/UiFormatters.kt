package com.apivance.monitor.ui.components

import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val locale: Locale = Locale.forLanguageTag("es-PE")

fun value(number: Double?, decimals: Int = 2): String = number?.takeIf { it.isFinite() }
    ?.let { String.format(locale, "%.${decimals}f", it) } ?: "—"

fun statusLabel(status: String?): String = when (status) {
    "ok" -> "Lectura correcta"
    "timeout" -> "Sin respuesta"
    "saturated" -> "Saturación ADC"
    "stuck_low" -> "Revisar conexión"
    "invalid" -> "Lectura inválida"
    "no_data" -> "Sin muestras"
    else -> "Sin lectura"
}

val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
