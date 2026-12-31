package io.github.z7xq9.openbabymonitor

import android.os.Bundle
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val choice = newBase.getSharedPreferences("monitor_settings", Context.MODE_PRIVATE)
            .getString("app_language", "system")
        val localized = if (choice == "cs" || choice == "en") {
            val locale = Locale.forLanguageTag(choice)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            newBase.createConfigurationContext(config)
        } else newBase
        super.attachBaseContext(localized)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("monitor_settings", MODE_PRIVATE)
        setContent {
            val colors = if (isSystemInDarkTheme()) {
                darkColorScheme(primary = Color(0xFF85D8B9), onPrimary = Color(0xFF103C31),
                    background = Color(0xFF151719), surface = Color(0xFF151719),
                    surfaceVariant = Color(0xFF252E2B), onSurfaceVariant = Color(0xFFC0CFC8))
            } else {
                lightColorScheme(primary = Color(0xFF206B56), onPrimary = Color.White,
                    background = Color(0xFFFAFBFA), surface = Color(0xFFFAFBFA),
                    surfaceVariant = Color(0xFFE7EFEA), onSurfaceVariant = Color(0xFF44564E))
            }
            MaterialTheme(colorScheme = colors) {
                MonitorApp(prefs, window, lifecycle) { recreate() }
            }
        }
    }
}

@Composable
private fun MonitorApp(prefs: SharedPreferences, window: Window, lifecycle: Lifecycle, onLanguageChanged: () -> Unit) {
    val initialServer = prefs.getString("server_url", "").orEmpty()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var identityAttempt by remember { mutableStateOf(0) }
    val identityState = rememberDeviceIdentity(identityAttempt)
    var page by rememberSaveable { mutableStateOf("home") }
    var serverReturn by rememberSaveable { mutableStateOf("home") }
    val pager = rememberPagerState(initialPage = 1) { 3 }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var fullScreenViewers by rememberSaveable { mutableStateOf(false) }
    var parentFullScreen by rememberSaveable { mutableStateOf(false) }
    var parentDetails by remember { mutableStateOf(false) }
    // Explicit, nonpersistent preview values only, never local phone telemetry.
    var remoteSample by remember { mutableStateOf(RemoteMonitorSample.NONE) }
    var remoteFront by remember { mutableStateOf(false) }
    var remoteTorch by remember { mutableStateOf(false) }
    var remoteTorchConfirm by remember { mutableStateOf(false) }
    var remoteTorchDontAsk by remember { mutableStateOf(false) }
    var skipRemoteTorchWarning by remember { mutableStateOf(prefs.getBoolean("skip_remote_torch_warning", false)) }
    fun toggleRemoteTorch() {
        when {
            remoteSample == RemoteMonitorSample.NONE -> parentDetails = true
            remoteTorch -> remoteTorch = false
            remoteFront && !skipRemoteTorchWarning -> {
                remoteTorchDontAsk = false
                remoteTorchConfirm = true
            }
            else -> remoteTorch = true
        }
    }
    val remoteTorchControl: @Composable () -> Unit = {
        RemoteTorchButton(
            hasSample = remoteSample != RemoteMonitorSample.NONE,
            torch = remoteTorch,
            onClick = { toggleRemoteTorch() }
        )
    }
    fun openFullScreen(parent: Boolean = false) {
        fullScreenViewers = false
        parentFullScreen = parent
        fullScreen = true
    }
    fun closeFullScreen() {
        fullScreenViewers = false
        parentFullScreen = false
        fullScreen = false
    }
    val immersive = fullScreen && page == "home"
    DisposableEffect(window, immersive) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val oldBehavior = controller.systemBarsBehavior
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (immersive) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = oldBehavior
            }
        }
    }
    // UI demonstration only. Never persist or interpret this as a live media session.
    var demoActive by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    val connection = rememberDeviceConnection()
    val network = connection.network
    val networkProblem = when (network) {
        DeviceNetwork.OFFLINE -> R.string.network_offline
        DeviceNetwork.UNKNOWN -> R.string.network_unknown
        else -> null
    }
    var networkDialog by remember { mutableStateOf(false) }
    var meteredDialog by remember { mutableStateOf(false) }
    var skipMeteredWarning by remember { mutableStateOf(prefs.getBoolean("skip_metered_warning", false)) }
    var audioTest by remember { mutableStateOf(false) }
    var bassTest by remember { mutableStateOf(0f) }
    var midTest by remember { mutableStateOf(0f) }
    var trebleTest by remember { mutableStateOf(0f) }
    var missingServerExpanded by remember { mutableStateOf(false) }
    val hasRear = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA) }
    val hasFront = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT) }
    val hasFlash = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) }
    var frontCamera by rememberSaveable { mutableStateOf(!hasRear && hasFront) }
    var torchDemo by remember { mutableStateOf(false) }
    var confirmCamera by remember { mutableStateOf(false) }
    var skipCameraConfirmation by remember { mutableStateOf(prefs.getBoolean("skip_camera_confirmation", false)) }
    var dontAskAgain by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var demoFault by remember { mutableStateOf(DemoFault.NONE) }
    var faultExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(network) {
        if (networkProblem != null) {
            demoActive = false
            torchDemo = false
            confirmStop = false
            meteredDialog = false
        } else if (demoFault == DemoFault.NONE) {
            faultExpanded = false
        }
    }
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

    // Only the configured HTTPS server is checked; this is not a paired
    // session or proof that the remote baby monitor is connected.
    val parentVisible = page == "home" &&
        (if (fullScreen) parentFullScreen else pager.settledPage == 0)
    var parentServerStatus by remember(server, root, network, parentVisible) {
        mutableStateOf(if (validServer(server)) ParentServerStatus.CHECKING else ParentServerStatus.NOT_CONFIGURED)
    }
    LaunchedEffect(server, root, network, parentVisible) {
        if (parentVisible && validServer(server)) {
            val address = server
            val ca = root
            while (true) {
                val health = withContext(Dispatchers.IO) { testHealth(address, ca) }
                parentServerStatus = if (health.success) ParentServerStatus.REACHABLE else ParentServerStatus.UNREACHABLE
                delay(30_000L)
            }
        }
    }

    fun storeRoot(value: String?) {
        if (root != value) clearPairing(prefs)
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

    fun openServerSettings(from: String) {
        serverReturn = from
        draft = server
        saved = false
        invalid = false
        result = null
        expected = ""
        missingServerExpanded = false
        page = "server"
    }

    fun switchCamera() {
        if (hasFront && hasRear) {
            frontCamera = !frontCamera
            torchDemo = false
        }
    }

    fun navigateTo(index: Int) {
        scope.launch { pager.animateScrollToPage(index) }
    }

    val cameraStatus = if (!hasFront && !hasRear) R.string.camera_missing
        else if (frontCamera) R.string.camera_front else R.string.camera_rear
    val spectrum = if (audioTest) demoSpectrum(bassTest, midTest, trebleTest) else null
    val cameraTools: @Composable () -> Unit = {
        CameraDemoControls(
            front = frontCamera, torch = torchDemo,
            canSwitch = hasFront && hasRear,
            canUseTorch = hasFlash && hasRear && !frontCamera,
            onSwitch = {
                if (skipCameraConfirmation) switchCamera()
                else {
                    dontAskAgain = false
                    confirmCamera = true
                }
            },
            onTorch = { torchDemo = !torchDemo }
        )
    }
    val childVisible = page == "home" &&
        (if (fullScreen) !parentFullScreen else pager.settledPage == 2)
    var credentialVersion by remember { mutableStateOf(0) }
    var pinVersion by remember { mutableStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed.startsWith("pair_")) credentialVersion++
            if (changed == null || changed.startsWith("peer_")) pinVersion++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val pairing = remember(server, root, page, credentialVersion) { readCredential(prefs, server, root) }
    var rosterRefresh by remember(server, root, pairing) { mutableStateOf(0) }
    var accessPending by remember(server, root, pairing) { mutableStateOf(false) }
    var accessError by remember(server, root, pairing) { mutableStateOf(false) }
    val managementVisible = page == "global" && pairing?.role == "child"
    val serverRoster = rememberParentRoster(server, root, pairing, childVisible || managementVisible, lifecycle, network, rosterRefresh)
    val ownFingerprint = identityState.report?.fingerprint?.let(::normalizedFingerprint)
    val localPins = remember(server, root, pairing, ownFingerprint, pinVersion) {
        runCatching { currentChildPins(prefs, server, root, pairing, ownFingerprint) }.getOrDefault(emptyList())
    }
    val roster = rosterWithLocalPins(serverRoster, localPins)
    val availablePins = localPins.filter { it.parentId == null }
    fun changeLocal(change: (List<PeerPin>) -> List<PeerPin>): Boolean {
        val ok = editChildPins(prefs, server, root, pairing, ownFingerprint, change)
        if (!ok) accessError = true
        return ok
    }
    fun linkParent(id: String, fingerprint: String) {
        if (accessPending || !serverRoster.loaded || serverRoster.units.none { it.id == id }) return
        accessError = false
        changeLocal { pins ->
            require(pins.none { it.parentId == id })
            require(pins.any { it.fingerprint == fingerprint && it.parentId == null })
            // Linking is not an implicit authorization grant.
            pins.map { if (it.fingerprint == fingerprint) it.copy(parentId = id, allowed = false) else it }
        }
    }
    fun changeParent(action: String, payload: org.json.JSONObject) {
        val auth = pairing ?: return
        if (auth.role != "child" || accessPending) return
        val address = server
        val ca = root
        accessPending = true
        accessError = false
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    requestPairing(address, ca, action, auth.token, payload = payload)
                }
                require(response.getString("id") == payload.getString("id"))
                if (action == "parent-access") require(response.getBoolean("allowed") == payload.getBoolean("allowed"))
                else require(response.getBoolean("ok") && response.getString("action") == payload.getString("action"))
                rosterRefresh++
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                accessError = true
                rosterRefresh++
            } finally {
                accessPending = false
            }
        }
    }
    // Explicit, user-confirmed association from the audio setup. Neither a
    // server ID nor a server response may select a fingerprint or grant it.
    fun prepareAudioPeer(id: String, fingerprint: String): Boolean {
        if (accessPending || !serverRoster.loaded || serverRoster.units.none { it.id == id }) {
            accessError = true
            return false
        }
        accessError = false
        if (!changeLocal { pins ->
                require(pins.any { it.fingerprint == fingerprint })
                require(pins.none { it.parentId == id && it.fingerprint != fingerprint })
                pins.map {
                    if (it.fingerprint == fingerprint) it.copy(parentId = id, allowed = true) else it
                }
            }) return false
        // Same local-first policy as the roster switch. A server failure
        // cannot undo the explicit local decision or silently grant access.
        changeParent("parent-access", org.json.JSONObject().put("id", id).put("allowed", true))
        return true
    }
    fun setAccess(id: String, allowed: Boolean) {
        if (accessPending) return
        if (localPins.any { it.parentId == id } &&
            !changeLocal { pins ->
                require(pins.any { it.parentId == id })
                pins.map { if (it.parentId == id) it.copy(allowed = allowed) else it }
            }) return
        changeParent("parent-access", org.json.JSONObject().put("id", id).put("allowed", allowed))
    }
    fun renameParent(id: String, name: String) {
        if (accessPending) return
        if (localPins.any { it.parentId == id } &&
            !changeLocal { pins -> pins.map { if (it.parentId == id) it.copy(label = name) else it } }) return
        changeParent("parent-manage", org.json.JSONObject().put("id", id).put("action", "rename").put("name", name))
    }
    fun removeParent(id: String) {
        if (accessPending) return
        if (localPins.any { it.parentId == id } &&
            !changeLocal { pins -> pins.filterNot { it.parentId == id } }) return
        changeParent("parent-manage", org.json.JSONObject().put("id", id).put("action", "remove"))
    }
    var showInvite by remember(server, root, pairing) { mutableStateOf(false) }
    val viewerList: @Composable (Boolean) -> Unit = { compact ->
        RealParentUnitsCard(
            roster = roster,
            childEnrolled = pairing?.role == "child",
            landscape = compact,
            translucent = fullScreen,
            pending = accessPending,
            accessError = accessError,
            onAllowed = ::setAccess,
            onRename = ::renameParent,
            onRemove = ::removeParent,
            availablePins = availablePins, onLink = ::linkParent,
            onAdd = {
                if (pairing?.role == "child") showInvite = true
                else page = "global"
            }
        )
    }
    if (showInvite && (childVisible || managementVisible) && pairing?.role == "child") {
        ParentInviteDialog(server, root, pairing, onDismiss = { showInvite = false })
    }
    fun startDemo(acceptedMetered: Boolean = false) {
        // Recheck the active connection at the moment of starting, including
        // after the warning dialog. Acknowledgment is not a connection test.
        val current = readDeviceConnection(context)
        when {
            current.network == DeviceNetwork.OFFLINE || current.network == DeviceNetwork.UNKNOWN ->
                networkDialog = true
            demoFault != DemoFault.NONE -> {
                if (fullScreen) fullScreenViewers = false
                faultExpanded = true
            }
            !validServer(server) -> {
                if (fullScreen) fullScreenViewers = false
                missingServerExpanded = true
            }
            current.mayBeMetered && !skipMeteredWarning && !acceptedMetered -> meteredDialog = true
            else -> demoActive = true
        }
    }

    val modeControl: @Composable (Boolean) -> Unit = { compact ->
        BabyModeDemoControl(
            active = demoActive,
            fault = demoFault,
            expanded = if (networkProblem != null || demoFault != DemoFault.NONE) faultExpanded else missingServerExpanded,
            networkProblem = networkProblem,
            missingServer = !validServer(server),
            onNetworkSettings = { networkDialog = true },
            compact = compact,
            translucent = fullScreen,
            onServerSettings = { openServerSettings("home") },
            onToggle = {
                when {
                    networkProblem != null || demoFault != DemoFault.NONE -> {
                        if (fullScreen && !faultExpanded) {
                            fullScreenViewers = false
                            missingServerExpanded = false
                        }
                        faultExpanded = !faultExpanded
                    }
                    demoActive -> confirmStop = true
                    !validServer(server) -> {
                        if (fullScreen && !missingServerExpanded) {
                            fullScreenViewers = false
                            faultExpanded = false
                        }
                        missingServerExpanded = !missingServerExpanded
                    }
                    else -> startDemo()
                }
            }
        )
    }

    fun goBack() {
        if (busy) return
        when (page) {
            "server" -> page = serverReturn
            "global" -> page = "home"
            else -> navigateTo(1)
        }
    }

    if (parentDetails) {
        RemoteMonitorDetails(
            sample = remoteSample,
            front = remoteFront,
            onSample = {
                if (remoteSample != it) {
                    remoteTorch = false
                    remoteFront = false
                    remoteTorchConfirm = false
                }
                remoteSample = it
            },
            onFront = {
                remoteFront = it
                remoteTorch = false
                remoteTorchConfirm = false
            },
            onDismiss = { parentDetails = false }
        )
    }

    if (remoteTorchConfirm) {
        BabyStopConfirmation(
            title = R.string.remote_torch_front_title,
            detail = R.string.remote_torch_front_detail,
            extraContent = {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = remoteTorchDontAsk, onCheckedChange = { remoteTorchDontAsk = it })
                    TextButton(onClick = { remoteTorchDontAsk = !remoteTorchDontAsk }) {
                        Text(stringResource(R.string.camera_dont_ask))
                    }
                }
            },
            onConfirm = {
                remoteTorchConfirm = false
                if (remoteSample != RemoteMonitorSample.NONE) {
                    if (remoteTorchDontAsk) {
                        skipRemoteTorchWarning = true
                        prefs.edit().putBoolean("skip_remote_torch_warning", true).apply()
                    }
                    remoteTorch = true
                }
                remoteTorchDontAsk = false
            },
            onDismiss = {
                remoteTorchConfirm = false
                remoteTorchDontAsk = false
            }
        )
    }

    BackHandler(enabled = page != "home" || fullScreen || pager.currentPage != 1 || faultExpanded || missingServerExpanded) {
        if (page == "home" && fullScreen && parentFullScreen) closeFullScreen()
        else if (page == "home" && faultExpanded) faultExpanded = false
        else if (page == "home" && missingServerExpanded) missingServerExpanded = false
        else if (page == "home" && fullScreen && fullScreenViewers) fullScreenViewers = false
        else if (page == "home" && fullScreen) closeFullScreen()
        else goBack()
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // In parent landscape fullscreen, only the controls respect safe
        // insets. The image may extend behind cutouts and transient system bars.
        Box(Modifier.fillMaxSize()
            .then(if (page == "home" && fullScreen && parentFullScreen && landscape)
                Modifier else Modifier.safeDrawingPadding())
            .imePadding()) {
            if (page == "home" && fullScreen && parentFullScreen) {
                ParentFullScreenCamera(
                    sample = remoteSample,
                    serverStatus = parentServerStatus,
                    onServer = { openServerSettings("home") },
                    torchControl = remoteTorchControl,
                    onDetails = { parentDetails = true },
                    onExit = { closeFullScreen() },
                    onStop = { closeFullScreen(); navigateTo(1) },
                    landscape = landscape,
                    onSettings = { page = "global" }
                )
            } else if (page == "home" && fullScreen) {
                FullScreenCamera(
                    spectrum = spectrum,
                    cameraStatus = cameraStatus,
                    torchPreview = torchDemo,
                    cameraControls = cameraTools,
                    viewerCount = roster.count,
                    viewersExpanded = fullScreenViewers,
                    onToggleViewers = {
                        if (!fullScreenViewers) {
                            faultExpanded = false
                            missingServerExpanded = false
                        }
                        fullScreenViewers = !fullScreenViewers
                    },
                    viewers = { viewerList(true) },
                    modeControl = { modeControl(true) },
                    onExit = { closeFullScreen() }
                )
            } else if (page == "home") {
                // The header and dock are siblings of the pager, so neither moves
                // with a page. Their animations share the pager's fractional position.
                val position = (pager.currentPage + pager.currentPageOffsetFraction)
                    .coerceIn(0f, 2f)
                // The landscape pager moves vertically; index 1 is reached
                // from the child page (index 2) by dragging down.
                val pageContent: @Composable (Int) -> Unit = { index ->
                    if (landscape && index == 0) {
                        ParentLandscapeScreen(
                            sample = remoteSample,
                            serverStatus = parentServerStatus,
                            onServer = { openServerSettings("home") },
                            torchControl = remoteTorchControl,
                            onDetails = { parentDetails = true },
                            onFullScreen = { openFullScreen(parent = true) },
                            onStop = { navigateTo(1) },
                            onSettings = { page = "global" }
                        )
                    } else if (landscape && index == 1) {
                        HomeLandscapeScreen(
                            onChild = { navigateTo(2) },
                            onParent = { navigateTo(0) },
                            onServer = { openServerSettings("home") },
                            onSettings = { page = "global" },
                            modeControl = { modeControl(true) }
                        )
                    } else if (landscape && index == 2) {
                        ChildLandscapeScreen(
                            cameraControls = cameraTools,
                            camera = {
                                CameraPreview(
                                    modifier = Modifier.fillMaxSize(),
                                    audioOverlay = true,
                                    audioSpectrum = spectrum,
                                    cameraStatus = cameraStatus,
                                    torchPreview = torchDemo,
                                    toolbarInset = true,
                                    onFullScreen = { openFullScreen() }
                                )
                            },
                            viewers = { viewerList(true) },
                            modeControl = { modeControl(true) },
                            onHome = { navigateTo(1) },
                            onSettings = { page = "global" }
                        )
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            if (landscape) RoleHeader(position = index.toFloat(), onSelect = { navigateTo(it) })
                            Column(
                                Modifier.weight(1f).fillMaxWidth()
                                    .then(if (index == 0 && !landscape) Modifier
                                        else Modifier.verticalScroll(rememberScrollState()))
                                    .padding(
                                        start = 20.dp, end = 20.dp,
                                        top = if (index == 2 && !landscape) 4.dp else 16.dp,
                                        bottom = 16.dp
                                    ),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (index == 0) {
                                    ParentMonitorScreen(
                                        server = server,
                                        sample = remoteSample,
                                        expandPreview = !landscape,
                                        serverStatus = parentServerStatus,
                                        onServer = { openServerSettings("home") },
                                        torchControl = remoteTorchControl,
                                        onDetails = { parentDetails = true },
                                        onFullScreen = { openFullScreen(parent = true) }
                                    )
                                } else if (index == 1) {
                                    HomeScreen(
                                        onChild = { navigateTo(2) },
                                        onParent = { navigateTo(0) },
                                        onServer = { openServerSettings("home") }
                                    )
                                } else {
                                    MonitorScreen(
                                        server = server,
                                        network = network,
                                        audioOverlay = true,
                                        audioSpectrum = if (index == 2) spectrum else null,
                                        onNetwork = { networkDialog = true },
                                        showLocalNetwork = index == 0,
                                        viewers = if (index == 2) { { viewerList(false) } } else null,
                                        cameraStatus = if (index == 2) cameraStatus else null,
                                        torchPreview = index == 2 && torchDemo,
                                        cameraControls = if (index == 2) cameraTools else null,
                                        onFullScreen = if (index == 2) { { openFullScreen() } } else null
                                    )
                                }
                            }
                            if (index == 0) {
                                OutlinedButton(
                                    onClick = { navigateTo(1) },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(stringResource(R.string.exit_parent))
                                }
                            } else {
                                modeControl(false)
                            }
                            if (landscape) MonitorDock(position = index.toFloat(), compact = true,
                                onSettings = { page = "global" })
                        }
                    }
                }
                if (landscape) {
                    VerticalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        reverseLayout = false,
                        // Landscape direction is controlled exclusively by the
                        // page gesture handlers, not by the pager's scrolling.
                        userScrollEnabled = false
                    ) { index ->
                        if (index == 0) {
                            Box(Modifier.fillMaxSize().landscapeParentReturnGesture(
                                onReturn = { navigateTo(1) }
                            )) {
                                pageContent(index)
                            }
                        } else {
                            pageContent(index)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        RoleHeader(position = position, onSelect = { navigateTo(it) })
                        HorizontalPager(state = pager,
                            modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                            pageContent(index)
                        }
                        MonitorDock(position = position, onSettings = { page = "global" })
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TextButton(onClick = { goBack() }, enabled = !busy) {
                        Text(stringResource(R.string.back))
                    }
                    when (page) {
                        "global" -> {
                            GlobalSettingsScreen(
                            language = prefs.getString("app_language", "system") ?: "system",
                            includeStream = pager.currentPage != 1,
                            onLanguage = { choice ->
                                if (choice != prefs.getString("app_language", "system")) {
                                    prefs.edit().putString("app_language", choice).apply()
                                    onLanguageChanged()
                                }
                            },
                            onServer = { openServerSettings("global") }
                        )
                            BackgroundAudioStatus(parentConfigured = pairing?.role == "parent")
                            PairingPanel(prefs = prefs, server = server, root = root)
                            DeviceIdentityPanel(identityState, onTest = { identityAttempt++ })
                            PeerIdentityPanel(prefs, pairing, identityState, server, root, lifecycle,
                                audioRoster = serverRoster, audioAccessPending = accessPending,
                                onPrepareAudio = ::prepareAudioPeer)
                            if (managementVisible) {
                                HorizontalDivider()
                                RealParentUnitsCard(roster = roster, childEnrolled = true,
                                    landscape = false, translucent = false,
                                    onAdd = { showInvite = true }, pending = accessPending,
                                    accessError = accessError, onAllowed = ::setAccess,
                                    onRename = ::renameParent, onRemove = ::removeParent,
                                    availablePins = availablePins, onLink = ::linkParent, management = true)
                            }
                            HorizontalDivider()
                            DisplayPreferences(
                                cameraConfirmation = !skipCameraConfirmation,
                                onCameraConfirmation = { enabled ->
                                    skipCameraConfirmation = !enabled
                                    prefs.edit().putBoolean("skip_camera_confirmation", !enabled).apply()
                                }
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(stringResource(R.string.metered_warning_setting), Modifier.weight(1f))
                                Switch(checked = !skipMeteredWarning, onCheckedChange = { enabled ->
                                    skipMeteredWarning = !enabled
                                    prefs.edit().putBoolean("skip_metered_warning", !enabled).apply()
                                })
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(stringResource(R.string.remote_torch_warning_setting), Modifier.weight(1f))
                                Switch(checked = !skipRemoteTorchWarning, onCheckedChange = { enabled ->
                                    skipRemoteTorchWarning = !enabled
                                    prefs.edit().putBoolean("skip_remote_torch_warning", !enabled).apply()
                                })
                            }
                            HorizontalDivider()
                            Text(stringResource(R.string.audio_test_title), style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(stringResource(R.string.audio_test_enable), Modifier.weight(1f))
                                Switch(checked = audioTest, onCheckedChange = { audioTest = it })
                            }
                            if (audioTest) {
                                Text(stringResource(R.string.spectrum_bass, (bassTest * 100).toInt()))
                                Slider(value = bassTest, onValueChange = { bassTest = it })
                                Text(stringResource(R.string.spectrum_mid, (midTest * 100).toInt()))
                                Slider(value = midTest, onValueChange = { midTest = it })
                                Text(stringResource(R.string.spectrum_treble, (trebleTest * 100).toInt()))
                                Slider(value = trebleTest, onValueChange = { trebleTest = it })
                            }
                            DemoFaultSettings(selected = demoFault, onSelect = { fault ->
                                if (fault != demoFault) {
                                    demoFault = fault
                                    faultExpanded = false
                                    confirmStop = false
                                    // Simulated failure never leaves an apparently healthy demo.
                                    demoActive = false
                                    torchDemo = false
                                }
                            })
                        }
                "server" -> {
                    Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
                    ServerDiscoveryPanel(lifecycle = lifecycle, enabled = !busy, onSelect = { address ->
                        draft = address
                        invalid = false
                        saved = false
                        result = null
                    })
                    HorizontalDivider()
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
                                clearPairing(prefs)
                                root = null
                                prefs.edit().remove("server_ca").remove("server_ca_url")
                                    .putString("server_url", value).apply()
                            } else {
                                prefs.edit().putString("server_url", value).apply()
                            }
                            if (value != server) {
                                demoActive = false
                                torchDemo = false
                                confirmStop = false
                                missingServerExpanded = false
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
                        else -> Text(stringResource(R.string.not_ready))
                    }
                }
            }
        }
    }
    if (confirmStop && demoActive) {
        BabyStopConfirmation(
            onConfirm = {
                confirmStop = false
                demoActive = false
                torchDemo = false
            },
            onDismiss = { confirmStop = false }
        )
    }
    if (confirmCamera) {
        BabyStopConfirmation(
            title = if (frontCamera) R.string.switch_to_rear else R.string.switch_to_front,
            detail = R.string.camera_switch_notice,
            extraContent = {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = dontAskAgain, onCheckedChange = { dontAskAgain = it })
                    TextButton(onClick = { dontAskAgain = !dontAskAgain }) {
                        Text(stringResource(R.string.camera_dont_ask))
                    }
                }
            },
            onConfirm = {
                confirmCamera = false
                if (dontAskAgain && hasFront && hasRear) {
                    skipCameraConfirmation = true
                    prefs.edit().putBoolean("skip_camera_confirmation", true).apply()
                }
                switchCamera()
                dontAskAgain = false
            },
            onDismiss = {
                confirmCamera = false
                dontAskAgain = false
            }
        )
    }
    if (meteredDialog) {
        MeteredStartDialog(
            onContinue = { dontShow ->
                meteredDialog = false
                if (dontShow) {
                    skipMeteredWarning = true
                    prefs.edit().putBoolean("skip_metered_warning", true).apply()
                }
                startDemo(acceptedMetered = true)
            },
            onSettings = {
                meteredDialog = false
                networkDialog = true
            },
            onDismiss = { meteredDialog = false }
        )
    }
    if (networkDialog) {
        NetworkSettingsDialog(network = network, onDismiss = { networkDialog = false })
    }
}
