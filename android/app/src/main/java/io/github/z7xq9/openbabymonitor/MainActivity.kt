package io.github.z7xq9.openbabymonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.net.URI

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("monitor_settings", MODE_PRIVATE)
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFF85D8B9))
            } else {
                lightColorScheme(primary = Color(0xFF206B56))
            }
            MaterialTheme(colorScheme = colors) {
                MonitorApp(prefs.getString("server_url", "").orEmpty()) { value ->
                    prefs.edit().putString("server_url", value).apply()
                }
            }
        }
    }
}

private fun validServer(value: String): Boolean = try {
    val uri = URI(value)
    uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        (uri.port == -1 || uri.port in 1..65535)
} catch (_: Exception) { false }

@Composable
private fun MonitorApp(initialServer: String, onSave: (String) -> Unit) {
    var page by rememberSaveable { mutableStateOf("home") }
    var server by rememberSaveable { mutableStateOf(initialServer) }
    var draft by rememberSaveable { mutableStateOf(initialServer) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }

    fun openSettings() {
        draft = server
        saved = false
        invalid = false
        page = "settings"
    }

    BackHandler(enabled = page != "home") { page = "home" }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.prototype), style = MaterialTheme.typography.labelLarge)
            if (page != "home") {
                TextButton(onClick = { page = "home" }) { Text(stringResource(R.string.back)) }
            }
            when (page) {
                "home" -> {
                    Text(stringResource(R.string.welcome))
                    Button(onClick = { page = "child" }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.child))
                    }
                    Button(onClick = { page = "parent" }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.parent))
                    }
                    OutlinedButton(onClick = { openSettings() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings))
                    }
                }
                "settings" -> {
                    Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it; invalid = false; saved = false },
                        label = { Text(stringResource(R.string.server_url)) },
                        placeholder = { Text("https://monitor.example.org") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = invalid
                    )
                    Button(onClick = {
                        val value = draft.trim()
                        invalid = value.isNotEmpty() && !validServer(value)
                        if (!invalid) { server = value; onSave(value); saved = true }
                    }) { Text(stringResource(R.string.save)) }
                    if (invalid) Text(stringResource(R.string.invalid), color = MaterialTheme.colorScheme.error)
                    if (saved) Text(stringResource(R.string.saved))
                }
                else -> {
                    Text(stringResource(if (page == "child") R.string.child else R.string.parent),
                        style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.offline), color = MaterialTheme.colorScheme.error)
                    Text(server.ifBlank { stringResource(R.string.no_server) })
                    if (page == "child") Text(stringResource(R.string.share_note))
                    OutlinedButton(onClick = { openSettings() }) { Text(stringResource(R.string.settings)) }
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.not_ready), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
