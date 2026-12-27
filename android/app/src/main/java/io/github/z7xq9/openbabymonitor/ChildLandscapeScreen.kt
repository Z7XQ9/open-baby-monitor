package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Camera starts at the left safe-area edge. The two titles share its horizontal
 * center; the camera tools are an overlay rather than a separate side rail.
 */
@Composable
internal fun ChildLandscapeScreen(
    network: DeviceNetwork,
    onNetwork: () -> Unit,
    cameraControls: @Composable () -> Unit,
    camera: @Composable () -> Unit,
    viewers: @Composable () -> Unit,
    modeControl: @Composable () -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        Modifier.fillMaxSize().padding(end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Measure the actual status button before assigning the height of the
        // two aligned cards. Keep the 4:3 preview even when an error expands.
        SubcomposeLayout(Modifier.weight(1f).fillMaxHeight()) { constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val gap = 6.dp.roundToPx()
            val titleHeight = minOf(30.dp.roundToPx(), h / 5)
            val homeHeight = minOf(44.dp.roundToPx(), h / 5)
            val reservedFooter = maxOf(homeHeight, 56.dp.roundToPx())
            val minListWidth = minOf(216.dp.roundToPx(), (w * 0.46f).toInt())
            val maxImageWidth = (w - minListWidth - gap).coerceAtLeast(0)
            val preferredImageWidth = minOf(maxImageWidth,
                ((h - titleHeight - reservedFooter - gap).coerceAtLeast(0) * 4f / 3f).toInt())
            val rightWidth = (w - preferredImageWidth - gap).coerceAtLeast(0)
            val footer = subcompose("mode", modeControl).single().measure(
                Constraints(minWidth = rightWidth, maxWidth = rightWidth,
                    maxHeight = (h / 2).coerceAtLeast(0))
            )
            val footerHeight = maxOf(homeHeight, footer.height)
            val cardHeight = minOf(
                (h - titleHeight - footerHeight - gap).coerceAtLeast(0),
                (preferredImageWidth * 3f / 4f).toInt()
            )
            val imageWidth = (cardHeight * 4f / 3f).toInt()
            val listX = imageWidth + gap
            val bottomY = titleHeight + cardHeight + gap
            val title = subcompose("title") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.child), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }.single().measure(Constraints.fixed(imageWidth, titleHeight))
            val preview = subcompose("preview") {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
                    camera()
                    val toolbarColors = MaterialTheme.colorScheme.copy(
                        primary = Color(0xFF85D8B9),
                        onSurface = Color(0xFFE0EEE7),
                        onSurfaceVariant = Color(0xFFC4D8CF)
                    )
                    MaterialTheme(colorScheme = toolbarColors) {
                        Row(
                            Modifier.align(Alignment.TopStart).fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val networkLabel = stringResource(R.string.network_settings_title)
                            Surface(shape = RoundedCornerShape(24.dp),
                                color = Color.Black.copy(alpha = 0.35f)) {
                                IconButton(onClick = onNetwork,
                                    modifier = Modifier.semantics { contentDescription = networkLabel }) {
                                    SignalIcon(online = false, offline = network == DeviceNetwork.OFFLINE)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(shape = RoundedCornerShape(24.dp),
                                color = Color.Black.copy(alpha = 0.35f)) {
                                Row { cameraControls() }
                            }
                        }
                    }
                }
            }.single().measure(Constraints.fixed(imageWidth, cardHeight))
            val list = subcompose("viewers", viewers).single().measure(
                Constraints.fixed(rightWidth, cardHeight)
            )
            val home = subcompose("home") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onHome, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }.single().measure(Constraints.fixed(imageWidth, homeHeight))
            layout(w, h) {
                title.placeRelative(0, 0)
                preview.placeRelative(0, titleHeight)
                list.placeRelative(listX, titleHeight)
                footer.placeRelative(listX, bottomY)
                home.placeRelative(0, h - homeHeight)
            }
        }
        LandscapeDock(onSettings)
    }
}

@Composable
private fun LandscapeDock(onSettings: () -> Unit) {
    val controls = listOf(
        R.drawable.ui_volume to R.string.sound,
        R.drawable.ui_mic to R.string.microphone,
        R.drawable.ui_camera to R.string.camera,
        R.drawable.ui_bell to R.string.alerts
    )
    Column(Modifier.width(52.dp).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        controls.forEach { (icon, label) ->
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconButton(onClick = {}, enabled = false) {
                    Icon(painterResource(icon), stringResource(label))
                }
            }
        }
        FloatingActionButton(
            onClick = onSettings, modifier = Modifier.size(52.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            Icon(painterResource(R.drawable.ui_settings), stringResource(R.string.global_settings))
        }
    }
}
