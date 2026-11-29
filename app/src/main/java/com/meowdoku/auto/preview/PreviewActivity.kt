package com.meowdoku.auto.preview

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import com.meowdoku.auto.R
import com.meowdoku.auto.capture.Frames

/** Diagnóstico: mostra o frame capturado, mantido somente na memória. */
class PreviewActivity : Activity() {

    private lateinit var image: ImageView
    private lateinit var info: TextView
    private lateinit var liveSwitch: Switch

    private val frameListener: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_preview)
        applySystemBarPadding(findViewById(R.id.previewRoot))
        image = findViewById(R.id.previewImage)
        info = findViewById(R.id.previewInfo)
        liveSwitch = findViewById(R.id.liveSwitch)

        liveSwitch.setOnCheckedChangeListener { _, live ->
            if (!live) Frames.store.pin()
            render()
        }
        findViewById<Button>(R.id.discardButton).setOnClickListener { Frames.store.clear() }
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

    private fun render() {
        val live = liveSwitch.isChecked
        if (!live && Frames.store.pinned == null) Frames.store.pin()
        val frame = Frames.store.visible(live)
        if (frame == null) {
            image.setImageDrawable(null)
            info.setText(R.string.preview_empty)
            return
        }
        image.setImageBitmap(frame.bitmap)
        info.text = getString(
            R.string.preview_info,
            frame.bitmap.width,
            frame.bitmap.height,
            DateFormat.format("HH:mm:ss", frame.capturedAtMillis),
        )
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
        fun intent(context: Context): Intent = Intent(context, PreviewActivity::class.java)
    }
}
