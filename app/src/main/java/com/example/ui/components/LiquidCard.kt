package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    borderBrushOverride: Brush? = null,
    borderWidth: Dp = 1.dp,
    overlayColor: Color = Color.Transparent,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.1f
    val bgBrush = if (isDark) {
        Brush.linearGradient(
            listOf(
                Color(0xFF1E2430).copy(alpha = 0.7f),
                Color(0xFF141822).copy(alpha = 0.5f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.85f),
                Color(0xFFF0F4FA).copy(alpha = 0.7f)
            )
        )
    }

    val borderColor = if (isDark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.White.copy(alpha = 0.8f)
    }

    val effectiveBorderBrush = borderBrushOverride ?: Brush.linearGradient(
        listOf(borderColor, borderColor.copy(alpha = 0.02f))
    )

    val shape = RoundedCornerShape(cornerRadius)

    var mod = modifier
        .shadow(
            elevation = 8.dp,
            shape = shape,
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
        )
        .clip(shape)
        .background(bgBrush)
        .background(overlayColor)
        .border(width = borderWidth, brush = effectiveBorderBrush, shape = shape)

    mod = when {
        onLongClick != null -> mod.combinedClickable(
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick
        )
        onClick != null -> mod.clickable(onClick = onClick)
        else -> mod
    }

    Box(modifier = mod) {
        content()
    }
}
