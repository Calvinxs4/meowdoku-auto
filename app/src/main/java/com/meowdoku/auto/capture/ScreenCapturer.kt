package com.meowdoku.auto.capture

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.meowdoku.auto.automation.CaptureEndReason
import java.nio.ByteBuffer

/**
 * Dono de uma [MediaProjection] e dos recursos ligados a ela. Uso único:
 * depois de [stop], crie outra instância com uma nova autorização.
 *
 * [start], [resize] e [stop] são chamados na thread principal. O trabalho com
 * imagens acontece em uma thread própria.
 */
class ScreenCapturer(
    private val projection: MediaProjection,
    private val initialSize: CaptureSize,
    private val listener: Listener,
) {

    /** Chamado na thread principal, e nunca depois de [stop]. */
    interface Listener {
        fun onFrame(frame: CapturedFrame)
        fun onEnded(reason: CaptureEndReason)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("meowdoku-capture").apply { start() }
    private val handler = Handler(thread.looper)

    @Volatile
    private var stopped = false

    // Os campos abaixo são usados somente na thread de captura.
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var size = initialSize
    private var held: Image? = null
    private var conversionScheduled = false
    private var released = false
    private var rowBuffer: ByteBuffer? = null
    private val throttle = FrameThrottle(FRAME_INTERVAL_MS)

    private val convertTask = Runnable { convertHeldImage() }
    private val noFramesTask = Runnable { end(CaptureEndReason.NO_FRAMES) }

    private val projectionCallback = object : MediaProjection.Callback() {
        // O usuário encerrou pelo sistema, a tela foi bloqueada ou outra captura começou.
        override fun onStop() {
            end(CaptureEndReason.SYSTEM_STOPPED)
        }

        // Android 14+: tamanho real do conteúdo capturado (por exemplo, após girar).
        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width > 0 && height > 0) {
                // Mantém a densidade atual para não redimensionar sem mudança de tamanho.
                val fitted = CaptureSize.fit(width, height, initialSize.densityDpi)
                applySize(fitted.copy(densityDpi = size.densityDpi))
            }
        }
    }

    fun start() {
        // O Android 14+ exige o callback registrado antes de criar a tela virtual.
        projection.registerCallback(projectionCallback, handler)
        handler.post { createDisplay() }
    }

    fun resize(newSize: CaptureSize) {
        handler.post { applySize(newSize) }
    }

    /** Seguro chamar mais de uma vez. */
    fun stop() {
        if (stopped) return
        stopped = true
        handler.post {
            release()
            thread.quitSafely()
        }
    }

    private fun createDisplay() {
        if (stopped || released) return
        try {
            val newReader = createReader(size)
            reader = newReader
            // Chamado uma única vez por autorização.
            val created: VirtualDisplay? = projection.createVirtualDisplay(
                "MeowdokuCapture",
                size.width,
                size.height,
                size.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                newReader.surface,
                null,
                handler,
            )
            display = checkNotNull(created) { "Tela virtual não criada" }
            handler.postDelayed(noFramesTask, FIRST_FRAME_TIMEOUT_MS)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha ao criar a captura", e)
            end(CaptureEndReason.ERROR)
        }
    }

    private fun createReader(target: CaptureSize): ImageReader {
        val created = ImageReader.newInstance(
            target.width,
            target.height,
            PixelFormat.RGBA_8888,
            MAX_IMAGES,
        )
        created.setOnImageAvailableListener({ source -> onImageAvailable(source) }, handler)
        return created
    }

    private fun onImageAvailable(source: ImageReader) {
        if (stopped || released || source !== reader) return
        try {
            val next = source.acquireLatestImage() ?: return
            // Mantém sempre a imagem mais nova, para não perder a última mudança da tela.
            held?.close()
            held = next
            if (!conversionScheduled) {
                conversionScheduled = true
                handler.postDelayed(convertTask, throttle.delayFor(SystemClock.uptimeMillis()))
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha ao receber um frame", e)
            end(CaptureEndReason.ERROR)
        }
    }

    private fun convertHeldImage() {
        conversionScheduled = false
        val image = held ?: return
        held = null
        try {
            if (stopped || released) return
            val frame = CapturedFrame(toBitmap(image), System.currentTimeMillis())
            throttle.mark(SystemClock.uptimeMillis())
            handler.removeCallbacks(noFramesTask)
            mainHandler.post { if (!stopped) listener.onFrame(frame) }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha ao converter um frame", e)
            end(CaptureEndReason.ERROR)
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Memória insuficiente para o frame", e)
            end(CaptureEndReason.ERROR)
        } finally {
            image.close()
        }
    }

    private fun toBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        check(plane.pixelStride == BYTES_PER_PIXEL) { "Formato de pixel inesperado" }
        val rowBytes = image.width * BYTES_PER_PIXEL
        val needed = rowBytes * image.height
        val buffer = rowBuffer?.takeIf { it.capacity() == needed }
            ?: ByteBuffer.allocateDirect(needed).also { rowBuffer = it }
        PixelRows.copy(plane.buffer, plane.rowStride, rowBytes, image.height, buffer)
        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(buffer)
        return bitmap
    }

    private fun applySize(newSize: CaptureSize) {
        if (stopped || released || newSize == size) return
        val currentDisplay = display
        if (currentDisplay == null) {
            // A tela virtual ainda não existe: ela já será criada com o tamanho novo.
            size = newSize
            return
        }
        try {
            val oldReader = reader
            held?.close()
            held = null
            val newReader = createReader(newSize)
            reader = newReader
            size = newSize
            // Redimensiona a mesma tela virtual; não é permitido criar outra.
            currentDisplay.resize(newSize.width, newSize.height, newSize.densityDpi)
            currentDisplay.setSurface(newReader.surface)
            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha ao redimensionar a captura", e)
            end(CaptureEndReason.ERROR)
        }
    }

    private fun release() {
        if (released) return
        released = true
        handler.removeCallbacks(convertTask)
        handler.removeCallbacks(noFramesTask)
        safely { display?.release() }
        safely { reader?.setOnImageAvailableListener(null, null) }
        safely { held?.close() }
        safely { reader?.close() }
        // Remove o callback antes, para que a parada pedida pelo app não vire erro.
        safely { projection.unregisterCallback(projectionCallback) }
        safely { projection.stop() }
        display = null
        reader = null
        held = null
        rowBuffer = null
    }

    private fun safely(action: () -> Unit) {
        try {
            action()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Falha ao liberar um recurso", e)
        }
    }

    private fun end(reason: CaptureEndReason) {
        mainHandler.post { if (!stopped) listener.onEnded(reason) }
    }

    private companion object {
        const val TAG = "MeowdokuCapture"
        const val BYTES_PER_PIXEL = 4
        const val MAX_IMAGES = 3
        const val FRAME_INTERVAL_MS = 500L
        const val FIRST_FRAME_TIMEOUT_MS = 5_000L
    }
}
