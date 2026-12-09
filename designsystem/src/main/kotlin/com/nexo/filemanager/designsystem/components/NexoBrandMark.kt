package com.nexo.filemanager.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexo.filemanager.designsystem.theme.LocalNexoSurfaces

/**
 * Geometric "Nexo File" brand emblem drawn in Electric Cyan/Teal ribbon style.
 */
@Composable
fun NexoBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    val surfaces = LocalNexoSurfaces.current
    val primary = surfaces.accentGlowStart
    val secondary = surfaces.accentGlowEnd

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.19f
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.78f)
            lineTo(w * 0.16f, h * 0.24f)
            lineTo(w * 0.84f, h * 0.76f)
            lineTo(w * 0.84f, h * 0.22f)
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(primary, secondary),
                start = Offset(0f, h),
                end = Offset(w, 0f),
            ),
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/**
 * Layered workspace container with subtle hairline separation instead of generic chunky cards.
 */
@Composable
fun NexoWorkspacePanel(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    accentBorder: Boolean = false,
    backgroundColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surfaces = LocalNexoSurfaces.current
    val container = backgroundColor ?: if (elevated) surfaces.panelElevated else surfaces.panelBase
    val border = if (accentBorder) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        surfaces.subtleBorder.copy(alpha = if (surfaces.isDark) 0.75f else 0.9f)
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Column(content = content)
    }
}

@Composable
fun NexoSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(vertical = 2.dp),
        )
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}
