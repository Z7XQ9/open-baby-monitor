package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import java.security.cert.CertificateException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AudioPhase { IDLE, WAITING, LIVE, RECOVERING, STOPPING, STOPPED, UNCONFIRMED, FAILED }
internal data class BackgroundAudioState(
    val phase: AudioPhase = AudioPhase.IDLE,
    val child: Boolean = false,
    val attempt: Int = 0,
    val error: String? = null,
    val busy: Boolean = false
)

// Only one explicitly started run per process. Secrets remain in private
// process memory; no token, root certificate or pin in a notification/Intent.
private class MonitorRun(val server: String, val root: String?, val auth: PairingCredential,
    val own: String, val peer: String) {
    val id = UUID.randomUUID().toString()
    val child = auth.role == "child"
    val halted = AtomicBoolean(false)
    val stop = AtomicBoolean(false)
    val stalled = AtomicBoolean(false)
    val confirmed = AtomicBoolean(false)
    val progress = AtomicLong(0L)
    fun reset() {
        progress.set(0)
        stalled.set(false)
        confirmed.set(false)
    }
}

class AudioMonitorService : Service() {
    companion object {
        private const val ACTIVE_CHANNEL = "obm_audio_active_v1"
        private const val ALARM_CHANNEL = "obm_audio_alarm_v1"
        internal const val NOISE_CHANNEL = "obm_audio_noise_v1"
        private const val NOISE_ID = 38447
        private const val ACTIVE_ID = 38445
        private const val ALARM_ID = 38446
        private const val ACTION_START = "obm.audio.START"
        private const val ACTION_STOP = "obm.audio.STOP"
        private const val EXTRA_ID = "run_id"
        private val mutableState = MutableStateFlow(BackgroundAudioState())
        internal val state = mutableState.asStateFlow()
        // Access to pending is restricted to the main thread.
        private var pending: MonitorRun? = null
        internal fun isBusy() = state.value.busy

        private fun manager(context: Context) =
            requireNotNull(context.getSystemService(NotificationManager::class.java))

        private fun createChannels(context: Context) {
            manager(context).createNotificationChannel(NotificationChannel(
                ACTIVE_CHANNEL, context.getString(R.string.bg_audio_channel),
                NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
            manager(context).createNotificationChannel(NotificationChannel(
                ALARM_CHANNEL, context.getString(R.string.bg_audio_alarm_channel),
                NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
            manager(context).createNotificationChannel(NotificationChannel(
                NOISE_CHANNEL, context.getString(R.string.noise_channel),
                NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
        }

        internal fun noiseNotificationsReady(context: Context): Boolean {
            createChannels(context)
            val manager = manager(context)
            val channel = manager.getNotificationChannel(NOISE_CHANNEL)
            return manager.areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED) &&
                channel != null && channel.importance >= NotificationManager.IMPORTANCE_DEFAULT &&
                channel.sound != null
        }

        internal fun notificationsReady(context: Context, initialize: Boolean = true): Boolean {
            if (initialize) createChannels(context)
            val manager = manager(context)
            return (Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                manager.areNotificationsEnabled() &&
                (manager.getNotificationChannel(ACTIVE_CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE &&
                (manager.getNotificationChannel(ALARM_CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_NONE) != NotificationManager.IMPORTANCE_NONE
        }

        // Must be called by a visible Activity after explicit user action.
        internal fun start(context: Context, server: String, root: String?,
            auth: PairingCredential, own: String, peer: String): Boolean {
            if (isBusy() || Build.VERSION.SDK_INT < 29 || !notificationsReady(context) ||
                !validServer(server)) return false
            val app = context.applicationContext
            val prefs = app.getSharedPreferences("monitor_settings", Context.MODE_PRIVATE)
            if (!audioPeerAllowed(prefs, server, root, auth, own, peer) ||
                (auth.role == "child" && app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED))
                return false
            val run = MonitorRun(server, root, auth, own, peer)
            pending = run
            mutableState.value = BackgroundAudioState(AudioPhase.WAITING, run.child, busy = true)
            return try {
                context.startForegroundService(Intent(context, AudioMonitorService::class.java)
                    .setAction(ACTION_START).putExtra(EXTRA_ID, run.id))
                true
            } catch (_: Exception) {
                pending = null
                mutableState.value = BackgroundAudioState(AudioPhase.FAILED, run.child,
                    error = "ServiceStart", busy = false)
                false
            }
        }

        internal fun requestStop(context: Context) {
            if (!isBusy()) {
                manager(context).cancel(ALARM_ID)
                mutableState.value = BackgroundAudioState()
                return
            }
            // Called from visible settings. The notification uses a run-bound intent.
            runCatching { context.startService(Intent(context, AudioMonitorService::class.java)
                .setAction(ACTION_STOP)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var run: MonitorRun? = null
    private var worker: Job? = null
    private var watchdog: Job? = null
    private var toneJob: Job? = null
    private var stopTimer: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var destroyed = false
    private val prefs by lazy { getSharedPreferences("monitor_settings", MODE_PRIVATE) }

    override fun attachBaseContext(newBase: Context) {
        val choice = newBase.getSharedPreferences("monitor_settings", Context.MODE_PRIVATE)
            .getString("app_language", "system")
        super.attachBaseContext(if (choice == "cs" || choice == "en") {
            val locale = Locale.forLanguageTag(choice)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            newBase.createConfigurationContext(config)
        } else newBase)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val active = run
            val id = intent.getStringExtra(EXTRA_ID)
            if (active != null && (id == null || id == active.id)) stopRun(active)
            else if (active == null) {
                pending = null
                mutableState.value = BackgroundAudioState()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (run != null) return START_NOT_STICKY
        val active = pending
        pending = null
        if (intent?.action != ACTION_START || active == null ||
            intent.getStringExtra(EXTRA_ID) != active.id) {
            mutableState.value = BackgroundAudioState()
            stopSelf()
            return START_NOT_STICKY
        }
        run = active
        try {
            createChannels(this)
            manager(this).cancel(ALARM_ID)
            manager(this).cancel(NOISE_ID)
            check(notificationsReady(this))
            check(allowed(active))
            val initial = notification(active, AudioPhase.WAITING)
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(ACTIVE_ID, initial, if (active.child)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ACTIVE_ID, initial, if (active.child) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else startForeground(ACTIVE_ID, initial)
            // Scope CPU wakefulness strictly to the user-started monitor.
            // No screen lock or battery-optimization exemption is requested.
            wakeLock = requireNotNull(getSystemService(PowerManager::class.java))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OpenBabyMonitor:audio")
                .apply { setReferenceCounted(false); acquire() }
            publish(active, AudioPhase.WAITING)
            worker = scope.launch { execute(active) }
            watchdog = scope.launch {
                while (run === active && !active.halted.get()) {
                    if (!allowed(active) || !notificationsReady(this@AudioMonitorService, initialize = false)) {
                        active.halted.set(true)
                        worker?.cancel()
                        break
                    }
                    val last = active.progress.get()
                    if (!active.stop.get() && last > 0L &&
                        SystemClock.elapsedRealtime() - last >= RelayAudioTrial.STALL_MS) {
                        active.stalled.set(true)
                        publish(active, AudioPhase.RECOVERING, mutableState.value.attempt)
                    } else if (!active.stop.get() && active.confirmed.get() && !active.stalled.get()) {
                        publish(active, AudioPhase.LIVE)
                    }
                    delay(150)
                }
            }
        } catch (_: Exception) {
            finish(active, AudioPhase.FAILED, "ServiceStart")
        }
        return START_NOT_STICKY
    }

    private fun allowed(active: MonitorRun): Boolean =
        !active.halted.get() &&
            audioPeerAllowed(prefs, active.server, active.root, active.auth, active.own, active.peer) &&
            (!active.child || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun notification(active: MonitorRun, phase: AudioPhase): Notification {
        val text = getString(when (phase) {
            AudioPhase.LIVE -> if (active.child) R.string.audio_trial_sending else R.string.audio_trial_receiving
            AudioPhase.RECOVERING -> R.string.audio_relay_interrupted
            AudioPhase.STOPPING -> R.string.audio_relay_stopping
            else -> R.string.audio_trial_wait
        })
        val stop = PendingIntent.getService(this, 1, Intent(this, AudioMonitorService::class.java)
            .setAction(ACTION_STOP).setData(android.net.Uri.parse("obm-audio:" + active.id))
            .putExtra(EXTRA_ID, active.id), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, ACTIVE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(if (active.child) R.string.bg_audio_child else R.string.bg_audio_parent))
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp()).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.audio_trial_stop), stop).build())
            .build()
    }

    private fun publish(active: MonitorRun, phase: AudioPhase, attempt: Int = 0) {
        if (destroyed || run !== active) return
        val next = BackgroundAudioState(phase, active.child, attempt, busy = true)
        if (mutableState.value != next) {
            mutableState.value = next
            runCatching { manager(this).notify(ACTIVE_ID, notification(active, phase)) }
        }
        if (phase == AudioPhase.RECOVERING && !active.child) {
            if (toneJob?.isActive != true) toneJob = scope.launch {
                val tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 80) }.getOrNull()
                try {
                    while (isActive) {
                        repeat(3) {
                            runCatching { tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 450) }
                            delay(650)
                        }
                        delay(8000)
                    }
                } finally { runCatching { tone?.release() } }
            }
        } else { toneJob?.cancel(); toneJob = null }
    }

    private fun stopRun(active: MonitorRun) {
        if (active.stop.getAndSet(true)) return
        val wasLive = mutableState.value.phase == AudioPhase.LIVE
        publish(active, AudioPhase.STOPPING)
        if (!wasLive) {
            active.halted.set(true)
            worker?.cancel()
        } else {
            stopTimer = scope.launch {
                delay(4000)
                if (run === active) {
                    active.halted.set(true)
                    worker?.cancel()
                }
            }
        }
    }

    private fun retryable(error: Exception, stalled: Boolean, retrying: Boolean, deadline: Long): Boolean {
        val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
        if (causes.any { it is SSLException || it is CertificateException || it is SecurityException }) return false
        val http = causes.filterIsInstance<PairingHttpError>().firstOrNull()
        if (http != null) return http.status in setOf(409, 502, 503, 504)
        if (causes.any { it is IOException }) return true
        return error is IllegalStateException &&
            (stalled || (retrying && SystemClock.elapsedRealtime() >= deadline))
    }

    private fun noiseOnly(): Boolean = prefs.getBoolean(NOISE_ONLY_PREF, false)

    private fun postNoise(active: MonitorRun) {
        if (destroyed || run !== active || active.child || active.stop.get() ||
            active.stalled.get() || !allowed(active) || !noiseOnly()) return
        val text = getString(R.string.noise_detected)
        runCatching {
            manager(this).notify(NOISE_ID, Notification.Builder(this, NOISE_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(text)
                .setContentText(getString(R.string.noise_detected_detail))
                .setContentIntent(openApp()).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build())
        }
    }

    private suspend fun execute(active: MonitorRun) {
        val detector = NoiseDetector()
        var phase = AudioPhase.FAILED
        var error: String? = null
        var hadAuthenticatedMode = false
        var retries = 0
        try {
            while (allowed(active) && !active.stop.get()) {
                val retrying = retries > 0
                val timeout = if (retrying) 12_000L else 40_000L
                val deadline = SystemClock.elapsedRealtime() + timeout
                active.reset()
                detector.resetEpisode()
                try {
                    val result = RelayAudioTrial.run(active.server, active.root, active.auth, active.own, active.peer,
                        allowed = { allowed(active) && !active.stalled.get() },
                        onLive = {
                            withContext(Dispatchers.Main) {
                                hadAuthenticatedMode = true
                                active.progress.set(SystemClock.elapsedRealtime())
                            }
                        },
                        onProgress = {
                            active.progress.set(SystemClock.elapsedRealtime())
                            active.confirmed.set(true)
                        },
                        stopRequested = { active.stop.get() },
                        joinTimeoutMs = timeout,
                        // Both callbacks run on the same relay worker.
                        // Open the audio gate on the triggering batch, not
                        // only when the notification is posted or tapped.
                        audible = { !noiseOnly() || detector.isListening(SystemClock.elapsedRealtime()) },
                        onAudioBatch = { batch ->
                            if (!active.child && noiseOnly()) {
                                val threshold = prefs.getInt(NOISE_THRESHOLD_PREF, NOISE_DEFAULT)
                                    .coerceIn(NOISE_MIN, NOISE_MAX)
                                if (detector.accept(batch, threshold, SystemClock.elapsedRealtime())) {
                                    scope.launch { postNoise(active) }
                                }
                            } else detector.resetEpisode()
                        })
                    phase = if (result.stopped) AudioPhase.STOPPED else AudioPhase.FAILED
                    break
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (!allowed(active) || active.stop.get()) throw e
                    val last = active.progress.get()
                    val stalled = active.stalled.get() ||
                        (last > 0 && SystemClock.elapsedRealtime() - last >= RelayAudioTrial.STALL_MS)
                    if (active.confirmed.get()) retries = 0
                    if (!hadAuthenticatedMode || !retryable(e, stalled, retrying, deadline)) throw e
                    active.stalled.set(true)
                    active.progress.set(0)
                    active.confirmed.set(false)
                    retries = (retries + 1).coerceAtMost(1_000_000)
                    publish(active, AudioPhase.RECOVERING, retries)
                    delay(minOf(10_000L, 750L * (1L shl minOf(retries - 1, 4))))
                }
            }
        } catch (e: CancellationException) {
            phase = if (active.stop.get()) AudioPhase.UNCONFIRMED else AudioPhase.FAILED
        } catch (e: Exception) {
            phase = if (active.stop.get()) AudioPhase.UNCONFIRMED else AudioPhase.FAILED
            error = generateSequence<Throwable>(e) { it.cause }.take(5).joinToString(" → ") { it.javaClass.simpleName }
        } finally {
            if (active.stop.get() && phase != AudioPhase.STOPPED) phase = AudioPhase.UNCONFIRMED
            finish(active, phase, error)
        }
    }

    private fun finish(active: MonitorRun, phase: AudioPhase, error: String?) {
        if (run !== active || destroyed) return
        active.halted.set(true)
        watchdog?.cancel()
        toneJob?.cancel()
        stopTimer?.cancel()
        run = null
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
        mutableState.value = BackgroundAudioState(phase, active.child, error = error)
        stopForeground(STOP_FOREGROUND_REMOVE)
        runCatching { manager(this).cancel(NOISE_ID) }
        if (phase == AudioPhase.FAILED && !active.child) {
            // Terminal failure cannot look like healthy playback. System
            // notification persists after service exit, subject to OS policy.
            runCatching {
                val text = getString(R.string.bg_audio_failed)
                manager(this).notify(ALARM_ID, Notification.Builder(this, ALARM_CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(getString(R.string.audio_relay_interrupted))
                    .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                    .setContentIntent(openApp()).setAutoCancel(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).build())
            }
        }
        stopSelf()
    }

    override fun onDestroy() {
        destroyed = true
        val active = run
        active?.halted?.set(true)
        scope.cancel()
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
        if (active != null) mutableState.value = BackgroundAudioState(AudioPhase.FAILED, active.child,
            error = "ServiceDestroyed")
        super.onDestroy()
    }
}
