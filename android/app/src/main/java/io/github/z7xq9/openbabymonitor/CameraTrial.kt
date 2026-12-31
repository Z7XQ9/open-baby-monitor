package io.github.z7xq9.openbabymonitor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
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
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.*

/** Five foreground-only JPEG frames, never a recording or a background camera. */
internal object CameraTrial {
    const val PORT = 38448
    const val FRAMES = 5
    private const val MAX_BYTES = 524288
    private const val MAX_PIXELS = 1048576L
    private const val MARKER = "OBM-LAN-CAMERA-V1"
    private const val ACK = 0x4F424D43

    // Own asynchronous camera resources even if their callbacks arrive after
    // cancellation. Main-looper callbacks remain available for late cleanup.
    private class Resources {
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

    private fun decode(bytes: ByteArray): Bitmap {
        require(bytes.size in 1..MAX_BYTES)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        require(options.outMimeType == "image/jpeg" && options.outWidth in 1..1280 &&
            options.outHeight in 1..1280 && options.outWidth.toLong() * options.outHeight <= MAX_PIXELS)
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    }

    suspend fun run(context: Context, child: Boolean, address: Inet4Address, own: String,
        peer: String, allowed: () -> Boolean, onLive: suspend () -> Unit,
        onFrame: suspend (Bitmap, Int) -> Unit): PeerTlsTest.Result = withContext(Dispatchers.IO) {
        coroutineScope {
            require(PeerTlsTest.privateAddress(address.hostAddress.orEmpty()) == address)
            fun permitted() = allowed() && (!child ||
                context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            check(permitted())
            val deadline = SystemClock.elapsedRealtime() + 85_000L
            val resources = Resources()
            val guard = launch(Dispatchers.IO) {
                try {
                    while (permitted() && SystemClock.elapsedRealtime() < deadline) delay(100)
                } finally { resources.close() }
            }
            try {
                val tls = PeerTlsTest.context(own, peer, localAllowed = ::permitted)
                ensureActive()
                check(permitted())
                val socket = if (child) {
                    val listener = resources.own(tls.serverSocketFactory.createServerSocket() as SSLServerSocket)
                    listener.enabledProtocols = arrayOf("TLSv1.3")
                    listener.needClientAuth = true
                    listener.soTimeout = 500
                    listener.bind(InetSocketAddress(address, PORT), 1)
                    val until = SystemClock.elapsedRealtime() + 60_000L
                    var accepted: SSLSocket? = null
                    while (accepted == null) {
                        ensureActive()
                        check(permitted() && SystemClock.elapsedRealtime() < until)
                        try { accepted = resources.own(listener.accept() as SSLSocket) }
                        catch (_: SocketTimeoutException) { }
                    }
                    listener.close()
                    require(PeerTlsTest.privateAddress(accepted.inetAddress.hostAddress.orEmpty()) != null)
                    accepted.useClientMode = false
                    accepted.needClientAuth = true
                    accepted
                } else {
                    val raw = resources.own(Socket())
                    raw.connect(InetSocketAddress(address, PORT), 7000)
                    resources.own(tls.socketFactory.createSocket(raw, address.hostAddress, PORT, true) as SSLSocket)
                        .apply { useClientMode = true }
                }
                socket.enabledProtocols = arrayOf("TLSv1.3")
                socket.soTimeout = 10_000
                socket.startHandshake()
                val result = PeerTlsTest.verifySessionIdentity(socket.session, own, peer)
                ensureActive()
                check(permitted())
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
                    capture(context, resources, ::permitted) { bytes, number ->
                        ensureActive()
                        check(permitted())
                        output.writeInt(number)
                        output.writeInt(bytes.size)
                        output.write(bytes)
                        output.flush()
                        require(input.readInt() == number)
                    }
                } else {
                    repeat(FRAMES) { index ->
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
                            val bitmap = decode(bytes)
                            ensureActive()
                            check(permitted())
                            onFrame(bitmap, index + 1)
                            ensureActive()
                            check(permitted())
                            output.writeInt(index + 1)
                            output.flush()
                        } finally { bytes.fill(0) }
                    }
                }
                ensureActive()
                check(permitted())
                result
            } finally {
                guard.cancel()
                resources.close()
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun capture(context: Context, resources: Resources, allowed: () -> Boolean,
        send: suspend (ByteArray, Int) -> Unit) = coroutineScope {
        val manager = requireNotNull(context.getSystemService(CameraManager::class.java))
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: error("No rear camera")
        val characteristics = manager.getCameraCharacteristics(id)
        val map = requireNotNull(characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP))
        val size = requireNotNull(map.getOutputSizes(ImageFormat.JPEG)
            ?.filter { it.width in 1..1280 && it.height in 1..1280 &&
                it.width.toLong() * it.height <= MAX_PIXELS }
            ?.minByOrNull { kotlin.math.abs(it.width.toLong() * it.height - 640L * 480) })
        val handler = Handler(Looper.getMainLooper())
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 2)
        check(resources.add { reader.close() })
        val opened = CompletableDeferred<CameraDevice>()
        check(allowed())
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                if (resources.add { camera.close() }) opened.complete(camera)
                else opened.completeExceptionally(IllegalStateException("Camera trial closed"))
            }
            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                opened.completeExceptionally(IllegalStateException("Camera disconnected"))
            }
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                opened.completeExceptionally(IllegalStateException("Camera error"))
            }
        }, handler)
        val camera = withTimeout(7000) { opened.await() }
        ensureActive()
        check(allowed())
        val configured = CompletableDeferred<CameraCaptureSession>()
        camera.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (resources.add { session.close() }) configured.complete(session)
                else configured.completeExceptionally(IllegalStateException("Camera trial closed"))
            }
            override fun onConfigureFailed(session: CameraCaptureSession) {
                session.close()
                configured.completeExceptionally(IllegalStateException("Camera session failed"))
            }
        }, handler)
        val session = withTimeout(7000) { configured.await() }
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(reader.surface)
            set(CaptureRequest.JPEG_QUALITY, 70.toByte())
        }.build()
        repeat(FRAMES) { index ->
            ensureActive()
            check(allowed())
            val frame = CompletableDeferred<ByteArray>()
            reader.setOnImageAvailableListener({ source ->
                try {
                    source.acquireNextImage()?.use { image ->
                        val buffer = image.planes[0].buffer
                        require(buffer.remaining() in 1..MAX_BYTES)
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
                        frame.completeExceptionally(IllegalStateException("Capture failed"))
                    }
                }, handler)
                val bytes = withTimeout(7000) { frame.await() }
                try {
                    ensureActive()
                    check(allowed())
                    send(bytes, index + 1)
                } finally { bytes.fill(0) }
            } finally {
                frame.cancel()
                runCatching { reader.setOnImageAvailableListener(null, null) }
            }
            if (index + 1 < FRAMES) delay(700)
        }
    }
}
