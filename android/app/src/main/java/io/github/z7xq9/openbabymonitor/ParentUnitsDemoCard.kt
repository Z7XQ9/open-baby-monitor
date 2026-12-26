package io.github.z7xq9.openbabymonitor

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Local sample records only. These are never used as credentials or permissions.
internal data class DemoViewer(val id: Int, val allowed: Boolean = true)

internal fun loadDemoViewers(prefs: SharedPreferences): List<DemoViewer> = runCatching {
    val raw = prefs.getString("demo_viewers", null)
    if (raw == null) listOf(DemoViewer(1), DemoViewer(2))
    else {
        val array = JSONArray(raw)
        (0 until array.length()).map {
            val item = array.getJSONObject(it)
            DemoViewer(item.getInt("id"), item.getBoolean("allowed"))
        }.distinctBy { it.id }
    }
}.getOrDefault(emptyList())

internal fun saveDemoViewers(prefs: SharedPreferences, viewers: List<DemoViewer>) {
    val array = JSONArray()
    viewers.forEach { array.put(JSONObject().put("id", it.id).put("allowed", it.allowed)) }
    prefs.edit().putString("demo_viewers", array.toString()).apply()
}

@Composable
private fun viewerName(viewer: DemoViewer): String {
    val name = stringResource(if (viewer.id % 2 == 1) R.string.viewer_phone_name else R.string.viewer_browser_name)
    return if (viewer.id <= 2) name else "$name ${viewer.id}"
}

@Composable
internal fun ParentUnitsDemoCard(viewers: List<DemoViewer>, onAllowed: (Int, Boolean) -> Unit) {
    val rowHeight = (64f * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
    OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.parent_units_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.parent_units_empty), style = MaterialTheme.typography.bodySmall)
            if (viewers.isNotEmpty()) {
                HorizontalDivider()
                Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.fillMaxWidth().height(rowHeight * minOf(viewers.size, 4))) {
                    items(viewers, key = { it.id }) { viewer ->
                        Column(Modifier.fillMaxWidth().height(rowHeight)) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                ViewerDemoRow(viewer, onAllowed = { onAllowed(viewer.id, it) })
                            }
                            if (viewer.id != viewers.last().id) HorizontalDivider()
                        }
                    }
                }
                if (viewers.size > 4) Text(stringResource(R.string.viewer_scroll_hint, viewers.size),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun ParentUnitsManagement(viewers: List<DemoViewer>, onChange: (List<DemoViewer>) -> Unit) {
    var deleteId by remember { mutableStateOf<Int?>(null) }
    HorizontalDivider()
    Text(stringResource(R.string.viewer_manage), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.bodySmall)
    viewers.forEachIndexed { index, viewer ->
        key(viewer.id) {
            Column {
                Text(viewerName(viewer), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = index > 0, onClick = {
                        onChange(viewers.toMutableList().apply { add(index - 1, removeAt(index)) })
                    }) { Text(stringResource(R.string.viewer_up)) }
                    TextButton(enabled = index < viewers.lastIndex, onClick = {
                        onChange(viewers.toMutableList().apply { add(index + 1, removeAt(index)) })
                    }) { Text(stringResource(R.string.viewer_down)) }
                    TextButton(onClick = { deleteId = viewer.id }) {
                        Text(stringResource(R.string.viewer_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = {
        val nextId = (viewers.maxOfOrNull { it.id } ?: 0) + 1
        onChange(viewers + DemoViewer(nextId))
    }, enabled = viewers.size < 20, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.viewer_add_demo))
    }
    Text(stringResource(R.string.viewer_pairing_planned), style = MaterialTheme.typography.bodySmall)
    val pending = viewers.firstOrNull { it.id == deleteId }
    if (pending != null) {
        AlertDialog(onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.viewer_delete_confirm, viewerName(pending))) },
            text = { Text(stringResource(R.string.viewer_delete_detail)) },
            confirmButton = { TextButton(onClick = {
                onChange(viewers.filterNot { it.id == pending.id })
                deleteId = null
            }) { Text(stringResource(R.string.answer_yes)) } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(stringResource(R.string.answer_no)) } })
    }
}

@Composable
private fun ViewerDemoRow(viewer: DemoViewer, onAllowed: (Boolean) -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    val displayName = viewerName(viewer)
    val online = viewer.id % 2 == 1
    val allowed = viewer.allowed
    val type = if (viewer.id % 2 == 1) R.string.viewer_phone_type else R.string.viewer_browser_type
    val icon = if (viewer.id % 2 == 1) R.drawable.ui_viewer_phone else R.drawable.ui_viewer_browser
    val status = when {
        !allowed -> R.string.viewer_blocked
        online -> R.string.viewer_online
        else -> R.string.viewer_offline
    }
    val description = stringResource(status)
    val accessLabel = stringResource(R.string.viewer_access, displayName)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { showInfo = true },
            modifier = Modifier.semantics { contentDescription = description }) {
            SignalIcon(online = online && allowed, offline = !online || !allowed)
        }
        Icon(painterResource(icon), stringResource(type), Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(displayName, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(description, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = allowed, onCheckedChange = onAllowed,
            modifier = Modifier.semantics { contentDescription = accessLabel })
    }
    if (showInfo) {
        AlertDialog(onDismissRequest = { showInfo = false },
            title = { Text(displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(description)
                    Text(stringResource(when {
                        !allowed -> R.string.viewer_blocked_detail
                        online -> R.string.viewer_online_detail
                        else -> R.string.viewer_offline_detail
                    }))
                    Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.close)) } })
    }
}
