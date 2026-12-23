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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
            // Fires on every signal-strength change too. Only a NEW network may skip the reconnect
            // wait, or a server that is down gets hammered with attempts.
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && network != currentNetwork) {
                currentNetwork = network
                streamingEngine.onNetworkAvailable()
            }
        }

        override fun onLost(network: Network) {
            currentNetwork = null
            val cm = getSystemService(ConnectivityManager::class.java)
            if (cm?.activeNetwork == null) streamingEngine.onNetworkLost()
        }
    }
    private var networkCallbackRegistered = false
    @Volatile private var currentNetwork: Network? = null

    /** False once the service is shutting down, so a late update can't re-post the notification. */
    private var inForeground = false
    private var micOn = false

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
            // Only states the notification shows. streamStatus itself changes every second on air.
            combine(
                broadcastRepository.streamStatus.map { it.connectionStatus }.distinctUntilChanged(),
                musicRepository.playbackState.map { it.isPlaying }.distinctUntilChanged(),
                settingsRepository.settings.map { it.micSettings.enabled }.distinctUntilChanged(),
                broadcastRepository.recordingState.map { it.isRecording }.distinctUntilChanged()
            ) { status, _, mic, _ -> status to mic }.collect { (status, mic) ->
                micOn = mic
                updateNotification(status)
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
                promoteToForeground(currentStatus())
            }
            ACTION_REFRESH -> {
                acquireLocks()
                promoteToForeground(currentStatus())
            }
            ACTION_GUEST_ENDED -> {
                guestCallActive.set(false)
                val status = currentStatus()
                // Always promote first — this action may arrive via startForegroundService
                // from a background caller (Android requires startForeground promptly).
                promoteToForeground(status)
                if (status == ConnectionStatus.OFFLINE && !hasOtherWork()) {
                    shutDown()
                } else {
                    updateNotification(status)
                }
            }
            ACTION_STOP -> {
                // Must promote if this command arrived via startForegroundService.
                promoteToForeground(currentStatus())
                // STOP means "nobody needs the service any more". Check that it is really true:
                // ending a show while music plays, or pausing music during an offline recording,
                // used to kill the service (and the recording) anyway.
                if (currentStatus() != ConnectionStatus.OFFLINE || hasOtherWork()) {
                    AppLogger.i("BroadcastService", "STOP ignored — still in use")
                    updateNotification(currentStatus())
                } else {
                    shutDown()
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
                    updateNotification(currentStatus())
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
                    if (hasOtherWork()) updateNotification(ConnectionStatus.OFFLINE) else shutDown()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun currentStatus(): ConnectionStatus = broadcastRepository.streamStatus.value.connectionStatus

    /** Anything besides the live stream that still needs the app kept alive in the background. */
    private fun hasOtherWork(): Boolean = guestCallActive.get() ||
        musicRepository.playbackState.value.isPlaying ||
        broadcastRepository.recordingState.value.isRecording

    private fun shutDown() {
        inForeground = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        releaseLocks()
        stopSelf()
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
        if (!inForeground) return
        val notification = buildNotification(status)
        val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun promoteToForeground(status: ConnectionStatus) {
        val notification = buildNotification(status)
        inForeground = true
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
                // Android 14+ refuses the microphone type from the background. Without a type the
                // manifest's (including microphone) is used and refused again, so ask for playback only.
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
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
        val playing = musicRepository.playbackState.value.isPlaying
        val recording = broadcastRepository.recordingState.value.isRecording
        val statusText = when {
            guest && status == ConnectionStatus.LIVE -> getString(R.string.notification_live_guest)
            guest -> getString(R.string.notification_guest_call)
            status == ConnectionStatus.OFFLINE && recording -> getString(R.string.notification_recording)
            status == ConnectionStatus.OFFLINE && playing -> getString(R.string.notification_music)
            status == ConnectionStatus.OFFLINE -> getString(R.string.notification_offline)
            status == ConnectionStatus.CONNECTING -> getString(R.string.notification_connecting)
            status == ConnectionStatus.LIVE -> getString(R.string.notification_live)
            else -> getString(R.string.notification_offline)
        }
        val ongoing = status == ConnectionStatus.LIVE ||
            status == ConnectionStatus.CONNECTING ||
            guest
        return NotificationCompat.Builder(this, NotificationChannels.BROADCAST_CHANNEL_ID)
            .setContentTitle(
                getString(if (status == ConnectionStatus.OFFLINE) R.string.app_name else R.string.notification_title)
            )
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openIntent)
            .setOngoing(ongoing)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (status != ConnectionStatus.OFFLINE) {
                    addAction(R.drawable.ic_launcher_foreground, getString(R.string.action_disconnect), disconnectPendingIntent())
                }
            }
            // Labels say what the tap will do (they used to read "Mic On" / "Play" all the time).
            .addAction(
                R.drawable.ic_launcher_foreground,
                getString(if (micOn) R.string.action_mic_off else R.string.action_mic_on),
                micTogglePendingIntent()
            )
            .addAction(
                R.drawable.ic_launcher_foreground,
                getString(if (playing) R.string.action_pause else R.string.action_play),
                playPendingIntent()
            )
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
