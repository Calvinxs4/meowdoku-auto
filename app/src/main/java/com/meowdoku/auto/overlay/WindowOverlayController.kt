package com.meowdoku.auto.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import com.meowdoku.auto.R
import com.meowdoku.auto.automation.AutomationController
import com.meowdoku.auto.automation.AutomationState

/**
 * Uma única janela que alterna entre painel e bolha.
 *
 * @param context contexto com o tema do app aplicado.
 */
class WindowOverlayController(
    private val context: Context,
    private val automation: AutomationController,
    private val onPreviewRequested: () -> Unit,
    private val onCloseRequested: () -> Unit,
) : OverlayController {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var views: Views? = null
    private var minimized = false

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        // Não rouba o foco, e toques fora da janela chegam ao jogo.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(12)
        y = dp(48)
    }

    private class Views(val root: View) {
        val panel: View = root.findViewById(R.id.panel)
        val header: View = root.findViewById(R.id.header)
        val dot: View = root.findViewById(R.id.statusDot)
        val status: TextView = root.findViewById(R.id.statusText)
        val play: Button = root.findViewById(R.id.playButton)
        val stop: Button = root.findViewById(R.id.stopButton)
        val minimize: View = root.findViewById(R.id.minimizeButton)
        val close: View = root.findViewById(R.id.closeButton)
        val preview: Button = root.findViewById(R.id.previewButton)
        val bubble: TextView = root.findViewById(R.id.bubble)
    }

    override val isShowing: Boolean
        get() = views != null

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    override fun show(): Boolean {
        if (views != null) return true
        if (!Settings.canDrawOverlays(context)) return false

        val root = LayoutInflater.from(context).inflate(R.layout.overlay, null)
        val v = Views(root)

        v.play.setOnClickListener { automation.play() }

        // STOP age já no ACTION_DOWN; o clique atende leitores de tela.
        v.stop.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) automation.stop()
            false
        }
        v.stop.setOnClickListener { automation.stop() }

        v.preview.setOnClickListener { onPreviewRequested() }
        v.minimize.setOnClickListener { setMinimized(true) }
        v.close.setOnClickListener {
            automation.stop()
            onCloseRequested()
        }

        // Bolha: com a automação iniciando ou ativa, tocar para; caso contrário, expande.
        v.bubble.setOnClickListener {
            if (isBusy(automation.state)) automation.stop()
            else setMinimized(false)
        }

        val position = { Position(params.x, params.y) }
        v.header.setOnTouchListener(DragTouchListener(v.header, position, ::moveTo))
        v.bubble.setOnTouchListener(DragTouchListener(v.bubble, position, ::moveTo))

        // O tamanho muda ao minimizar ou expandir: mantém a janela dentro da tela.
        root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            view.post { moveTo(params.x, params.y) }
        }

        return try {
            windowManager.addView(root, params)
            views = v
            automation.onStateChanged = ::render
            render(automation.state)
            setMinimized(minimized)
            true
        } catch (e: RuntimeException) {
            // BadTokenException, SecurityException etc.
            Log.e(TAG, "Falha ao criar o overlay", e)
            false
        }
    }

    override fun hide() {
        val v = views ?: return
        views = null
        automation.onStateChanged = null
        try {
            windowManager.removeViewImmediate(v.root)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "A janela já havia sido removida", e)
        }
    }

    override fun setPreviewAvailable(available: Boolean) {
        val button = views?.preview ?: return
        button.isEnabled = available
        button.alpha = if (available) 1f else 0.4f
    }

    override fun onScreenChanged() {
        moveTo(params.x, params.y)
    }

    private fun setMinimized(value: Boolean) {
        minimized = value
        val v = views ?: return
        v.panel.visibility = if (value) View.GONE else View.VISIBLE
        v.bubble.visibility = if (value) View.VISIBLE else View.GONE
    }

    private fun render(state: AutomationState) {
        val v = views ?: return
        val busy = isBusy(state)
        val color = context.getColor(
            when (state) {
                AutomationState.IDLE -> R.color.state_idle
                AutomationState.STARTING -> R.color.accent
                AutomationState.RUNNING -> R.color.play
                AutomationState.STOPPED -> R.color.stop
            },
        )
        v.status.text = state.name
        v.status.setTextColor(color)
        v.dot.background.mutate().setTint(color)
        v.play.isEnabled = !busy
        v.play.alpha = if (busy) 0.4f else 1f
        v.bubble.text = if (busy) "■" else "▶"
        v.bubble.background.mutate().setTint(color)
        v.bubble.contentDescription = context.getString(
            if (busy) R.string.bubble_stop else R.string.bubble_expand,
        )
    }

    private fun isBusy(state: AutomationState): Boolean =
        state == AutomationState.STARTING || state == AutomationState.RUNNING

    private fun moveTo(x: Int, y: Int) {
        val root = views?.root ?: return
        val (width, height) = usableScreenSize()
        val next = OverlayGeometry.clamp(x, y, root.width, root.height, width, height)
        if (next.x == params.x && next.y == params.y) return
        params.x = next.x
        params.y = next.y
        try {
            windowManager.updateViewLayout(root, params)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Não foi possível mover o overlay", e)
        }
    }

    private fun usableScreenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.maximumWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            return Pair(
                metrics.bounds.width() - insets.left - insets.right,
                metrics.bounds.height() - insets.top - insets.bottom,
            )
        }
        val metrics = context.resources.displayMetrics
        return Pair(metrics.widthPixels, metrics.heightPixels)
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val TAG = "MeowdokuOverlay"
    }
}
