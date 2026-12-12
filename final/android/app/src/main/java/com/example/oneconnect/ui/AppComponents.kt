package com.example.oneconnect.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal object AppIcons {
    val Connect = outlineIcon("Connect", "M10 13a4 4 0 0 0 6 .4l4-4a4 4 0 0 0-5.7-5.7L12 6m2 5a4 4 0 0 0-6-.4l-4 4a4 4 0 0 0 5.7 5.7L12 18")
    val Explore = outlineIcon("Explore", "M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Zm-6-4-2 6-6 2 2-6 6-2Z")
    val Messages = outlineIcon("Messages", "M21 11.5a8.4 8.4 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.4 8.4 0 0 1-3.8-.9L3 21l1.9-5.7a8.4 8.4 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.4 8.4 0 0 1 3.8-.9h.5a8.5 8.5 0 0 1 8 8v.5Z")
    val Help = outlineIcon("Help", "M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0ZM9.1 9a3 3 0 0 1 5.8 1c0 2-3 2.5-3 4m.1 3h.01")
    val Mic = outlineIcon("Mic", "M9 5a3 3 0 0 1 6 0v6a3 3 0 1 1-6 0V5Zm-4 6a7 7 0 1 0 14 0m-7 7v4m-3 0h6")
    val Play = outlineIcon("Play", "M8 5v14l11-7-11-7Z")
    val Stop = outlineIcon("Stop", "M6 6h12v12H6Z")
    val Send = outlineIcon("Send", "m22 2-7 20-4-9-9-4 20-7Zm0 0L11 13")
    val Calendar = outlineIcon("Calendar", "M8 2v4m8-4v4M3 10h18M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2Z")
    val ArrowForward = outlineIcon("ArrowForward", "M4 12h15m-6-6 6 6-6 6")
}

private fun outlineIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        .build()

@Composable
internal fun StatusPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    checking: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        checking -> colors.surfaceContainerHigh
        active -> colors.tertiaryContainer
        else -> colors.errorContainer
    }
    val foreground = when {
        checking -> colors.onSurfaceVariant
        active -> colors.onTertiaryContainer
        else -> colors.onErrorContainer
    }
    val dotColor = when {
        MaterialTheme.colorScheme.background.luminance() < 0.5f -> foreground
        checking -> foreground
        active -> Color(0xFF16824D)
        else -> Color(0xFFCB3848)
    }
    Surface(
        modifier = modifier,
        color = background,
        contentColor = foreground,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).background(dotColor, CircleShape))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun ConversationBubble(
    outgoing: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            modifier = Modifier.widthIn(max = maxWidth * 0.88f),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomEnd = if (outgoing) 6.dp else 20.dp,
                bottomStart = if (outgoing) 20.dp else 6.dp
            ),
            color = if (outgoing) colors.primaryContainer else colors.surface,
            contentColor = if (outgoing) colors.onPrimaryContainer else colors.onSurface
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content
            )
        }
    }
}
