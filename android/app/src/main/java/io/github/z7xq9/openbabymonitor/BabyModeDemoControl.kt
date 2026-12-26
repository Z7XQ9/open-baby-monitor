package io.github.z7xq9.openbabymonitor

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Shared UI-only control. The caller owns the demo state, independently of
 * the visible pager page. No camera, microphone, recording or media session
 * is started. Replace the demo with confirmed service state before real use.
 */
@Composable
internal fun BabyModeDemoControl(active: Boolean, onToggle: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(if (active) R.string.baby_demo_active else R.string.baby_demo_inactive),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(24.dp).background(Color(0xFF20352B), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                val dotColor = if (active) {
                    val transition = rememberInfiniteTransition(label = "demo activity")
                    val fraction by transition.animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 950),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "demo indicator"
                    )
                    lerp(Color(0xFF247843), Color(0xFF93F5B4), fraction)
                } else Color(0xFF85938B)
                Box(Modifier.size(12.dp).background(dotColor, CircleShape))
            }
            Button(
                onClick = onToggle,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) Color(0xFFB3261E) else Color(0xFF206B56),
                    contentColor = Color.White
                )
            ) {
                Text(
                    stringResource(if (active) R.string.exit_child else R.string.start_child),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
