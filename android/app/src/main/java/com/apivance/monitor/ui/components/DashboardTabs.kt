package com.apivance.monitor.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apivance.monitor.R

@Composable
fun DashboardTabs(selectedTab: Int, onTabSelected: (Int) -> Unit) {
    data class TabSpec(val title: String, val shortTitle: String, val iconRes: Int)

    val tabs = listOf(
        TabSpec("Diagnóstico IA", "Diagnóstico", R.drawable.ic_sparkle_ai),
        TabSpec("Sensores en Vivo", "Sensores", R.drawable.ic_sensors_grid),
        TabSpec("Datos Técnicos", "Técnico", R.drawable.ic_tech_chip)
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .padding(4.dp)
                .fillMaxWidth()
        ) {
            val tabCount = tabs.size
            val tabWidth = maxWidth / tabCount
            val isNarrow = maxWidth < 420.dp
            val isSmallPhone = maxWidth < 380.dp

            // Indicador deslizante con física de resorte (Emil Kowalski / Apple Design)
            val animatedTabOffset by animateFloatAsState(
                targetValue = selectedTab.toFloat(),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "sliding_tab_indicator"
            )

            // Píldora activa deslizante con sombra física sutil
            Box(
                modifier = Modifier
                    .offset(x = tabWidth * animatedTabOffset)
                    .width(tabWidth)
                    .height(if (isNarrow) 40.dp else 44.dp)
                    .shadow(elevation = 2.dp, shape = RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
            )

            // Fila interactiva de pestañas con respuesta háptica y micro-escala
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, spec ->
                    val selected = selectedTab == index
                    Box(
                        modifier = Modifier
                            .width(tabWidth)
                            .height(if (isNarrow) 40.dp else 44.dp)
                            .emilPressable(pressedScale = 0.96f) {
                                onTabSelected(index)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(spec.iconRes),
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .padding(end = if (isSmallPhone) 3.dp else if (isNarrow) 4.dp else 6.dp)
                                    .size(if (isSmallPhone) 13.dp else if (isNarrow) 14.dp else 17.dp)
                            )
                            Text(
                                if (isNarrow) spec.shortTitle else spec.title,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = if (isSmallPhone) 11.sp else if (isNarrow) 11.5.sp else 13.sp,
                                letterSpacing = (-0.2).sp,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
