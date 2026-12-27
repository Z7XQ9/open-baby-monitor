package io.github.z7xq9.openbabymonitor

import android.content.SharedPreferences
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.platform.LocalConfiguration
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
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
internal data class DemoViewer(
    val id: Int,
    val allowed: Boolean = true,
    // Legacy samples have no recorded creation time. Never invent one.
    val addedAt: Long? = null,
    val browser: Boolean = id % 2 == 0,
    val customName: String? = null
)

internal fun loadDemoViewers(prefs: SharedPreferences): List<DemoViewer> = runCatching {
    val raw = prefs.getString("demo_viewers", null)
    if (raw == null) listOf(DemoViewer(1), DemoViewer(2))
    else {
        val array = JSONArray(raw)
        (0 until array.length()).map {
            val item = array.getJSONObject(it)
            val id = item.getInt("id")
            DemoViewer(id, item.getBoolean("allowed"),
                item.optLong("addedAt", 0L).takeIf { time -> time > 0L },
                item.optBoolean("browser", id % 2 == 0),
                if (item.isNull("customName")) null else item.optString("customName").trim().take(60).ifBlank { null })
        }.distinctBy { it.id }
    }
}.getOrDefault(emptyList())

internal fun saveDemoViewers(prefs: SharedPreferences, viewers: List<DemoViewer>) {
    val array = JSONArray()
    viewers.forEach {
        array.put(JSONObject().put("id", it.id).put("allowed", it.allowed)
            .put("addedAt", it.addedAt ?: JSONObject.NULL).put("browser", it.browser)
            .put("customName", it.customName ?: JSONObject.NULL))
    }
    prefs.edit().putString("demo_viewers", array.toString()).apply()
}

@Composable
private fun viewerName(viewer: DemoViewer): String {
    val name = stringResource(if (!viewer.browser) R.string.viewer_phone_name else R.string.viewer_browser_name)
    return viewer.customName ?: if (viewer.id <= 2) name else "$name ${viewer.id}"
}

@Composable
internal fun ParentUnitsDemoCard(
    viewers: List<DemoViewer>,
    onAllowed: (Int, Boolean) -> Unit,
    onRename: (Int, String) -> Unit,
    landscape: Boolean = false,
    translucent: Boolean = false
) {
    val rowHeight = (64f * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
    var renameId by remember { mutableStateOf<Int?>(null) }
    OutlinedCard(
        modifier = if (landscape && !translucent) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = if (translucent) CardDefaults.outlinedCardColors(
            containerColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f),
            contentColor = androidx.compose.ui.graphics.Color.White
        ) else CardDefaults.outlinedCardColors()
    ) {
        Column(
            modifier = (if (landscape && !translucent) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .padding(if (landscape) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (landscape) 4.dp else 8.dp)
        ) {
            Text(stringResource(R.string.parent_units_title),
                style = if (landscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                maxLines = if (landscape) 2 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            if (!landscape || viewers.isEmpty()) {
                Text(stringResource(R.string.parent_units_empty), style = MaterialTheme.typography.bodySmall)
            }
            if (viewers.isNotEmpty()) {
                if (!landscape) {
                    HorizontalDivider()
                    Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val listModifier = when {
                    // In fullscreen use the remaining bounded height, but wrap
                    // short lists. The count and heading stay outside scrolling.
                    translucent -> Modifier.weight(1f, fill = false).fillMaxWidth()
                    landscape -> Modifier.weight(1f).fillMaxWidth()
                    else -> Modifier.fillMaxWidth().height(rowHeight * minOf(viewers.size, 4))
                }
                LazyColumn(listModifier) {
                    items(viewers, key = { it.id }) { viewer ->
                        Column(Modifier.fillMaxWidth().height(rowHeight)) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                ViewerDemoRow(viewer, onAllowed = { onAllowed(viewer.id, it) },
                                    onRename = { renameId = viewer.id }, compact = landscape)
                            }
                            if (viewer.id != viewers.last().id) HorizontalDivider()
                        }
                    }
                }
            } else if (landscape && !translucent) Spacer(Modifier.weight(1f))
            HorizontalDivider()
            Text(stringResource(R.string.viewer_total, viewers.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    viewers.firstOrNull { it.id == renameId }?.let { viewer ->
        RenameViewerDialog(viewer, onDismiss = { renameId = null },
            onSave = { name -> onRename(viewer.id, name); renameId = null })
    }
}

@Composable
private fun RenameViewerDialog(viewer: DemoViewer, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val initial = viewerName(viewer)
    var draft by remember(viewer.id) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_rename)) },
        text = {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it.take(60) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.viewer_name_label)) }
            )
        },
        confirmButton = {
            TextButton(enabled = draft.isNotBlank(), onClick = { onSave(draft.trim()) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
internal fun ParentUnitsManagement(viewers: List<DemoViewer>, onChange: (List<DemoViewer>) -> Unit) {
    var deleteId by remember { mutableStateOf<Int?>(null) }
    var renameId by remember { mutableStateOf<Int?>(null) }
    HorizontalDivider()
    Text(stringResource(R.string.viewer_manage), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.parent_units_demo), style = MaterialTheme.typography.bodySmall)
    viewers.forEachIndexed { index, viewer ->
        key(viewer.id) {
            OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(if (viewer.browser) R.drawable.ui_viewer_browser else R.drawable.ui_viewer_phone),
                            null, Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                Modifier.fillMaxWidth().clickable { renameId = viewer.id },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${index + 1}. ${viewerName(viewer)}",
                                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                Text("✎", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            Text(stringResource(if (viewer.browser) R.string.viewer_link_browser else R.string.viewer_link_phone),
                                style = MaterialTheme.typography.bodySmall)
                            val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
                            val date = viewer.addedAt?.let {
                                DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(it))
                            } ?: stringResource(R.string.viewer_date_unknown)
                            Text(stringResource(R.string.viewer_added_date, date),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(modifier = Modifier.weight(1f), enabled = index > 0,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            onClick = {
                                onChange(viewers.toMutableList().apply { add(index - 1, removeAt(index)) })
                            }) {
                            Text("↑", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.viewer_up), style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(modifier = Modifier.weight(1f), enabled = index < viewers.lastIndex,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            onClick = {
                                onChange(viewers.toMutableList().apply { add(index + 1, removeAt(index)) })
                            }) {
                            Text("↓", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.viewer_down), style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { deleteId = viewer.id },
                            modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text(stringResource(R.string.viewer_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = {
        val nextId = (viewers.maxOfOrNull { it.id } ?: 0) + 1
        onChange(viewers + DemoViewer(nextId, addedAt = System.currentTimeMillis()))
    }, enabled = viewers.size < 20, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.viewer_add_demo))
    }
    Text(stringResource(R.string.viewer_pairing_planned), style = MaterialTheme.typography.bodySmall)
    viewers.firstOrNull { it.id == renameId }?.let { viewer ->
        RenameViewerDialog(viewer, onDismiss = { renameId = null }, onSave = { name ->
            onChange(viewers.map { if (it.id == viewer.id) it.copy(customName = name) else it })
            renameId = null
        })
    }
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
private fun ViewerDemoRow(viewer: DemoViewer, onAllowed: (Boolean) -> Unit, onRename: () -> Unit,
    compact: Boolean = false) {
    var showInfo by remember { mutableStateOf(false) }
    val displayName = viewerName(viewer)
    val online = viewer.id % 2 == 1
    val allowed = viewer.allowed
    val type = if (!viewer.browser) R.string.viewer_phone_type else R.string.viewer_browser_type
    val icon = if (!viewer.browser) R.drawable.ui_viewer_phone else R.drawable.ui_viewer_browser
    val status = when {
        !allowed -> R.string.viewer_blocked
        online -> R.string.viewer_online
        else -> R.string.viewer_offline
    }
    val description = stringResource(status)
    val accessLabel = stringResource(R.string.viewer_access, displayName)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { showInfo = true },
            modifier = Modifier.size(if (compact) 40.dp else 48.dp)
                .semantics { contentDescription = description }) {
            SignalIcon(online = online && allowed, offline = !online || !allowed)
        }
        Icon(painterResource(icon), stringResource(type), Modifier.size(if (compact) 16.dp else 20.dp))
        Spacer(Modifier.width(if (compact) 3.dp else 8.dp))
        Column(Modifier.weight(1f)) {
            Text(displayName, modifier = Modifier.clickable(onClick = onRename),
                style = MaterialTheme.typography.bodyMedium,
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
