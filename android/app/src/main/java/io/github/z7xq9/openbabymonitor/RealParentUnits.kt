package io.github.z7xq9.openbabymonitor

import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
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

internal data class ParentAccess(val id: String, val allowed: Boolean, val name: String? = null,
    val localPin: PeerPin? = null, val serverPresent: Boolean = true)

// Locally linked rows remain visible even if the relay hides them or is offline.
// Their switch is always derived from local permission, never a server reply.
internal fun rosterWithLocalPins(roster: ParentRoster, pins: List<PeerPin>): ParentRoster {
    val linked = pins.filter { it.parentId != null }.associateBy { requireNotNull(it.parentId) }
    val units = roster.units.map { unit ->
        linked[unit.id]?.let { pin ->
            unit.copy(allowed = pin.allowed, name = pin.label, localPin = pin)
        } ?: unit
    }.toMutableList()
    linked.forEach { (id, pin) ->
        if (units.none { it.id == id })
            units.add(ParentAccess(id, pin.allowed, pin.label, pin, serverPresent = false))
    }
    return roster.copy(units = units)
}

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
                        if ((0 until array.length()).any { !array.getJSONObject(it).has("allowed") || !array.getJSONObject(it).has("name") }) {
                            ParentRoster(error = R.string.roster_update_required)
                        } else {
                            val units = (0 until array.length()).map {
                                val item = array.getJSONObject(it)
                                val id = item.getString("id")
                                require(id.matches(Regex("[0-9a-f]{32}")))
                                val allowed = item.get("allowed")
                                require(allowed is Boolean)
                                val name = if (item.isNull("name")) null else item.getString("name").take(120)
                                ParentAccess(id, allowed, name)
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
    pending: Boolean, accessError: Boolean, onAllowed: (String, Boolean) -> Unit,
    onRename: (String, String) -> Unit, onRemove: (String) -> Unit,
    availablePins: List<PeerPin> = emptyList(),
    onLink: (String, String) -> Unit = { _, _ -> },
    management: Boolean = false) {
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
                else -> Modifier.fillMaxWidth().heightIn(max = if (management) 340.dp else 224.dp)
            }
            LazyColumn(contentModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!childEnrolled) {
                    item { Text(stringResource(R.string.roster_enroll_first), style = MaterialTheme.typography.bodySmall) }
                }
                if (childEnrolled && roster.error != null) {
                    item { Text(stringResource(roster.error), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error) }
                } else if (childEnrolled && !roster.loaded) {
                    item { Text(stringResource(R.string.working), style = MaterialTheme.typography.bodySmall) }
                }
                if (childEnrolled && roster.loaded && roster.units.isEmpty()) {
                    item { Text(stringResource(R.string.parent_units_empty), style = MaterialTheme.typography.bodySmall) }
                }
                if (childEnrolled) {
                    items(roster.units, key = { it.id }) { unit ->
                        Column {
                            RealParentRow(unit, compact = landscape, pending = pending,
                                onAllowed = { onAllowed(unit.id, it) },
                                onRename = { onRename(unit.id, it) }, onRemove = { onRemove(unit.id) },
                                availablePins = availablePins, onLink = { onLink(unit.id, it) })
                            if (management) {
                                // Same real roster in settings, with a clearly visible removal action.
                                var confirm by remember { mutableStateOf(false) }
                                TextButton(onClick = { confirm = true }, enabled = !pending) {
                                    Text(stringResource(R.string.roster_remove), color = MaterialTheme.colorScheme.error)
                                }
                                if (confirm) RemoveParentDialog(onDismiss = { confirm = false },
                                    onRemove = { confirm = false; onRemove(unit.id) })
                            }
                        }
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
    onAllowed: (Boolean) -> Unit, onRename: (String) -> Unit, onRemove: () -> Unit,
    availablePins: List<PeerPin>, onLink: (String) -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var choosePin by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<PeerPin?>(null) }
    val defaultName = stringResource(R.string.roster_parent, unit.id.takeLast(8).uppercase(java.util.Locale.ROOT))
    val name = unit.name ?: defaultName
    val description = stringResource(when {
        unit.localPin != null && unit.allowed -> R.string.roster_local_on
        unit.localPin != null -> R.string.roster_local_off
        unit.allowed -> R.string.roster_server_only_on
        else -> R.string.roster_server_only_off
    })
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
            Text(name, modifier = Modifier.clickable(enabled = !pending) { rename = true },
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(description)
                    if (unit.localPin != null) {
                        SelectionContainer { Text(unit.localPin.fingerprint.chunked(2).joinToString(":"),
                            style = MaterialTheme.typography.bodySmall) }
                        Text(stringResource(R.string.roster_local_detail))
                        if (!unit.serverPresent) Text(stringResource(R.string.roster_local_offline))
                    } else {
                        Text(stringResource(R.string.roster_unlinked_detail))
                        TextButton(enabled = !pending && unit.serverPresent && availablePins.isNotEmpty(),
                            onClick = { showInfo = false; choosePin = true }) {
                            Text(stringResource(R.string.roster_link))
                        }
                    }
                    TextButton(enabled = !pending, onClick = { showInfo = false; rename = true }) {
                        Text(stringResource(R.string.viewer_rename))
                    }
                    TextButton(enabled = !pending, onClick = { showInfo = false; remove = true }) {
                        Text(stringResource(R.string.roster_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) } })
    }
    if (choosePin) {
        AlertDialog(onDismissRequest = { choosePin = false },
            title = { Text(stringResource(R.string.roster_link)) },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.roster_link_help))
                    availablePins.forEach { pin ->
                        TextButton(onClick = { choosePin = false; candidate = pin }) {
                            Column {
                                Text(pin.label)
                                Text(pin.fingerprint.chunked(2).joinToString(":"),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosePin = false }) { Text(stringResource(R.string.close)) } })
    }
    candidate?.let { pin ->
        AlertDialog(onDismissRequest = { candidate = null },
            title = { Text(stringResource(R.string.roster_link)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name)
                    Text(pin.label)
                    SelectionContainer { Text(pin.fingerprint.chunked(2).joinToString(":")) }
                    Text(stringResource(R.string.roster_link_confirm))
                }
            },
            confirmButton = { TextButton(enabled = !pending, onClick = {
                candidate = null
                onLink(pin.fingerprint)
            }) { Text(stringResource(R.string.answer_yes)) } },
            dismissButton = { TextButton(onClick = { candidate = null }) { Text(stringResource(R.string.answer_no)) } })
    }
    if (rename) {
        var draft by remember { mutableStateOf(name.take(60)) }
        AlertDialog(onDismissRequest = { rename = false },
            title = { Text(stringResource(R.string.viewer_rename)) },
            text = { OutlinedTextField(value = draft, onValueChange = { draft = it.take(60) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.viewer_name_label)) }) },
            confirmButton = { TextButton(enabled = draft.isNotBlank() && !pending,
                onClick = { rename = false; onRename(draft.trim()) }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { rename = false }) { Text(stringResource(R.string.close)) } })
    }
    if (remove) RemoveParentDialog(onDismiss = { remove = false },
        onRemove = { remove = false; onRemove() })
}

@Composable
private fun RemoveParentDialog(onDismiss: () -> Unit, onRemove: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.roster_remove)) },
        text = { Text(stringResource(R.string.roster_remove_detail)) },
        confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.answer_yes)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.answer_no)) } })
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
