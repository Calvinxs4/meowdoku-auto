package com.meowdoku.auto.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.meowdoku.auto.automation.CaptureEndReason

/** Tela transparente que abre o diálogo oficial de captura e entrega a resposta. */
class CapturePermissionActivity : Activity() {

    private val broker = CaptureBroker.shared
    private var requestId = 0L
    private var answered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getLongExtra(EXTRA_REQUEST_ID, 0L)
        if (!broker.isCurrent(requestId)) {
            finish()
            return
        }
        // Se a tela foi recriada, o diálogo já está aberto: apenas aguarda a resposta.
        if (savedInstanceState != null) return

        broker.permissionScreenOpened(requestId)
        try {
            startActivityForResult(consentIntent(), REQUEST_CAPTURE)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Diálogo de captura indisponível", e)
            deny(CaptureEndReason.PERMISSION_SCREEN_UNAVAILABLE)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CAPTURE) return
        if (resultCode != RESULT_OK || data == null) {
            deny(CaptureEndReason.PERMISSION_DENIED)
            return
        }
        answered = true
        // A autorização é repassada uma vez e não é guardada.
        if (broker.isCurrent(requestId)) {
            try {
                startService(ScreenCaptureService.intent(this, requestId, resultCode, data))
            } catch (e: RuntimeException) {
                Log.e(TAG, "Serviço de captura não iniciou", e)
                broker.end(requestId, CaptureEndReason.ERROR)
            }
        }
        finish()
    }

    override fun onDestroy() {
        // Fechada sem resposta: não deixar a automação presa em STARTING.
        if (isFinishing && !answered) {
            broker.end(requestId, CaptureEndReason.PERMISSION_DENIED)
        }
        super.onDestroy()
    }

    private fun deny(reason: CaptureEndReason) {
        answered = true
        broker.end(requestId, reason)
        finish()
    }

    private fun consentIntent(): Intent {
        val manager = getSystemService(MediaProjectionManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Pede a tela inteira, para as coordenadas da imagem corresponderem à tela.
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
    }

    companion object {
        private const val TAG = "MeowdokuPermission"
        private const val REQUEST_CAPTURE = 200
        private const val EXTRA_REQUEST_ID = "request_id"

        fun intent(context: Context, requestId: Long): Intent =
            Intent(context, CapturePermissionActivity::class.java)
                .putExtra(EXTRA_REQUEST_ID, requestId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
