package io.github.z7xq9.openbabymonitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
    val returnHome = rememberUpdatedState(onHome)
    Row(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var dragY = 0f
            detectVerticalDragGestures(
                onDragStart = { dragY = 0f },
                onDragCancel = { dragY = 0f },
                onDragEnd = {
                    if (dragY >= 48.dp.toPx()) returnHome.value()
                    dragY = 0f
                },
                onVerticalDrag = { _, amount -> dragY += amount }
            )
        }.padding(end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Adaptive wide preview frame; future video fits its own aspect ratio.
        SubcomposeLayout(Modifier.weight(1f).fillMaxHeight()) { constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val gap = minOf(6.dp.roundToPx(), w)
            val titleHeight = minOf(30.dp.roundToPx(), h / 5)
            val homeHeight = minOf(44.dp.roundToPx(), h / 5)
            val contentWidth = (w - gap).coerceAtLeast(0)
            val listMinimum = minOf(210.dp.roundToPx(), (contentWidth * 0.39f).toInt())
            val imageWidth = minOf((contentWidth * 0.66f).toInt(),
                (contentWidth - listMinimum).coerceAtLeast(0))
            val rightWidth = contentWidth - imageWidth
            val footer = subcompose("mode", modeControl).single().measure(
                Constraints(minWidth = rightWidth, maxWidth = rightWidth,
                    maxHeight = (h / 2).coerceAtLeast(0))
            )
            val footerHeight = maxOf(homeHeight, footer.height)
            val cardHeight = (h - titleHeight - footerHeight - gap).coerceAtLeast(0)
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
                        val networkLabel = stringResource(R.string.network_settings_title)
                        Surface(
                            modifier = Modifier.align(Alignment.CenterStart)
                                .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Black.copy(alpha = 0.35f)
                        ) {
                            Column(
                                Modifier.verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                IconButton(onClick = onNetwork,
                                    modifier = Modifier.semantics { contentDescription = networkLabel }) {
                                    SignalIcon(online = false, offline = network == DeviceNetwork.OFFLINE)
                                }
                                cameraControls()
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
