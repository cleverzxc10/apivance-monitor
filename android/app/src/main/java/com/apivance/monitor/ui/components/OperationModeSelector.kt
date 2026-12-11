package com.apivance.monitor.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apivance.monitor.OperationMode
import com.apivance.monitor.R

@Composable
fun OperationModeSelector(
    activeMode: OperationMode,
    onSelectMode: (OperationMode) -> Unit
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isSmallPhone = maxWidth < 380.dp

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                Modifier.padding(if (isSmallPhone) 11.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (isSmallPhone) "ESCENARIOS" else "ESCENARIOS DE MONITOREO",
                        fontSize = if (isSmallPhone) 10.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        if (isSmallPhone) "Bioacústica IA" else "Modelos Bioacústicos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(if (isSmallPhone) 6.dp else 8.dp)
                ) {
                    OperationMode.entries.forEach { mode ->
                        val selected = mode == activeMode
                        val (iconRes, modeColor) = when (mode) {
                            OperationMode.LIVE -> Pair(R.drawable.ic_sensors_grid, MaterialTheme.colorScheme.primary)
                            OperationMode.DEMO_OPTIMAL -> Pair(R.drawable.ic_queen_crown, Color(0xFF34C759))
                            OperationMode.DEMO_SWARM -> Pair(R.drawable.ic_swarm, Color(0xFFFF3B30))
                            OperationMode.DEMO_QUEENLESS -> Pair(R.drawable.ic_queen_crown, Color(0xFFFF9500))
                            OperationMode.DEMO_HARVEST -> Pair(R.drawable.ic_honey_pot, Color(0xFFFF9500))
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) modeColor else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = if (selected) null else BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            shadowElevation = if (selected) 2.dp else 0.dp,
                            modifier = Modifier.emilPressable(pressedScale = 0.95f) { onSelectMode(mode) }
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = if (isSmallPhone) 10.dp else 14.dp,
                                    vertical = if (isSmallPhone) 7.dp else 9.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(if (isSmallPhone) 13.dp else 15.dp)
                                )
                                Text(
                                    mode.label,
                                    fontSize = if (isSmallPhone) 11.sp else 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
