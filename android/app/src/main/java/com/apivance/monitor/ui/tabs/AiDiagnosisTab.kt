package com.apivance.monitor.ui.tabs

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.time.Instant
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

import com.apivance.monitor.*
import com.apivance.monitor.R
import com.apivance.monitor.ml.NeuralInferenceResult
import com.apivance.monitor.ui.components.*
import com.apivance.monitor.ui.cards.*
import com.apivance.monitor.ui.tabs.*
import com.apivance.monitor.ui.audio.*


@Composable
fun AiDiagnosisTab(
    diagnosis: HiveAiDiagnosis,
    reading: TelemetryReading?,
    history: List<TelemetryReading>,
    wide: Boolean,
    neuralInference: NeuralInferenceResult = NeuralInferenceResult()
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Tarjeta Hero: Índice de Salud de la Colmena
        HiveHealthScoreCard(diagnosis)

        // Alerta de Pillaje Prioritaria si no es Normal
        if (diagnosis.robbingDiagnostic.level != RobbingRiskLevel.NORMAL) {
            RobbingDefenseCard(diagnosis.robbingDiagnostic)
        }

        // Arquitectura Física Interactiva 3D de la Colmena
        HiveStructure3DCard(reading, diagnosis)

        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    QueenStatusCard(diagnosis)
                    BroodHomeostasisCard(diagnosis.homeostasisDiagnostic, reading?.brood, reading?.upper)
                    SwarmRiskCard(diagnosis)
                    BioAcousticSpectrumCard(diagnosis.acousticAnalysis, neuralInference)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (diagnosis.robbingDiagnostic.level == RobbingRiskLevel.NORMAL) {
                        RobbingDefenseCard(diagnosis.robbingDiagnostic)
                    }
                    SeismicVibrationCard(diagnosis.vibrationState, reading?.acceleration)
                    NectarConversionCard(diagnosis.nectarEstimate, diagnosis.honeyFlow)
                    HoneyFlowCard(diagnosis, reading)
                    CondensationDiagnosticCard(diagnosis.condensationDiagnostic, reading?.upper)
                    AiRecommendationsCard(diagnosis)
                }
            }
        } else {
            if (diagnosis.robbingDiagnostic.level == RobbingRiskLevel.NORMAL) {
                RobbingDefenseCard(diagnosis.robbingDiagnostic)
            }
            QueenStatusCard(diagnosis)
            BroodHomeostasisCard(diagnosis.homeostasisDiagnostic, reading?.brood, reading?.upper)
            SwarmRiskCard(diagnosis)
            BioAcousticSpectrumCard(diagnosis.acousticAnalysis, neuralInference)
            SeismicVibrationCard(diagnosis.vibrationState, reading?.acceleration)
            NectarConversionCard(diagnosis.nectarEstimate, diagnosis.honeyFlow)
            HoneyFlowCard(diagnosis, reading)
            CondensationDiagnosticCard(diagnosis.condensationDiagnostic, reading?.upper)
            AiRecommendationsCard(diagnosis)
        }

        // Historial cronológico de eventos biofísicos de la sesión
        if (diagnosis.timelineEvents.isNotEmpty()) {
            HiveTimelineCard(diagnosis.timelineEvents)
        }
    }
}
