package com.meowdoku.auto.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import com.meowdoku.auto.R
import com.meowdoku.auto.automation.CaptureEndReason
import com.meowdoku.auto.service.OverlayService

/** Serviço em primeiro plano do tipo mediaProjection, ativo somente durante a captura. */
class ScreenCaptureService : Service() {

    private val broker = CaptureBroker.shared
    private var capturer: ScreenCapturer? = null
    private var requestId = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(EXTRA_REQUEST_ID, 0L) ?: 0L
        if (intent == null || !broker.isCurrent(id)) {
            // Pedido antigo, por exemplo cancelado por um STOP.
            if (capturer == null) stopSelf()
            return START_NOT_STICKY
        }
        releaseCapturer()
        requestId = id
        try {
            // Ordem exigida no Android 14+: autorização, primeiro plano, MediaProjection.
            enterForeground()
            startCapture(intent, id)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Não foi possível iniciar a captura", e)
            finish(id, CaptureEndReason.ERROR)
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // No Android 14+ o tamanho chega por onCapturedContentResize.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            capturer?.resize(screenSize())
        }
    }

    override fun onDestroy() {
        releaseCapturer()
        // Ignorado se o pedido já foi encerrado por STOP.
        broker.end(requestId, CaptureEndReason.ERROR)
        super.onDestroy()
    }

    private fun startCapture(intent: Intent, id: Long) {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = checkNotNull(resultData(intent)) { "Autorização ausente" }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val projection: MediaProjection? = manager.getMediaProjection(resultCode, data)

        var first = true
        val created = ScreenCapturer(
            checkNotNull(projection) { "MediaProjection não criada" },
            screenSize(),
            object : ScreenCapturer.Listener {
                override fun onFrame(frame: CapturedFrame) {
                    if (!broker.isCurrent(id)) return
                    Frames.store.publish(frame)
                    if (first) {
                        first = false
                        broker.started(id)
                    }
                }

                override fun onEnded(reason: CaptureEndReason) {
                    finish(id, reason)
                }
            },
        )
        capturer = created
        created.start()
    }

    private fun finish(id: Long, reason: CaptureEndReason) {
        releaseCapturer()
        broker.end(id, reason)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCapturer() {
        capturer?.stop()
        capturer = null
    }

    @Suppress("DEPRECATION")
    private fun resultData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
        }

    @Suppress("DEPRECATION")
    private fun screenSize(): CaptureSize {
        val density = resources.configuration.densityDpi
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            return CaptureSize.fit(bounds.width(), bounds.height(), density)
        }
        // Antes da API 30 não há alternativa não obsoleta equivalente.
        val metrics = DisplayMetrics()
        getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .getRealMetrics(metrics)
        return CaptureSize.fit(metrics.widthPixels, metrics.heightPixels, density)
    }

    private fun enterForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.capture_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val stop = PendingIntent.getService(
            this,
            0,
            OverlayService.stopIntent(this),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.capture_notification_text))
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.action_stop), stop).build(),
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "MeowdokuCaptureSvc"
        private const val CHANNEL_ID = "capture"
        private const val NOTIFICATION_ID = 2
        private const val EXTRA_REQUEST_ID = "request_id"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"

        fun intent(context: Context, requestId: Long, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenCaptureService::class.java)
                .putExtra(EXTRA_REQUEST_ID, requestId)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
    }
}
