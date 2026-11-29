package com.meowdoku.auto.capture

import android.content.Context
import android.content.Intent
import android.util.Log
import com.meowdoku.auto.automation.CaptureEndReason
import com.meowdoku.auto.automation.CaptureEvents
import com.meowdoku.auto.automation.CaptureGateway

/** Captura real: tela de autorização seguida do serviço de captura. */
class ServiceCaptureGateway(private val context: Context) : CaptureGateway {

    private val broker = CaptureBroker.shared

    override fun start(events: CaptureEvents) {
        val id = broker.open(events)
        try {
            context.startActivity(CapturePermissionActivity.intent(context, id))
        } catch (e: RuntimeException) {
            Log.e("MeowdokuCapture", "Não foi possível pedir a autorização", e)
            broker.end(id, CaptureEndReason.PERMISSION_SCREEN_UNAVAILABLE)
        }
    }

    override fun stop() {
        broker.close()
        context.stopService(Intent(context, ScreenCaptureService::class.java))
    }
}
