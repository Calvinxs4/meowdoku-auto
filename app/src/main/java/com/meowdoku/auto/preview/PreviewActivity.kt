package com.meowdoku.auto.preview

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import com.meowdoku.auto.R
import com.meowdoku.auto.capture.CapturedFrame
import com.meowdoku.auto.capture.Frames
import com.meowdoku.auto.recognition.BitmapBoardDetector
import com.meowdoku.auto.recognition.BoardAnnotator
import com.meowdoku.auto.recognition.DiagnosticFormatter
import com.meowdoku.auto.recognition.RecognitionResult
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Diagnóstico: mostra o frame capturado, mantido somente na memória, e permite rodar o
 * reconhecimento do tabuleiro sobre ele.
 */
class PreviewActivity : Activity() {

    private lateinit var image: ImageView
    private lateinit var info: TextView
    private lateinit var liveSwitch: Switch
    private lateinit var diagText: TextView
    private lateinit var recognizeButton: Button

    private val detector = BitmapBoardDetector()
    private val solutionFormatter = SolutionFormatter()
    private val worker = Executors.newSingleThreadExecutor()

    // Imagem com o resultado desenhado, válida somente para o frame de onde saiu.
    private var annotated: Bitmap? = null
    private var annotatedSource: CapturedFrame? = null

    private val frameListener: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_preview)
        applySystemBarPadding(findViewById(R.id.previewRoot))
        image = findViewById(R.id.previewImage)
        info = findViewById(R.id.previewInfo)
        liveSwitch = findViewById(R.id.liveSwitch)
        diagText = findViewById(R.id.diagText)
        recognizeButton = findViewById(R.id.recognizeButton)

        liveSwitch.setOnCheckedChangeListener { _, live ->
            if (!live) Frames.store.pin()
            render()
        }
        recognizeButton.setOnClickListener { recognize() }
        findViewById<Button>(R.id.discardButton).setOnClickListener {
            Frames.store.clear()
            annotated = null
            annotatedSource = null
            diagText.setText(R.string.recognize_hint)
        }
        diagText.setText(R.string.recognize_hint)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Novo toque em PRÉVIA: mostra o frame recém-congelado.
        liveSwitch.isChecked = false
        render()
    }

    override fun onStart() {
        super.onStart()
        Frames.store.addListener(frameListener)
        render()
    }

    override fun onStop() {
        Frames.store.removeListener(frameListener)
        image.setImageDrawable(null)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        annotated = null
        annotatedSource = null
        super.onDestroy()
    }

    private fun render() {
        val live = liveSwitch.isChecked
        if (!live && Frames.store.pinned == null) Frames.store.pin()
        val frame = Frames.store.visible(live)
        if (frame == null) {
            image.setImageDrawable(null)
            info.setText(R.string.preview_empty)
            return
        }
        image.setImageBitmap((if (annotatedSource === frame) annotated else null) ?: frame.bitmap)
        info.text = getString(
            R.string.preview_info,
            frame.bitmap.width,
            frame.bitmap.height,
            DateFormat.format("HH:mm:ss", frame.capturedAtMillis),
        )
    }

    /** Analisa o frame mostrado, fora da thread principal. Não altera o frame guardado. */
    private fun recognize() {
        val frame = Frames.store.visible(liveSwitch.isChecked)
        if (frame == null) {
            diagText.setText(R.string.preview_empty)
            return
        }
        recognizeButton.isEnabled = false
        diagText.setText(R.string.recognize_running)
        try {
            worker.execute { analyze(frame) }
        } catch (e: RejectedExecutionException) {
            recognizeButton.isEnabled = true
        }
    }

    private fun analyze(frame: CapturedFrame) {
        val started = System.nanoTime()
        var drawn: Bitmap? = null
        val text = try {
            val result = detector.recognize(frame.bitmap)
            if (result is RecognitionResult.Board) {
                drawn = BoardAnnotator.annotate(frame.bitmap, result.detection)
            }
            DiagnosticFormatter.format(result) + if (result is RecognitionResult.Board) "\n\n" + solutionFormatter.format(result.detection) else ""
        } catch (e: RuntimeException) {
            Log.e(TAG, "Falha no reconhecimento", e)
            getString(R.string.recognize_failed)
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Memória insuficiente no reconhecimento", e)
            getString(R.string.recognize_failed)
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        val result = drawn
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            recognizeButton.isEnabled = true
            diagText.text = getString(R.string.recognize_time, millis) + "\n\n" + text
            annotated = result
            annotatedSource = frame
            render()
        }
    }

    private fun applySystemBarPadding(view: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val base = view.paddingLeft
        view.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            v.setPadding(base + bars.left, base + bars.top, base + bars.right, base + bars.bottom)
            insets
        }
    }

    companion object {
        private const val TAG = "MeowdokuPreview"

        fun intent(context: Context): Intent = Intent(context, PreviewActivity::class.java)
    }
}
