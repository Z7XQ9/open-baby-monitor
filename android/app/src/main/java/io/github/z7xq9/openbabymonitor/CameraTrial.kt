package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.BufferOverflow
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference
import android.hardware.camera2.CameraAccessException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.*

/** Five foreground-only JPEG frames, never a recording or a background camera. */
internal object CameraTrial {
    const val PORT = 38448
    const val FRAMES = 5
    const val PREVIEW_FRAMES = 40
    const val PREVIEW_MAX_BYTES = 262144
    internal const val MAX_BYTES = 2097152
    private const val MAX_PIXELS = 2073600L
    private const val MAX_SIDE = 1920

    // Local, bounded diagnostic codes only; never log addresses, credentials
    // or media. Kept separately from exceptions so socket cleanup cannot
    // erase the reason a run was stopped.
    enum class Stage {
        PREFLIGHT, IDENTITY, LISTEN, WAIT_PEER, CONNECT, TLS, MODE,
        CAMERA_SELECT, CAMERA_OPEN, CAMERA_SESSION, CAMERA_CAPTURE,
        FRAME_SEND, FRAME_RECEIVE, FRAME_DECODE, FRAME_ACK, COMPLETE
    }
    class Trace {
        @Volatile var stage = Stage.PREFLIGHT
        private val reason = AtomicReference<String?>(null)
        fun deny(code: String): Boolean {
            reason.compareAndSet(null, code)
            return false
        }
        fun describe(error: Throwable): String {
            val causes = generateSequence(error) { it.cause }.take(5).toList()
            val detail = causes.firstNotNullOfOrNull {
                when (it) {
                    is CameraDiagnostic -> it.code
                    is CameraAccessException -> "CAMERA_ACCESS_" + it.reason
                    is PairingHttpError -> "HTTP_" + it.status
                    else -> null
                }
            }
            return listOfNotNull(stage.name, reason.get(), detail,
                causes.joinToString(" → ") { it.javaClass.simpleName }).joinToString(" · ")
        }
    }
    private class CameraDiagnostic(val code: String) : Exception()
    private const val MARKER = "OBM-LAN-CAMERA-V1"
    private const val ACK = 0x4F424D43

    // Own asynchronous camera resources even if their callbacks arrive after
    // cancellation. Main-looper callbacks remain available for late cleanup.
    internal class Resources {
        private var closed = false
        private val closers = mutableListOf<() -> Unit>()
        fun add(close: () -> Unit): Boolean {
            synchronized(this) {
                if (!closed) {
                    closers.add(close)
                    return true
                }
            }
            runCatching { close() }
            return false
        }
        fun close() {
            val tasks = synchronized(this) {
                closed = true
                closers.toList().also { closers.clear() }
            }
            // TCP is registered first, so blocking transport is closed first.
            tasks.forEach { runCatching { it() } }
        }
        fun <T : java.io.Closeable> own(item: T): T {
            check(add { item.close() })
            return item
        }
    }

    internal fun decode(bytes: ByteArray): Bitmap {
        require(bytes.size in 1..MAX_BYTES)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        require(options.outMimeType == "image/jpeg" && options.outWidth in 1..MAX_SIDE &&
            options.outHeight in 1..MAX_SIDE && options.outWidth.toLong() * options.outHeight <= MAX_PIXELS)
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }

    suspend fun run(context: Context, child: Boolean, address: Inet4Address, own: String,
        peer: String, allowed: () -> Boolean, trace: Trace, onLive: suspend () -> Unit,
        onFrame: suspend (Bitmap, Int) -> Unit): PeerTlsTest.Result = withContext(Dispatchers.IO) {
        coroutineScope {
            require(PeerTlsTest.privateAddress(address.hostAddress.orEmpty()) == address)
            fun permitted() = allowed() && (!child ||
                context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED ||
                trace.deny("CAMERA_PERMISSION"))
            check(permitted())
            val deadline = SystemClock.elapsedRealtime() + 120_000L
            val resources = Resources()
            val guard = launch(Dispatchers.IO) {
                try {
                    while (permitted() && SystemClock.elapsedRealtime() < deadline) delay(100)
                    if (SystemClock.elapsedRealtime() >= deadline) trace.deny("TOTAL_TIMEOUT")
                } finally { resources.close() }
            }
            try {
                trace.stage = Stage.IDENTITY
                val tls = PeerTlsTest.context(own, peer, localAllowed = ::permitted)
                ensureActive()
                check(permitted())
                val socket = if (child) {
                    trace.stage = Stage.LISTEN
                    val listener = resources.own(tls.serverSocketFactory.createServerSocket() as SSLServerSocket)
                    listener.enabledProtocols = arrayOf("TLSv1.3")
                    listener.needClientAuth = true
                    listener.soTimeout = 500
                    listener.bind(InetSocketAddress(address, PORT), 1)
                    val until = SystemClock.elapsedRealtime() + 60_000L
                    trace.stage = Stage.WAIT_PEER
                    var accepted: SSLSocket? = null
                    while (accepted == null) {
                        ensureActive()
                        check(permitted())
                        if (SystemClock.elapsedRealtime() >= until) throw CameraDiagnostic("PEER_TIMEOUT")
                        try { accepted = resources.own(listener.accept() as SSLSocket) }
                        catch (_: SocketTimeoutException) { }
                    }
                    listener.close()
                    require(PeerTlsTest.privateAddress(accepted.inetAddress.hostAddress.orEmpty()) != null)
                    accepted.useClientMode = false
                    accepted.needClientAuth = true
                    accepted
                } else {
                    trace.stage = Stage.CONNECT
                    val raw = resources.own(Socket())
                    raw.connect(InetSocketAddress(address, PORT), 7000)
                    resources.own(tls.socketFactory.createSocket(raw, address.hostAddress, PORT, true) as SSLSocket)
                        .apply { useClientMode = true }
                }
                trace.stage = Stage.TLS
                socket.enabledProtocols = arrayOf("TLSv1.3")
                socket.soTimeout = 30_000
                socket.startHandshake()
                val result = PeerTlsTest.verifySessionIdentity(socket.session, own, peer)
                ensureActive()
                check(permitted())
                trace.stage = Stage.MODE
                val input = DataInputStream(socket.inputStream)
                val output = DataOutputStream(socket.outputStream)
                if (child) {
                    output.writeUTF(MARKER)
                    output.flush()
                    require(input.readInt() == ACK)
                } else {
                    require(input.readUTF() == MARKER)
                    output.writeInt(ACK)
                    output.flush()
                }
                ensureActive()
                check(permitted())
                onLive()
                // Camera is opened only after TLS peer verification and mode agreement.
                if (child) {
                    capture(context, resources, ::permitted, trace) { bytes, number ->
                        trace.stage = Stage.FRAME_SEND
                        ensureActive()
                        check(permitted())
                        output.writeInt(number)
                        output.writeInt(bytes.size)
                        output.write(bytes)
                        output.flush()
                        trace.stage = Stage.FRAME_ACK
                        require(input.readInt() == number)
                    }
                } else {
                    repeat(FRAMES) { index ->
                        trace.stage = Stage.FRAME_RECEIVE
                        ensureActive()
                        check(permitted())
                        require(input.readInt() == index + 1)
                        val length = input.readInt()
                        require(length in 1..MAX_BYTES)
                        val bytes = ByteArray(length)
                        try {
                            input.readFully(bytes)
                            ensureActive()
                            check(permitted())
                            trace.stage = Stage.FRAME_DECODE
                            val bitmap = decode(bytes)
                            ensureActive()
                            check(permitted())
                            onFrame(bitmap, index + 1)
                            ensureActive()
                            check(permitted())
                            trace.stage = Stage.FRAME_ACK
                            output.writeInt(index + 1)
                            output.flush()
                        } finally { bytes.fill(0) }
                    }
                }
                ensureActive()
                check(permitted())
                trace.stage = Stage.COMPLETE
                result
            } finally {
                guard.cancel()
                resources.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    internal suspend fun capture(context: Context, resources: Resources, allowed: () -> Boolean,
        trace: Trace, preview: Boolean = false,
        onPreviewStats: suspend (Int, Double, Double) -> Unit = { _, _, _ -> },
        send: suspend (ByteArray, Int) -> Unit) = coroutineScope {
        val frameCount = if (preview) PREVIEW_FRAMES else FRAMES
        val byteLimit = if (preview) PREVIEW_MAX_BYTES else MAX_BYTES
        val format = if (preview) ImageFormat.YUV_420_888 else ImageFormat.JPEG
        trace.stage = Stage.CAMERA_SELECT
        val manager = requireNotNull(context.getSystemService(CameraManager::class.java))
        // Preserve the usual rear camera preference, but try other rear IDs
        // if the first has no supported bounded JPEG configuration.
        val selected = manager.cameraIdList.firstNotNullOfOrNull { id ->
            val characteristics = manager.getCameraCharacteristics(id)
            if (characteristics.get(CameraCharacteristics.LENS_FACING) !=
                CameraCharacteristics.LENS_FACING_BACK) return@firstNotNullOfOrNull null
            val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val size = map?.getOutputSizes(format)
                ?.filter { it.width in 1..MAX_SIDE && it.height in 1..MAX_SIDE &&
                    it.width.toLong() * it.height <= MAX_PIXELS &&
                    (!preview || (it.width % 2 == 0 && it.height % 2 == 0 &&
                        it.width.toLong() * it.height <= 640L * 480)) }
                ?.minByOrNull { kotlin.math.abs(it.width.toLong() * it.height -
                    (if (preview) 320L * 240 else 640L * 480)) }
            size?.let { id to it }
        } ?: throw CameraDiagnostic(if (preview) "NO_BOUNDED_REAR_YUV" else "NO_BOUNDED_REAR_JPEG")
        val (id, size) = selected
        val handler = Handler(Looper.getMainLooper())
        val reader = ImageReader.newInstance(size.width, size.height, format, if (preview) 3 else 2)
        check(resources.add { reader.close() })
        val opened = CompletableDeferred<CameraDevice>()
        check(allowed())
        trace.stage = Stage.CAMERA_OPEN
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                if (resources.add { camera.close() }) opened.complete(camera)
                else opened.completeExceptionally(IllegalStateException("Camera trial closed"))
            }
            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                opened.completeExceptionally(CameraDiagnostic("CAMERA_DISCONNECTED"))
            }
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                opened.completeExceptionally(CameraDiagnostic("CAMERA_DEVICE_ERROR_" + error))
            }
        }, handler)
        val camera = withTimeoutOrNull(9000) { opened.await() }
            ?: throw CameraDiagnostic("CAMERA_OPEN_TIMEOUT")
        ensureActive()
        check(allowed())
        trace.stage = Stage.CAMERA_SESSION
        val configured = CompletableDeferred<CameraCaptureSession>()
        camera.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (resources.add { session.close() }) configured.complete(session)
                else configured.completeExceptionally(IllegalStateException("Camera trial closed"))
            }
            override fun onConfigureFailed(session: CameraCaptureSession) {
                session.close()
                configured.completeExceptionally(CameraDiagnostic("CAMERA_CONFIG_FAILED"))
            }
        }, handler)
        val session = withTimeoutOrNull(9000) { configured.await() }
            ?: throw CameraDiagnostic("CAMERA_SESSION_TIMEOUT")
        if (preview) {
            repeatingPreview(camera, session, reader, handler, allowed, trace, onPreviewStats, send)
            return@coroutineScope
        }
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(reader.surface)
            set(CaptureRequest.JPEG_QUALITY, 70.toByte())
        }.build()
        repeat(frameCount) { index ->
            trace.stage = Stage.CAMERA_CAPTURE
            ensureActive()
            check(allowed())
            val frame = CompletableDeferred<ByteArray>()
            reader.setOnImageAvailableListener({ source ->
                try {
                    source.acquireNextImage()?.use { image ->
                        val buffer = image.planes[0].buffer
                        if (buffer.remaining() !in 1..byteLimit)
                            throw CameraDiagnostic("JPEG_BYTE_LIMIT")
                        if (!frame.isCompleted) {
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)
                            if (!frame.complete(bytes)) bytes.fill(0)
                        }
                    }
                } catch (e: Exception) { frame.completeExceptionally(e) }
            }, handler)
            try {
                session.capture(request, object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureFailed(session: CameraCaptureSession, request: CaptureRequest,
                        failure: CaptureFailure) {
                        frame.completeExceptionally(CameraDiagnostic("CAPTURE_FAILED_" + failure.reason))
                    }
                }, handler)
                val bytes = withTimeoutOrNull(9000) { frame.await() }
                    ?: throw CameraDiagnostic("CAMERA_FRAME_TIMEOUT")
                try {
                    ensureActive()
                    check(allowed())
                    send(bytes, index + 1)
                } finally { bytes.fill(0) }
            } finally {
                frame.cancel()
                runCatching { reader.setOnImageAvailableListener(null, null) }
            }
            if (index + 1 < frameCount) delay(700L)
        }
    }

    private data class EncodedPreview(val bytes: ByteArray, val captureMs: Long)

    // One encoder worker and one transport worker. Keep at most one encoded
    // picture waiting; a newer picture replaces it instead of building latency.
    // Only the transport worker owns the TLS engine and wire frame numbers.
    private suspend fun repeatingPreview(camera: CameraDevice, session: CameraCaptureSession,
        reader: ImageReader, handler: Handler, allowed: () -> Boolean, trace: Trace,
        onStats: suspend (Int, Double, Double) -> Unit,
        send: suspend (ByteArray, Int) -> Unit) = coroutineScope {
        val available = Channel<Unit>(Channel.CONFLATED)
        val frames = Channel<EncodedPreview>(1, BufferOverflow.DROP_OLDEST,
            onUndeliveredElement = { it.bytes.fill(0) })
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(reader.surface)
        }.build()
        var captureTotal = 0L
        var sendTotal = 0L
        var producer: Job? = null
        try {
            check(allowed())
            reader.setOnImageAvailableListener({ available.trySend(Unit) }, handler)
            session.setRepeatingRequest(request, null, handler)
            producer = launch(Dispatchers.IO) {
                while (isActive) {
                    check(allowed())
                    val before = SystemClock.elapsedRealtime()
                    val bytes = withTimeoutOrNull(9000L) {
                        var encoded: ByteArray? = null
                        while (encoded == null) {
                            available.receive()
                            ensureActive()
                            check(allowed())
                            val image = reader.acquireLatestImage() ?: continue
                            encoded = image.use { jpegFromYuv(it) }
                        }
                        encoded
                    } ?: throw CameraDiagnostic("CAMERA_FRAME_TIMEOUT")
                    var handedOff = false
                    try {
                        ensureActive()
                        check(allowed())
                        handedOff = frames.trySend(EncodedPreview(bytes,
                            SystemClock.elapsedRealtime() - before)).isSuccess
                        check(handedOff)
                    } finally {
                        if (!handedOff) bytes.fill(0)
                    }
                }
            }
            repeat(PREVIEW_FRAMES) { index ->
                ensureActive()
                check(allowed())
                trace.stage = Stage.CAMERA_CAPTURE
                val frame = withTimeoutOrNull(9000L) { frames.receive() }
                    ?: throw CameraDiagnostic("CAMERA_FRAME_TIMEOUT")
                try {
                    ensureActive()
                    check(allowed())
                    captureTotal += frame.captureMs
                    val sending = SystemClock.elapsedRealtime()
                    send(frame.bytes, index + 1)
                    sendTotal += SystemClock.elapsedRealtime() - sending
                    onStats(index + 1, captureTotal.toDouble() / (index + 1),
                        sendTotal.toDouble() / (index + 1))
                } finally { frame.bytes.fill(0) }
            }
        } finally {
            // Cancel producer before closing camera resources. The queue wipes
            // undelivered and replaced frames; the consumer wipes its own frame.
            withContext(NonCancellable) {
                producer?.cancelAndJoin()
                available.cancel()
                frames.cancel()
                runCatching { reader.setOnImageAvailableListener(null, null) }
                runCatching { session.stopRepeating() }
            }
        }
    }

    private fun jpegFromYuv(image: Image): ByteArray {
        val w = image.width
        val h = image.height
        require(image.format == ImageFormat.YUV_420_888 && w > 0 && h > 0 &&
            w % 2 == 0 && h % 2 == 0 && w.toLong() * h <= 640L * 480)
        // Camera2 full-frame output. Do not silently misread an unexpected crop.
        require(image.cropRect == Rect(0, 0, w, h) && image.planes.size == 3)
        val nv21 = ByteArray(w * h * 3 / 2)
        try {
            fun copyPlane(plane: Image.Plane, width: Int, height: Int, offset: Int, step: Int) {
                val buffer = plane.buffer.duplicate()
                val start = buffer.position()
                require(plane.rowStride > 0 && plane.pixelStride > 0)
                for (y in 0 until height) {
                    val row = start.toLong() + y.toLong() * plane.rowStride
                    val last = row + (width - 1L) * plane.pixelStride
                    require(row >= start && last < buffer.limit())
                    if (step == 1 && plane.pixelStride == 1) {
                        buffer.position(row.toInt())
                        buffer.get(nv21, offset + y * width, width)
                    } else {
                        for (x in 0 until width)
                            nv21[offset + (y * width + x) * step] =
                                buffer.get((row + x.toLong() * plane.pixelStride).toInt())
                    }
                }
            }
            copyPlane(image.planes[0], w, h, 0, 1)
            // NV21 interleaves V then U, unlike the logical Camera2 plane order.
            copyPlane(image.planes[2], w / 2, h / 2, w * h, 2)
            copyPlane(image.planes[1], w / 2, h / 2, w * h + 1, 2)
            val output = ByteArrayOutputStream()
            check(YuvImage(nv21, ImageFormat.NV21, w, h, null)
                .compressToJpeg(Rect(0, 0, w, h), 50, output))
            if (output.size() !in 1..PREVIEW_MAX_BYTES) throw CameraDiagnostic("JPEG_BYTE_LIMIT")
            return output.toByteArray()
        } finally { nv21.fill(0) }
    }
}
