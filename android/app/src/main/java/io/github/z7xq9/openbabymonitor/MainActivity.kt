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
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
                MonitorApp(prefs)
            }
        }
    }
}

@Composable
private fun MonitorApp(prefs: SharedPreferences) {
    val initialServer = prefs.getString("server_url", "").orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf("home") }
    var server by rememberSaveable { mutableStateOf(initialServer) }
    var draft by rememberSaveable { mutableStateOf(initialServer) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }

    var root by remember { mutableStateOf(prefs.getString("server_ca", null)?.takeIf {
        prefs.getString("server_ca_url", null) == initialServer
    }) }
    var expected by rememberSaveable { mutableStateOf("") }
    var pendingServer by rememberSaveable { mutableStateOf("") }
    var pendingFingerprint by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<HealthResult?>(null) }

    fun storeRoot(value: String?) {
        root = value
        prefs.edit().putString("server_ca", value)
            .putString("server_ca_url", if (value != null) server else null).apply()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val address = pendingServer
        val fingerprint = pendingFingerprint
        pendingServer = ""
        pendingFingerprint = ""
        if (uri != null && address == server && address == draft && validServer(address) &&
            fingerprint.matches(Regex("[0-9A-F]{64}"))) {
            busy = true
            result = null
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    runCatching {
                        require(uri.scheme == "content" || uri.scheme == "file")
                        val bytes = context.contentResolver.openInputStream(uri)?.use {
                            it.readBounded(65536)
                        } ?: error("No document")
                        verifiedRoot(bytes, fingerprint)
                    }
                }
                if (server == address && draft == address) {
                    imported.onSuccess {
                        storeRoot(it)
                        expected = ""
                        result = HealthResult(R.string.ca_imported, success = true)
                    }.onFailure {
                        result = HealthResult(if (it is FingerprintMismatch)
                            R.string.ca_mismatch else R.string.ca_invalid)
                    }
                }
                busy = false
            }
        }
    }

    fun openSettings() {
        draft = server
        saved = false
        invalid = false
        result = null
        expected = ""
        page = "settings"
    }

    BackHandler(enabled = page != "home") { if (!busy) page = "home" }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.prototype), style = MaterialTheme.typography.labelLarge)
            if (page != "home") {
                TextButton(onClick = { page = "home" }, enabled = !busy) { Text(stringResource(R.string.back)) }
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
                        onValueChange = { draft = it; invalid = false; saved = false; result = null },
                        enabled = !busy,
                        label = { Text(stringResource(R.string.server_url)) },
                        placeholder = { Text("https://monitor.example.org") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = invalid
                    )
                    Button(onClick = {
                        val value = draft.trim()
                        invalid = value.isNotEmpty() && !validServer(value)
                        if (!invalid) {
                            if (value != server) {
                                root = null
                                prefs.edit().remove("server_ca").remove("server_ca_url")
                                    .putString("server_url", value).apply()
                            } else {
                                prefs.edit().putString("server_url", value).apply()
                            }
                            server = value
                            draft = value
                            expected = ""
                            result = null
                            saved = true
                        }
                    }, enabled = !busy) { Text(stringResource(R.string.save)) }
                    if (invalid) Text(stringResource(R.string.invalid), color = MaterialTheme.colorScheme.error)
                    if (saved) Text(stringResource(R.string.saved))
                    val ready = validServer(server) && draft == server && !busy
                    HorizontalDivider()
                    Text(stringResource(R.string.ca_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(if (root == null) R.string.ca_default else R.string.ca_custom))
                    root?.let {
                        Text(storedFingerprint(it), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            storeRoot(null)
                            result = null
                        }, enabled = ready) { Text(stringResource(R.string.ca_remove)) }
                    }
                    Text(stringResource(R.string.ca_help), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = expected,
                        onValueChange = { expected = it.take(128); result = null },
                        label = { Text(stringResource(R.string.ca_fingerprint)) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = ready,
                        singleLine = true
                    )
                    OutlinedButton(onClick = {
                        pendingServer = server
                        pendingFingerprint = normalizedFingerprint(expected)
                        picker.launch(arrayOf("*/*"))
                    }, enabled = ready && normalizedFingerprint(expected).matches(Regex("[0-9A-F]{64}"))) {
                        Text(stringResource(R.string.ca_import))
                    }
                    HorizontalDivider()
                    Button(onClick = {
                        val address = server
                        val ca = root
                        busy = true
                        result = null
                        saved = false
                        scope.launch {
                            result = withContext(Dispatchers.IO) { testHealth(address, ca) }
                            busy = false
                        }
                    }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.health_test))
                    }
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Text(stringResource(R.string.working))
                    }
                    result?.let { status ->
                        val detail = status.detail
                        Text(
                            if (detail == null) stringResource(status.message)
                            else stringResource(status.message, detail),
                            color = if (status.success) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                        )
                    }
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
