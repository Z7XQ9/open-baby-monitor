package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * Each title travels from its edge position to the center with the same
 * fractional page position as the underlying HorizontalPager.
 */
@Composable
internal fun RoleHeader(position: Float, onSelect: (Int) -> Unit) {
    val labels = listOf(R.string.header_parent, R.string.home_title, R.string.header_child)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height((80f * fontScale).dp)
            .clipToBounds()
    ) {
        val width = maxWidth
        labels.forEachIndexed { index, label ->
            val distance = index.toFloat() - position
            val emphasis = (1f - abs(distance)).coerceIn(0f, 1f)
            // Center-to-center distance and interpolated widths keep adjacent
            // labels separate, even when two pages are halfway through a swipe.
            val slotWidth = width * (0.28f + 0.16f * emphasis)
            val center = width * (0.5f + 0.36f * distance)
            if (abs(distance) < 1.5f) {
                val titleColor = lerp(
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                    MaterialTheme.colorScheme.onSurface,
                    emphasis
                )
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .offset(x = center - slotWidth / 2)
                        .width(slotWidth)
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(label),
                        color = titleColor,
                        fontSize = (12f + 10f * emphasis).sp,
                        lineHeight = (15f + 11f * emphasis).sp,
                        fontWeight = FontWeight((400 + 200 * emphasis).toInt()),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * The gear is a single stationary FAB. Other controls slide out from the right
 * as the pager moves away from home. They remain disabled until media exists.
 */
@Composable
internal fun MonitorDock(position: Float, onSettings: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(), compact: Boolean = false,
    extraControl: (@Composable () -> Unit)? = null) {
    val progress = abs(position - 1f).coerceIn(0f, 1f)
    val controls = listOf(
        R.drawable.ui_volume to R.string.sound,
        R.drawable.ui_camera to R.string.camera,
        R.drawable.ui_mic to R.string.microphone,
        R.drawable.ui_bell to R.string.alerts
    )
    Box(
        modifier.height(if (compact) 60.dp else 88.dp)
            .padding(horizontal = if (compact) 0.dp else 16.dp)
            .clipToBounds()
    ) {
        if (progress > 0f) {
            Row(
                Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth().padding(end = 64.dp, bottom = if (compact) 6.dp else 20.dp)
                    .graphicsLayer {
                        translationX = size.width * (1f - progress)
                        alpha = progress
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                controls.forEach { (icon, label) ->
                    IconButton(onClick = {}, enabled = false,
                        modifier = Modifier.weight(1f)) {
                        Icon(painterResource(icon), stringResource(label))
                    }
                }
                if (extraControl != null) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        extraControl()
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onSettings,
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = if (compact) 2.dp else 16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Icon(painterResource(R.drawable.ui_settings),
                contentDescription = stringResource(R.string.global_settings))
        }
    }
}
