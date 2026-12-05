package com.fczcaster.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.fczcaster.MainActivity
import com.fczcaster.R
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.MusicRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.ConnectionStatus
import com.fczcaster.core.streaming.StreamingEngine
import com.fczcaster.notification.NotificationChannels
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Keeps mic + playback alive while streaming and/or during a guest call.
 * Android mutes background mic unless a microphone-type FGS is running — that is why
 * both sides went silent when the app was minimized without this service.
 */
@AndroidEntryPoint
class BroadcastForegroundService : Service() {
    @Inject lateinit var broadcastRepository: BroadcastRepository
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var streamingEngine: StreamingEngine

    /**
     * Fast failover: abort the socket the moment the last network disappears and reconnect
     * as soon as a validated one returns. Without this, a Wi-Fi to 4G hand-over left the
     * stream blocked in a socket write for minutes while the UI still said LIVE.
     */
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                streamingEngine.onNetworkAvailable()
            }
        }

        override fun onLost(network: Network) {
            val cm = getSystemService(ConnectivityManager::class.java)
            if (cm?.activeNetwork == null) streamingEngine.onNetworkLost()
        }
    }
    private var networkCallbackRegistered = false

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        serviceAlive.set(true)
        NotificationChannels.create(this)
        try {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (e: Exception) {
            AppLogger.w("BroadcastService", "Network callback unavailable: ${e.message}")
        }
        serviceScope.launch {
            broadcastRepository.streamStatus.collectLatest { status ->
                updateNotification(status.connectionStatus)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // System restart after process death: there is no stream state to resume, and
            // Android 14+ refuses a background microphone FGS start. Don't linger as a zombie.
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_START -> {
                if (intent.getBooleanExtra(EXTRA_GUEST_CALL, false)) {
                    guestCallActive.set(true)
                }
                acquireLocks()
                promoteToForeground(broadcastRepository.connectionStatus.value)
            }
            ACTION_REFRESH -> {
                acquireLocks()
                promoteToForeground(broadcastRepository.connectionStatus.value)
            }
            ACTION_GUEST_ENDED -> {
                guestCallActive.set(false)
                val status = broadcastRepository.connectionStatus.value
                // Always promote first — this action may arrive via startForegroundService
                // from a background caller (Android requires startForeground promptly).
                promoteToForeground(status)
                if (status == ConnectionStatus.OFFLINE) {
                    serviceScope.launch {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        releaseLocks()
                        stopSelf()
                    }
                } else {
                    updateNotification(status)
                }
            }
            ACTION_STOP -> {
                // Must promote if this command arrived via startForegroundService.
                promoteToForeground(broadcastRepository.connectionStatus.value)
                // Only tear down when guest call is also idle.
                if (guestCallActive.get()) {
                    AppLogger.i("BroadcastService", "STOP ignored — guest call still active")
                    updateNotification(broadcastRepository.connectionStatus.value)
                } else {
                    serviceScope.launch {
                        broadcastRepository.disconnect()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        releaseLocks()
                        stopSelf()
                    }
                }
            }
            ACTION_TOGGLE_MIC -> {
                serviceScope.launch {
                    val current = settingsRepository.settings.first().micSettings
                    val enabled = if (intent.hasExtra(EXTRA_MIC_ENABLED)) {
                        intent.getBooleanExtra(EXTRA_MIC_ENABLED, true)
                    } else {
                        !current.enabled
                    }
                    val updated = current.copy(enabled = enabled, muted = false, pushToTalk = false)
                    settingsRepository.updateMicSettings(updated)
                    broadcastRepository.updateMicSettings(updated)
                    updateNotification(broadcastRepository.connectionStatus.value)
                }
            }
            ACTION_TOGGLE_PLAYBACK -> {
                if (musicRepository.playbackState.value.isPlaying) {
                    musicRepository.pause()
                } else {
                    musicRepository.play()
                }
            }
            ACTION_DISCONNECT -> {
                serviceScope.launch {
                    broadcastRepository.disconnect()
                    if (guestCallActive.get()) {
                        updateNotification(ConnectionStatus.OFFLINE)
                    } else {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        releaseLocks()
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceAlive.set(false)
        serviceJob.cancel()
        if (networkCallbackRegistered) {
            runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FCZCaster::Broadcast").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            // FULL_HIGH_PERF is deprecated (ignored on API 34+); LOW_LATENCY exists since API 29 (= minSdk).
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "FCZCaster::Wifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        wifiLock?.let {
            if (it.isHeld) it.release()
        }
        wifiLock = null
    }

    private fun updateNotification(status: ConnectionStatus) {
        val notification = buildNotification(status)
        val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun promoteToForeground(status: ConnectionStatus) {
        val notification = buildNotification(status)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(NOTIFICATION_ID, notification, serviceType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            AppLogger.e("BroadcastService", "startForeground failed; continuing offline service", e)
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (e2: Exception) {
                AppLogger.e("BroadcastService", "Fallback startForeground also failed", e2)
            }
        }
    }

    private fun buildNotification(status: ConnectionStatus): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val guest = guestCallActive.get()
        val statusText = when {
            guest && status == ConnectionStatus.LIVE -> getString(R.string.notification_live_guest)
            guest -> getString(R.string.notification_guest_call)
            status == ConnectionStatus.OFFLINE -> getString(R.string.notification_offline)
            status == ConnectionStatus.CONNECTING -> getString(R.string.notification_connecting)
            status == ConnectionStatus.LIVE -> getString(R.string.notification_live)
            else -> getString(R.string.notification_offline)
        }
        val ongoing = status == ConnectionStatus.LIVE ||
            status == ConnectionStatus.CONNECTING ||
            guest
        return NotificationCompat.Builder(this, NotificationChannels.BROADCAST_CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openIntent)
            .setOngoing(ongoing)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.action_disconnect), disconnectPendingIntent())
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.action_mic_on), micTogglePendingIntent())
            .addAction(R.drawable.ic_launcher_foreground, getString(R.string.action_play), playPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun disconnectPendingIntent(): PendingIntent =
        PendingIntent.getService(
            this, 1,
            Intent(this, BroadcastForegroundService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun micTogglePendingIntent(): PendingIntent =
        PendingIntent.getService(
            this, 2,
            Intent(this, BroadcastForegroundService::class.java).setAction(ACTION_TOGGLE_MIC),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun playPendingIntent(): PendingIntent =
        PendingIntent.getService(
            this, 3,
            Intent(this, BroadcastForegroundService::class.java).setAction(ACTION_TOGGLE_PLAYBACK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.fczcaster.action.START"
        const val ACTION_STOP = "com.fczcaster.action.STOP"
        const val ACTION_DISCONNECT = "com.fczcaster.action.DISCONNECT"
        const val ACTION_TOGGLE_MIC = "com.fczcaster.action.TOGGLE_MIC"
        const val ACTION_TOGGLE_PLAYBACK = "com.fczcaster.action.TOGGLE_PLAYBACK"
        const val ACTION_REFRESH = "com.fczcaster.action.REFRESH"
        const val ACTION_GUEST_ENDED = "com.fczcaster.action.GUEST_ENDED"
        const val EXTRA_MIC_ENABLED = "extra_mic_enabled"
        const val EXTRA_GUEST_CALL = "extra_guest_call"

        private val guestCallActive = AtomicBoolean(false)
        private val serviceAlive = AtomicBoolean(false)

        fun isGuestCallActive(): Boolean = guestCallActive.get()

        fun start(context: Context) {
            safeStartForeground(
                context,
                Intent(context, BroadcastForegroundService::class.java).setAction(ACTION_START)
            )
            AppLogger.i("BroadcastService", "Foreground service start requested")
        }

        /** Start/keep FGS with microphone type for guest call while minimized. */
        fun startForGuestCall(context: Context) {
            guestCallActive.set(true)
            safeStartForeground(
                context,
                Intent(context, BroadcastForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_GUEST_CALL, true)
                }
            )
            AppLogger.i("BroadcastService", "Foreground service started for guest call")
        }

        fun endGuestCall(context: Context) {
            guestCallActive.set(false)
            // If the FGS is not running, the AtomicBoolean update is enough — starting a
            // brand-new background service here throws BackgroundServiceStartNotAllowedException.
            if (!serviceAlive.get()) return
            safeStartForeground(
                context,
                Intent(context, BroadcastForegroundService::class.java).setAction(ACTION_GUEST_ENDED)
            )
        }

        fun refresh(context: Context) {
            if (!serviceAlive.get()) return
            safeStartForeground(
                context,
                Intent(context, BroadcastForegroundService::class.java).setAction(ACTION_REFRESH)
            )
        }

        fun stop(context: Context) {
            if (!serviceAlive.get()) return
            safeStartForeground(
                context,
                Intent(context, BroadcastForegroundService::class.java).setAction(ACTION_STOP)
            )
        }

        private fun safeStartForeground(context: Context, intent: Intent) {
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: IllegalStateException) {
                // BackgroundServiceStartNotAllowedException (API 31+) and related.
                AppLogger.w(
                    "BroadcastService",
                    "Service start blocked in background: ${intent.action} — ${e.message}"
                )
            } catch (e: Exception) {
                AppLogger.e("BroadcastService", "Service start failed: ${intent.action}", e)
            }
        }
    }
}
