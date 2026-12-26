package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeScreen(onChild: () -> Unit, onParent: () -> Unit, onServer: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Icon(painterResource(R.drawable.ui_baby), null, Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.welcome), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onChild, modifier = Modifier.fillMaxWidth().heightIn(min = 116.dp),
            shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(18.dp)) {
            RoleContent(R.drawable.ui_baby, R.string.child, R.string.child_subtitle)
        }
        OutlinedButton(onClick = onParent, modifier = Modifier.fillMaxWidth().heightIn(min = 116.dp),
            shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(18.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
            RoleContent(R.drawable.ui_headphones, R.string.parent, R.string.parent_subtitle)
        }
        TextButton(onClick = onServer) {
            Icon(painterResource(R.drawable.ui_settings), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings))
        }
        Text(stringResource(R.string.swipe_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        PrototypeNotice()
    }
}

@Composable
private fun RoleContent(icon: Int, title: Int, subtitle: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(painterResource(icon), null, Modifier.size(30.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold)
        Text(stringResource(subtitle), style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun PrototypeNotice() {
    Text(stringResource(R.string.not_ready), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
internal fun GlobalSettingsScreen(language: String, includeStream: Boolean, onLanguage: (String) -> Unit, onServer: () -> Unit) {
    Text(stringResource(R.string.global_settings), style = MaterialTheme.typography.headlineSmall)
    if (includeStream) {
        StreamSettingsSection()
        HorizontalDivider()
    }
    Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
    listOf("system" to stringResource(R.string.language_system), "cs" to "Čeština", "en" to "English")
        .forEach { (value, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = language == value, onClick = { onLanguage(value) })
                TextButton(onClick = { onLanguage(value) }) { Text(label) }
            }
        }
    HorizontalDivider()
    OutlinedButton(onClick = onServer, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ui_settings), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.settings))
    }
    Text(stringResource(R.string.prototype), color = MaterialTheme.colorScheme.onSurfaceVariant)
    PrototypeNotice()
}

@Composable
internal fun MonitorScreen(isChild: Boolean, server: String, onSettings: () -> Unit, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
    Text(stringResource(if (isChild) R.string.child else R.string.parent),
        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.offline), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.remote_battery_unknown), style = MaterialTheme.typography.bodySmall)
    }
    Surface(Modifier.fillMaxWidth().aspectRatio(4f / 3f),
        color = Color(0xFF142820), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(painterResource(R.drawable.ui_camera_off), null, Modifier.size(40.dp), tint = Color(0xFFA8C6B8))
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.camera_inactive), color = Color(0xFFC4D8CF))
        }
    }
    Text(stringResource(R.string.audio_level), color = MaterialTheme.colorScheme.onSurfaceVariant)
    val waveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxWidth().height(38.dp)) {
        for (i in 0 until 19) {
            val x = size.width * (i + 0.5f) / 19f
            drawCircle(waveColor, radius = 2.5.dp.toPx(), center = Offset(x, size.height / 2))
        }
    }
    Text(stringResource(R.string.audio_inactive), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(server.ifBlank { stringResource(R.string.no_server) },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    PrototypeNotice()
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(if (isChild) R.string.exit_child else R.string.exit_parent))
            }
            HorizontalDivider()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically) {
        MonitorAction(R.drawable.ui_volume, R.string.sound)
        MonitorAction(R.drawable.ui_camera, R.string.camera)
        MonitorAction(R.drawable.ui_mic, R.string.microphone)
        MonitorAction(R.drawable.ui_bell, R.string.alerts)
        IconButton(onClick = onSettings) {
            Icon(painterResource(R.drawable.ui_settings), stringResource(R.string.stream_settings))
        }
    }
        }
    }
}

@Composable
private fun MonitorAction(icon: Int, label: Int) {
    IconButton(onClick = {}, enabled = false) {
        Icon(painterResource(icon), stringResource(label))
    }
}

@Composable
private fun StreamSettingsSection() {
    Text(stringResource(R.string.stream_settings), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.stream_future), color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf(R.string.alert_threshold, R.string.video_quality, R.string.mic_sensitivity,
        R.string.night_mode, R.string.screen_timeout).forEach { item ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(item), Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.planned), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
}
