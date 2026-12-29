package io.github.z7xq9.openbabymonitor

import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class ParentAccess(val id: String, val allowed: Boolean)

internal data class ParentRoster(
    val units: List<ParentAccess> = emptyList(),
    val count: Int = 0,
    val loaded: Boolean = false,
    val error: Int? = null
)

@Composable
internal fun rememberParentRoster(server: String, root: String?, credential: PairingCredential?,
    visible: Boolean, lifecycle: Lifecycle, network: DeviceNetwork, refresh: Int): ParentRoster {
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var roster by remember(server, root, credential, visible, foreground, network, refresh) {
        mutableStateOf(ParentRoster())
    }
    LaunchedEffect(server, root, credential, visible, foreground, network, refresh) {
        if (!visible || !foreground || credential?.role != "child" || !validServer(server)) return@LaunchedEffect
        while (true) {
            roster = try {
                withContext(Dispatchers.IO) {
                    val result = requestPairing(server, root, "status", credential.token)
                    require(result.getString("role") == "child")
                    val array = result.optJSONArray("parent_units")
                    if (array == null) ParentRoster(error = R.string.roster_update_required)
                    else {
                        require(array.length() <= 100)
                        if ((0 until array.length()).any { !array.getJSONObject(it).has("allowed") }) {
                            ParentRoster(error = R.string.roster_update_required)
                        } else {
                            val units = (0 until array.length()).map {
                                val item = array.getJSONObject(it)
                                val id = item.getString("id")
                                require(id.matches(Regex("[0-9a-f]{32}")))
                                val allowed = item.get("allowed")
                                require(allowed is Boolean)
                                ParentAccess(id, allowed)
                            }.distinctBy { it.id }
                            val count = result.getInt("parents")
                            require(count >= units.size)
                            ParentRoster(units, count, loaded = true)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PairingHttpError) {
                ParentRoster(error = if (e.status == 401 || e.status == 403)
                    R.string.pair_denied else R.string.roster_failed)
            } catch (_: Exception) {
                ParentRoster(error = R.string.roster_failed)
            }
            delay(5_000)
        }
    }
    return roster
}

@Composable
internal fun RealParentUnitsCard(roster: ParentRoster, childEnrolled: Boolean,
    landscape: Boolean, translucent: Boolean, onAdd: () -> Unit,
    pending: Boolean, accessError: Boolean, onAllowed: (String, Boolean) -> Unit) {
    OutlinedCard(
        modifier = if (landscape && !translucent) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = if (translucent) CardDefaults.outlinedCardColors(
            containerColor = Color.Black.copy(alpha = 0.65f), contentColor = Color.White
        ) else CardDefaults.outlinedCardColors()
    ) {
        Column(
            (if (landscape && !translucent) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(if (landscape) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(stringResource(R.string.roster_title),
                style = if (landscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium)
            val contentModifier = when {
                landscape || translucent -> Modifier.weight(1f, fill = !translucent).fillMaxWidth()
                else -> Modifier.fillMaxWidth().heightIn(max = 224.dp)
            }
            LazyColumn(contentModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!childEnrolled) {
                    item { Text(stringResource(R.string.roster_enroll_first), style = MaterialTheme.typography.bodySmall) }
                } else if (roster.error != null) {
                    item { Text(stringResource(roster.error), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error) }
                } else if (!roster.loaded) {
                    item { Text(stringResource(R.string.working), style = MaterialTheme.typography.bodySmall) }
                } else if (roster.units.isEmpty()) {
                    item { Text(stringResource(R.string.parent_units_empty), style = MaterialTheme.typography.bodySmall) }
                } else {
                    items(roster.units, key = { it.id }) { unit ->
                        RealParentRow(unit, compact = landscape, pending = pending,
                            onAllowed = { onAllowed(unit.id, it) })
                        HorizontalDivider()
                    }
                }
                if (accessError) {
                    item { Text(stringResource(R.string.roster_access_failed),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
                if (roster.loaded && roster.count > roster.units.size) {
                    item { Text(stringResource(R.string.roster_limit), style = MaterialTheme.typography.labelSmall) }
                }
            }
            TextButton(onClick = onAdd, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                Text(stringResource(R.string.roster_add))
            }
            if (roster.loaded) Text(stringResource(R.string.pair_count, roster.count),
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun RealParentRow(unit: ParentAccess, compact: Boolean, pending: Boolean,
    onAllowed: (Boolean) -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    val name = stringResource(R.string.roster_parent, unit.id.takeLast(8).uppercase(java.util.Locale.ROOT))
    val description = stringResource(if (unit.allowed) R.string.roster_authorized else R.string.roster_paused)
    val accessLabel = stringResource(R.string.viewer_access, name)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { showInfo = true },
            modifier = Modifier.size(if (compact) 40.dp else 48.dp)
                .semantics { contentDescription = description }) {
            // Gray: presence unknown. Red crossed icon: access paused.
            SignalIcon(online = false, offline = !unit.allowed)
        }
        Icon(painterResource(R.drawable.ui_viewer_phone), null,
            Modifier.size(if (compact) 16.dp else 20.dp))
        Spacer(Modifier.width(if (compact) 3.dp else 8.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(description, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = unit.allowed, onCheckedChange = onAllowed, enabled = !pending,
            modifier = Modifier.semantics { contentDescription = accessLabel })
    }
    if (showInfo) {
        AlertDialog(onDismissRequest = { showInfo = false },
            title = { Text(name) },
            text = { Text(stringResource(if (unit.allowed) R.string.roster_authorized else R.string.roster_paused_detail)) },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) } })
    }
}

@Composable
internal fun ParentInviteDialog(server: String, root: String?, credential: PairingCredential,
    onDismiss: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var expired by remember { mutableStateOf(false) }
    LaunchedEffect(server, root, credential) {
        try {
            val started = SystemClock.elapsedRealtime()
            val response = withContext(Dispatchers.IO) {
                requestPairing(server, root, "invite", credential.token)
            }
            val value = response.getString("code")
            require(value.matches(Regex("[0-9a-f]{32}")))
            val seconds = response.getInt("expires_in")
            require(seconds in 1..600)
            code = value
            delay((seconds * 1000L - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(0L))
            expired = true
            code = ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.roster_add)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    error -> Text(stringResource(R.string.pair_failed))
                    expired -> Text(stringResource(R.string.roster_expired))
                    code.isEmpty() -> CircularProgressIndicator(Modifier.size(24.dp))
                    else -> {
                        SelectionContainer { Text(code, style = MaterialTheme.typography.bodyLarge) }
                        Text(stringResource(R.string.pair_expiry), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.roster_share_help), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = code.isNotEmpty(), onClick = {
                // Share the single-use invitation only, never the saved credential.
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, code)
                }
                try {
                    context.startActivity(Intent.createChooser(intent, context.getString(R.string.roster_share)))
                } catch (_: Exception) { error = true; code = "" }
            }) { Text(stringResource(R.string.roster_share)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
