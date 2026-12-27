package io.github.z7xq9.openbabymonitor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.window.Dialog

// These faults are injected for UI testing, not detected by a monitoring service.
internal enum class DemoFault(val title: Int, val detail: Int) {
    NONE(R.string.demo_fault_none, R.string.demo_fault_none),
    NETWORK(R.string.demo_fault_network, R.string.demo_detail_network),
    SERVER(R.string.demo_fault_server, R.string.demo_detail_server),
    TLS(R.string.demo_fault_tls, R.string.demo_detail_tls),
    CAMERA(R.string.demo_fault_camera, R.string.demo_detail_camera),
    MICROPHONE(R.string.demo_fault_microphone, R.string.demo_detail_microphone),
    SIGNAL(R.string.demo_fault_signal, R.string.demo_detail_signal)
}

/** The state belongs to the caller, independently of the visible pager page. */
@Composable
internal fun BabyModeDemoControl(
    active: Boolean,
    fault: DemoFault,
    expanded: Boolean,
    missingServer: Boolean = false,
    networkProblem: Int? = null,
    onNetworkSettings: () -> Unit = {},
    onServerSettings: () -> Unit = {},
    compact: Boolean = false,
    translucent: Boolean = false,
    onToggle: () -> Unit
) {
    val hasNetworkProblem = networkProblem != null
    val hasFault = fault != DemoFault.NONE && !hasNetworkProblem
    val needsServer = missingServer && !hasFault && !hasNetworkProblem
    val hasIssue = hasNetworkProblem || hasFault || needsServer
    val running = active && !hasIssue
    val background = if (running) Color(0xFF206B56) else Color(0xFFB3261E)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 0.dp else 16.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (translucent) background.copy(alpha = 0.80f) else background,
        contentColor = Color.White
    ) {
        Column(Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = hasIssue && expanded,
                // In fullscreen measure the always-visible action button first.
                // The warning can take the remaining height, without a fixed cap.
                modifier = if (translucent) Modifier.weight(1f, fill = false) else Modifier,
                enter = expandVertically(expandFrom = Alignment.Bottom, animationSpec = tween(260)) + fadeIn(tween(180)),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom, animationSpec = tween(260)) + fadeOut(tween(180))
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .then(if (translucent) Modifier else Modifier.heightIn(max = if (compact) 110.dp else 160.dp))
                        .verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (networkProblem != null) {
                        Text(stringResource(networkProblem), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.network_start_blocked), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = onNetworkSettings,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.network_settings_title))
                        }
                    } else if (hasFault) {
                        Text(stringResource(fault.title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(fault.detail), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.demo_fault_notice),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.9f))
                        if (fault == DemoFault.NETWORK || fault == DemoFault.SIGNAL) {
                            OutlinedButton(onClick = onNetworkSettings,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.network_settings_title))
                            }
                        }
                    } else if (needsServer) {
                        Text(stringResource(R.string.start_server_missing), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.start_server_detail), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = onServerSettings,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings))
                        }
                    }
                }
            }
            if (hasIssue && expanded) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.25f))
            }
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = if (compact) 4.dp else 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (translucent) Color.Transparent else background,
                    contentColor = Color.White
                )
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) Spacer(Modifier.width(24.dp))
                    Column(
                        Modifier.weight(1f).padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Permanent in-button demo label: green never implies real monitoring.
                        Text(stringResource(R.string.demo_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.95f),
                            textAlign = TextAlign.Center)
                        Text(
                            stringResource(when {
                                networkProblem != null -> networkProblem
                                hasFault -> fault.title
                                needsServer && expanded -> R.string.start_server_missing
                                running -> R.string.baby_stop_hint
                                else -> R.string.baby_start_hint
                            }),
                            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (hasIssue) {
                        Text(if (expanded) "▾" else "▴",
                            modifier = Modifier.width(24.dp),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleLarge)
                    } else {
                        BabyDemoIndicator(running)
                    }
                }
            }
        }
    }
}

/** Explicit, nonpersistent fault injection for testing the prototype graphics. */
@Composable
internal fun DemoFaultSettings(selected: DemoFault, onSelect: (DemoFault) -> Unit) {
    HorizontalDivider()
    Text(stringResource(R.string.demo_fault_settings), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.demo_fault_notice), style = MaterialTheme.typography.bodySmall)
    DemoFault.entries.forEach { fault ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(selected = selected == fault, role = Role.RadioButton,
                    onClick = { onSelect(fault) }),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected == fault, onClick = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(fault.title))
        }
    }
}

@Composable
private fun BabyDemoIndicator(active: Boolean) {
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
    Box(
        Modifier.size(24.dp).background(Color(0xFF20352B), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(12.dp).background(dotColor, CircleShape))
    }
}

/** Explicit physical button order in our supported Czech/English LTR locales. */
@Composable
internal fun BabyStopConfirmation(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: Int = R.string.baby_stop_confirm,
    detail: Int = R.string.baby_stop_demo_notice,
    extraContent: (@Composable () -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                extraContent?.invoke()
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB3261E),
                            contentColor = Color.White
                        )
                    ) {
                        Text(stringResource(R.string.answer_yes))
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.answer_no))
                    }
                }
            }
        }
    }
}
