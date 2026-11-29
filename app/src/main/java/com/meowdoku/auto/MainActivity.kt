package com.meowdoku.auto

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.meowdoku.auto.capture.Frames
import com.meowdoku.auto.preview.PreviewActivity
import com.meowdoku.auto.service.OverlayService

/** Explica a permissão e liga ou desliga o overlay. Nunca inicia a automação. */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applySystemBarPadding(findViewById(R.id.content))

        findViewById<Button>(R.id.permissionButton).setOnClickListener { openOverlaySettings() }
        findViewById<Button>(R.id.overlayButton).setOnClickListener { toggleOverlay() }
        findViewById<Button>(R.id.previewButton).setOnClickListener {
            Frames.store.unpin()
            startActivity(PreviewActivity.intent(this))
        }
    }

    override fun onResume() {
        super.onResume()
        OverlayService.onRunningChanged = ::refresh
        refresh()
    }

    override fun onPause() {
        OverlayService.onRunningChanged = null
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // O overlay funciona mesmo sem notificação; só o atalho na barra fica oculto.
        if (requestCode == REQUEST_NOTIFICATIONS) startOverlay()
    }

    private fun refresh() {
        val allowed = Settings.canDrawOverlays(this)
        findViewById<TextView>(R.id.permissionStatus).setText(
            if (allowed) R.string.permission_granted else R.string.permission_missing,
        )
        findViewById<View>(R.id.permissionButton).visibility =
            if (allowed) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.overlayButton).apply {
            isEnabled = allowed || OverlayService.isRunning
            alpha = if (isEnabled) 1f else 0.4f
            setText(if (OverlayService.isRunning) R.string.close_overlay else R.string.enable_overlay)
        }
    }

    private fun toggleOverlay() {
        if (OverlayService.isRunning) {
            OverlayService.dismiss(this)
            return
        }
        val needsNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsNotificationPermission) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS,
            )
        } else {
            startOverlay()
        }
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            refresh()
            return
        }
        try {
            OverlayService.show(this)
        } catch (e: RuntimeException) {
            Toast.makeText(this, R.string.overlay_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun openOverlaySettings() {
        val specific = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        try {
            startActivity(specific)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** A partir do alvo API 35 a tela ocupa a área das barras do sistema. */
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

    private companion object {
        const val REQUEST_NOTIFICATIONS = 100
    }
}
