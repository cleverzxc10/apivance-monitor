package com.apivance.monitor.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

@Composable
fun ModernAiCard(
    title: String,
    subtitle: String,
    tag: String,
    tagColor: Color,
    iconRes: Int? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isNarrow = maxWidth < 420.dp
        val cardPadding = if (isNarrow) 13.dp else 20.dp
        val iconSize = if (isNarrow) 34.dp else 42.dp
        val iconInner = if (isNarrow) 18.dp else 22.dp
        val titleSize = if (isNarrow) 15.sp else 18.sp

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                Modifier.padding(cardPadding),
                verticalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 9.dp else 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (iconRes != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = tagColor.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, tagColor.copy(alpha = 0.25f)),
                                modifier = Modifier.size(iconSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        tint = tagColor,
                                        modifier = Modifier.size(iconInner)
                                    )
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                title,
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                softWrap = true
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    subtitle,
                                    fontSize = if (isNarrow) 10.5.sp else 11.5.sp,
                                    lineHeight = if (isNarrow) 13.5.sp else 15.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    softWrap = true
                                )
                            }
                        }
                    }
                    if (tag.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = tagColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                tag,
                                modifier = Modifier.padding(
                                    horizontal = if (isNarrow) 7.dp else 10.dp,
                                    vertical = if (isNarrow) 3.dp else 5.dp
                                ),
                                fontSize = if (isNarrow) 10.sp else 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.2.sp,
                                color = tagColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                content()
            }
        }
    }
}
