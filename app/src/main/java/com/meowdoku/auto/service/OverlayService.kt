package com.meowdoku.auto.service

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.widget.Toast
import com.meowdoku.auto.MainActivity
import com.meowdoku.auto.R
import com.meowdoku.auto.automation.AutomationController
import com.meowdoku.auto.automation.CaptureEndReason
import com.meowdoku.auto.automation.HandlerTaskScheduler
import com.meowdoku.auto.overlay.OverlayController
import com.meowdoku.auto.overlay.WindowOverlayController
import com.meowdoku.auto.capture.Frames
import com.meowdoku.auto.capture.ServiceCaptureGateway
import com.meowdoku.auto.preview.PreviewActivity

/** Mantém o overlay vivo enquanto o usuário alterna entre apps. */
class OverlayService : Service() {

    private val automation by lazy {
        AutomationController(HandlerTaskScheduler(), ServiceCaptureGateway(this))
    }
    private var overlay: OverlayController? = null
    private var receiverRegistered = false

    // Tela apagada: para a automação por segurança e economia de bateria.
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) stopAutomationIfRunning()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val closeIfPermissionLost = Runnable {
        if (overlay != null && !Settings.canDrawOverlays(this)) close()
    }

    // Permissão revogada com o overlay aberto: encerra tudo.
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        // Em alguns aparelhos o novo valor demora um instante para valer.
        mainHandler.postDelayed(closeIfPermissionLost, PERMISSION_CHECK_DELAY_MS)
    }

    private val frameListener: () -> Unit = {
        overlay?.setPreviewAvailable(Frames.store.latest != null)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        automation.onCaptureFailed = ::showCaptureFailure
        Frames.store.addListener(frameListener)
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
        receiverRegistered = true
        getSystemService(AppOpsManager::class.java).startWatchingMode(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
            packageName,
            permissionListener,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> showOverlay()
            ACTION_STOP -> if (overlay != null) automation.stop() else stopSelf()
            else -> close()
        }
        // Se o sistema encerrar o serviço, ele não volta sozinho.
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onScreenChanged()
    }

    override fun onDestroy() {
        getSystemService(AppOpsManager::class.java).stopWatchingMode(permissionListener)
        mainHandler.removeCallbacks(closeIfPermissionLost)
        Frames.store.removeListener(frameListener)
        releaseOverlay()
        if (receiverRegistered) {
            unregisterReceiver(screenOffReceiver)
            receiverRegistered = false
        }
        super.onDestroy()
    }

    private fun showOverlay() {
        try {
            enterForeground()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Não foi possível iniciar em primeiro plano", e)
            fail()
            return
        }
        if (overlay != null) return

        val themed = ContextThemeWrapper(this, R.style.Theme_MeowdokuAuto)
        val controller = WindowOverlayController(themed, automation, ::openPreview, ::close)
        if (!controller.show()) {
            fail()
            return
        }
        overlay = controller
        controller.setPreviewAvailable(Frames.store.latest != null)
        setRunning(true)
    }

    private fun openPreview() {
        // Congela antes de abrir, para a imagem ser a do jogo e não a da própria prévia.
        Frames.store.pin()
        try {
            startActivity(
                PreviewActivity.intent(this)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        } catch (e: RuntimeException) {
            Log.e(TAG, "Não foi possível abrir a prévia", e)
        }
    }

    private fun showCaptureFailure(reason: CaptureEndReason) {
        val message = when (reason) {
            CaptureEndReason.PERMISSION_DENIED -> R.string.capture_denied
            CaptureEndReason.PERMISSION_SCREEN_UNAVAILABLE -> R.string.capture_dialog_unavailable
            CaptureEndReason.SYSTEM_STOPPED -> R.string.capture_system_stopped
            CaptureEndReason.NO_FRAMES -> R.string.capture_no_frames
            CaptureEndReason.ERROR -> R.string.capture_error
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun stopAutomationIfRunning() {
        if (automation.session != null) automation.stop()
    }

    private fun fail() {
        Toast.makeText(this, R.string.overlay_failed, Toast.LENGTH_LONG).show()
        close()
    }

    private fun close() {
        releaseOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseOverlay() {
        // Cancela as tarefas antes de remover a interface.
        automation.reset()
        overlay?.hide()
        overlay = null
        // Fechar o overlay descarta as imagens da memória.
        Frames.store.clear()
        setRunning(false)
    }

    private fun enterForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(notificationAction(R.string.action_stop, ACTION_STOP, 1))
            .addAction(notificationAction(R.string.action_close, ACTION_CLOSE, 2))
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notificationAction(label: Int, action: String, code: Int): Notification.Action {
        val pending = PendingIntent.getService(
            this,
            code,
            Intent(this, OverlayService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(null, getString(label), pending).build()
    }

    private fun setRunning(value: Boolean) {
        if (isRunning == value) return
        isRunning = value
        onRunningChanged?.invoke()
    }

    companion object {
        private const val TAG = "MeowdokuService"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1
        private const val PERMISSION_CHECK_DELAY_MS = 500L
        private const val ACTION_SHOW = "com.meowdoku.auto.SHOW"
        private const val ACTION_STOP = "com.meowdoku.auto.STOP"
        private const val ACTION_CLOSE = "com.meowdoku.auto.CLOSE"

        /** Verdadeiro enquanto o overlay está na tela. */
        var isRunning = false
            private set

        /** A tela inicial observa este valor enquanto está visível. */
        var onRunningChanged: (() -> Unit)? = null

        /** Usado pelas notificações para acionar o STOP. */
        fun stopIntent(context: Context): Intent =
            Intent(context, OverlayService::class.java).setAction(ACTION_STOP)

        fun show(context: Context) {
            context.startForegroundService(
                Intent(context, OverlayService::class.java).setAction(ACTION_SHOW),
            )
        }

        fun dismiss(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }
}
