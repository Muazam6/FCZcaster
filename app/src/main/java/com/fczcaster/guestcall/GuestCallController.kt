package com.fczcaster.guestcall

import android.app.Application
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.domain.repository.BroadcastRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.GuestCallPhase
import com.fczcaster.core.model.GuestCallUiState
import com.fczcaster.core.model.GuestParticipant
import com.fczcaster.service.BroadcastForegroundService
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IAudioFrameObserver
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.audio.AudioParams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Host side of guest call (1 guest when server max_guests=1, up to 5 by default).
 *
 * Host→guest quality fix:
 * Custom PCM push while FCZCaster also held AudioRecord caused stutter/double/skip.
 * Stream stayed clear because it used our mixer. Guest path now uses Agora's native mic
 * (publishMicrophoneTrack). Record frames are copied into the mixer for VU + stream (Mic On).
 *
 * Multi-guest: remotes share one guest mix bus + one mute/volume control. Server allocates
 * unique UIDs (2001…) and frees slots on leave so another guest can join under the cap.
 */
@Singleton
class GuestCallController @Inject constructor(
    private val application: Application,
    private val api: GuestCallApi,
    private val settingsRepository: SettingsRepository,
    private val broadcastRepository: BroadcastRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(GuestCallUiState())
    val state: StateFlow<GuestCallUiState> = _state.asStateFlow()

    private var engine: RtcEngine? = null
    private var pollJob: Job? = null
    private var inviteJob: Job? = null
    /** Record-thread scratch (host mic). Never touched by the playback thread. */
    private var shortScratch = ShortArray(0)
    /**
     * Playback-thread scratch (guests). FIX: both Agora audio threads used to share
     * [shortScratch], so host mic and guest audio could overwrite each other mid-copy.
     */
    private var playbackScratch = ShortArray(0)
    private var monoScratch = FloatArray(0)
    private var resampleScratch = FloatArray(0)
    private var mixerScratch = ShortArray(0)
    private var recordSampleRate: Int = 44100
    private var recordChannelCount: Int = 2
    private val recordFrames = AtomicInteger(0)
    private val recordPeak = AtomicInteger(0)
    /** Agora remote guest UIDs currently in the channel. */
    // Mutated on Agora's callback thread, read on main: must be thread-safe.
    private val remoteGuestUids: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    /** Server-side room list (names, join time) from the host status poll. uid → participant. */
    @Volatile private var serverParticipants: Map<Int, ApiParticipant> = emptyMap()
    /** Guests the host muted individually (unsubscribed in Agora → not heard, not on air). */
    private val mutedGuestUids: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    /** Live 0..1 voice level per guest uid from Agora volume indication. */
    private val guestLevels = ConcurrentHashMap<Int, Float>()
    /** Uids removed by the host — hidden until they actually leave the Agora channel. */
    private val kickedGuestUids: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    /** Host secret from create; required by end / renew / keep-alive on the server. */
    @Volatile private var hostKey: String = ""
    @Volatile private var activeBaseUrl: String = ""

    private fun publishOptions(): ChannelMediaOptions =
        ChannelMediaOptions().apply {
            clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
            channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
            // Native Agora mic → guest (clear). Do not use custom PCM push.
            publishMicrophoneTrack = true
            publishCustomAudioTrack = false
            autoSubscribeAudio = true
            autoSubscribeVideo = false
            enableAudioRecordingOrPlayout = true
        }

    private val eventHandler = object : IRtcEngineEventHandler() {
        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            AppLogger.i(TAG, "Joined guest channel $channel as $uid (native mic)")
            val rtc = engine ?: return
            applyHostMuteToGuest(rtc)
            rtc.enableLocalAudio(true)
            val samplesPerCall = (recordSampleRate / 100) * recordChannelCount
            rtc.setRecordingAudioFrameParameters(
                recordSampleRate,
                recordChannelCount,
                Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
                samplesPerCall
            )
            // Mixed remote playback (all guests summed by Agora) — NOT before-mixing per UID.
            // Per-UID before-mixing wrote N guests into one ring as concatenated chunks → robotic stream.
            rtc.setPlaybackAudioFrameParameters(
                recordSampleRate,
                recordChannelCount,
                Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
                samplesPerCall
            )
            rtc.registerAudioFrameObserver(audioFrameObserver)
            rtc.updateChannelMediaOptions(publishOptions())
            // Hand device mic to Agora only after join — keeps VU alive during Invite/create.
            broadcastRepository.setAgoraOwnsMic(true)
            AppLogger.i(TAG, "Mic handed to Agora after join samplesPerCall=$samplesPerCall")
        }

        override fun onUserJoined(uid: Int, elapsed: Int) {
            AppLogger.i(TAG, "Guest uid=$uid joined")
            remoteGuestUids.add(uid)
            // Slot numbers are reused: a new guest must not inherit the mute of a removed one.
            if (kickedGuestUids.remove(uid)) mutedGuestUids.remove(uid)
            applyGuestPresenceFromRemotes()
            engine?.updateChannelMediaOptions(publishOptions())
            engine?.muteRemoteAudioStream(uid, uid in mutedGuestUids || _state.value.guestMuted)
            rebuildGuestList()
        }

        override fun onUserOffline(uid: Int, reason: Int) {
            AppLogger.i(TAG, "Guest uid=$uid offline reason=$reason")
            remoteGuestUids.remove(uid)
            guestLevels.remove(uid)
            mutedGuestUids.remove(uid)
            kickedGuestUids.remove(uid)
            applyGuestPresenceFromRemotes()
            rebuildGuestList()
        }

        override fun onAudioVolumeIndication(
            speakers: Array<out IRtcEngineEventHandler.AudioVolumeInfo>?,
            totalVolume: Int
        ) {
            // Remote report (uid != 0): one entry per guest that is currently audible.
            val reported = HashSet<Int>()
            speakers?.forEach { info ->
                if (info.uid != 0) {
                    reported.add(info.uid)
                    guestLevels[info.uid] = (info.volume / 255f).coerceIn(0f, 1f)
                }
            }
            if (speakers != null && speakers.any { it.uid != 0 } || totalVolume == 0) {
                guestLevels.keys.filter { it !in reported }.forEach { guestLevels[it] = 0f }
            }
            rebuildGuestList()
        }

        override fun onAudioPublishStateChanged(
            channel: String?,
            oldState: Int,
            newState: Int,
            elapseSinceLastState: Int
        ) {
            AppLogger.i(
                TAG,
                "audioPublishState ${pubName(oldState)}→${pubName(newState)} elapsed=$elapseSinceLastState"
            )
            if (newState == Constants.PUB_STATE_NO_PUBLISHED && !_state.value.hostMutedToGuest) {
                engine?.muteLocalAudioStream(false)
                engine?.enableLocalAudio(true)
                engine?.updateChannelMediaOptions(publishOptions())
            }
        }

        override fun onTokenPrivilegeWillExpire(token: String?) {
            AppLogger.w(TAG, "Agora token expiring — renewing")
            scope.launch { renewHostToken() }
        }

        override fun onRequestToken() {
            AppLogger.w(TAG, "Agora token expired — requesting a new one")
            scope.launch { renewHostToken() }
        }

        private fun pubName(state: Int): String = when (state) {
            Constants.PUB_STATE_IDLE -> "IDLE"
            Constants.PUB_STATE_NO_PUBLISHED -> "NO_PUBLISHED"
            Constants.PUB_STATE_PUBLISHING -> "PUBLISHING"
            Constants.PUB_STATE_PUBLISHED -> "PUBLISHED"
            else -> "UNKNOWN($state)"
        }

        override fun onError(err: Int) {
            AppLogger.e(TAG, "Agora error $err")
            // FIX: most Agora errors are transient/recoverable warnings. Only end the call
            // for fatal ones (bad token/app id/channel, rejected or kicked).
            if (err !in FATAL_AGORA_ERRORS) return
            scope.launch {
                pollJob?.cancel()
                pollJob = null
                leaveAgora()
                _state.value = _state.value.copy(
                    phase = GuestCallPhase.ERROR,
                    error = "Agora error $err"
                )
            }
        }
    }

    private val audioFrameObserver = object : IAudioFrameObserver {
        override fun onRecordAudioFrame(
            channelId: String?,
            type: Int,
            samplesPerChannel: Int,
            bytesPerSample: Int,
            channels: Int,
            samplesPerSec: Int,
            buffer: ByteBuffer?,
            renderTimeMs: Long,
            avsync_type: Int
        ): Boolean {
            // Copy only — return false so we don't alter Agora's publish path (guest hears host OK).
            if (buffer == null || samplesPerChannel <= 0 || channels <= 0 || bytesPerSample < 2) {
                return false
            }
            feedHostMicToMixer(samplesPerChannel, channels, samplesPerSec, bytesPerSample, buffer)
            return false
        }

        override fun onPlaybackAudioFrame(
            channelId: String?,
            type: Int,
            samplesPerChannel: Int,
            bytesPerSample: Int,
            channels: Int,
            samplesPerSec: Int,
            buffer: ByteBuffer?,
            renderTimeMs: Long,
            avsync_type: Int
        ): Boolean {
            // Agora already mixed all remote guests into this one frame — keep stream realtime.
            feedGuestsToMixer(samplesPerChannel, channels, buffer)
            return false
        }

        override fun onMixedAudioFrame(
            channelId: String?,
            type: Int,
            samplesPerChannel: Int,
            bytesPerSample: Int,
            channels: Int,
            samplesPerSec: Int,
            buffer: ByteBuffer?,
            renderTimeMs: Long,
            avsync_type: Int
        ): Boolean = false

        override fun onEarMonitoringAudioFrame(
            type: Int,
            samplesPerChannel: Int,
            bytesPerSample: Int,
            channels: Int,
            samplesPerSec: Int,
            buffer: ByteBuffer?,
            renderTimeMs: Long,
            avsync_type: Int
        ): Boolean = false

        override fun onPlaybackAudioFrameBeforeMixing(
            channelId: String?,
            uid: Int,
            type: Int,
            samplesPerChannel: Int,
            bytesPerSample: Int,
            channels: Int,
            samplesPerSec: Int,
            buffer: ByteBuffer?,
            renderTimeMs: Long,
            avsync_type: Int,
            rtpTimestamp: Int,
            presentationMs: Long
        ): Boolean {
            // Intentionally unused for stream mix. Per-UID writes stacked N× realtime into
            // guestBuffer when 2+ guests joined (robotic/glitchy on air).
            return false
        }

        override fun getObservedAudioFramePosition(): Int =
            Constants.POSITION_RECORD or Constants.POSITION_PLAYBACK

        override fun getRecordAudioParams(): AudioParams =
            AudioParams(
                recordSampleRate,
                recordChannelCount,
                Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
                // Must match setRecordingAudioFrameParameters (total interleaved samples / 10ms).
                (recordSampleRate / 100) * recordChannelCount
            )

        override fun getPlaybackAudioParams(): AudioParams =
            AudioParams(
                recordSampleRate,
                recordChannelCount,
                Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
                (recordSampleRate / 100) * recordChannelCount
            )

        override fun getMixedAudioParams(): AudioParams = unusedParams()

        override fun getEarMonitoringAudioParams(): AudioParams = unusedParams()
    }

    fun inviteGuest() {
        if (_state.value.phase == GuestCallPhase.CREATING ||
            _state.value.phase == GuestCallPhase.WAITING ||
            _state.value.phase == GuestCallPhase.CONNECTED
        ) {
            return
        }
        inviteJob = scope.launch {
            _state.value = GuestCallUiState(
                phase = GuestCallPhase.CREATING,
                message = "Creating invite…"
            )
            try {
                // Android blocks mic in background without a microphone FGS — start before join.
                BroadcastForegroundService.startForGuestCall(application)
                broadcastRepository.startAudioMonitoring()
                // Prove mic permission with a short local open, then hand mic to Agora.
                broadcastRepository.setGuestCallCapture(true)
                delay(250)
                if (!broadcastRepository.isMicCaptureRunning()) {
                    broadcastRepository.setGuestCallCapture(false)
                    BroadcastForegroundService.endGuestCall(application)
                    _state.value = GuestCallUiState(
                        phase = GuestCallPhase.ERROR,
                        error = "Mic not available — allow microphone permission"
                    )
                    return@launch
                }
                val baseUrl = settingsRepository.settings.first().guestCallApiBaseUrl.trim()
                if (baseUrl.isBlank()) {
                    broadcastRepository.setGuestCallCapture(false)
                    BroadcastForegroundService.endGuestCall(application)
                    _state.value = GuestCallUiState(
                        phase = GuestCallPhase.ERROR,
                        error = "Set Guest Call server URL in Broadcast Settings"
                    )
                    return@launch
                }
                val result = api.create(baseUrl)
                if (!result.ok || result.token.isNullOrBlank() || result.appId.isNullOrBlank() ||
                    result.roomId.isNullOrBlank() || result.uid == null
                ) {
                    broadcastRepository.setGuestCallCapture(false)
                    BroadcastForegroundService.endGuestCall(application)
                    val detail = result.error ?: "Create invite failed"
                    AppLogger.e(TAG, "invite create failed: $detail")
                    _state.value = GuestCallUiState(
                        phase = GuestCallPhase.ERROR,
                        error = detail
                    )
                    return@launch
                }
                hostKey = result.hostKey.orEmpty()
                activeBaseUrl = baseUrl
                val sampleRate = broadcastRepository.mixerSampleRate()
                val channels = broadcastRepository.mixerChannelCount()
                joinAsHost(
                    appId = result.appId,
                    token = result.token,
                    channel = result.roomId,
                    uid = result.uid,
                    sampleRate = sampleRate,
                    channelCount = channels
                )
                val maxGuests = (result.maxGuests ?: 5).coerceIn(1, 8)
                remoteGuestUids.clear()
                _state.value = GuestCallUiState(
                    phase = GuestCallPhase.WAITING,
                    inviteCode = result.code.orEmpty(),
                    inviteUrl = result.inviteUrl.orEmpty(),
                    message = waitingMessage(0, maxGuests),
                    guestVolume = _state.value.guestVolume,
                    guestMuted = false,
                    hostMutedToGuest = false,
                    guestCount = 0,
                    maxGuests = maxGuests
                )
                broadcastRepository.setGuestMix(_state.value.guestVolume, false)
                startPolling(baseUrl, result.code.orEmpty())
            } catch (e: CancellationException) {
                throw e // endCall() cancelled us and does the cleanup
            } catch (e: Exception) {
                AppLogger.e(TAG, "inviteGuest failed", e)
                leaveAgora()
                _state.value = GuestCallUiState(
                    phase = GuestCallPhase.ERROR,
                    error = e.message ?: "Invite failed"
                )
            }
        }
    }

    fun setGuestMuted(muted: Boolean) {
        val next = _state.value.copy(guestMuted = muted)
        _state.value = next
        broadcastRepository.setGuestMix(next.guestVolume, muted)
        engine?.muteAllRemoteAudioStreams(muted)
        if (!muted) reapplyIndividualMutes()
        rebuildGuestList()
    }

    /** Mute or unmute ONE guest: they stay in the room but are not heard by you or on air. */
    fun setGuestParticipantMuted(uid: Int, muted: Boolean) {
        if (muted) mutedGuestUids.add(uid) else mutedGuestUids.remove(uid)
        try {
            engine?.muteRemoteAudioStream(uid, muted || _state.value.guestMuted)
        } catch (e: Exception) {
            AppLogger.e(TAG, "muteRemoteAudioStream($uid) failed", e)
        }
        AppLogger.i(TAG, "Guest uid=$uid muted=$muted")
        rebuildGuestList()
    }

    /**
     * Remove ONE guest. They are silenced at once on our side, their server slot is freed and
     * the guest page is told it was removed (needs the v3 api.php / guest.js on the server).
     */
    fun removeGuest(uid: Int) {
        mutedGuestUids.add(uid)
        kickedGuestUids.add(uid)
        try {
            engine?.muteRemoteAudioStream(uid, true)
        } catch (e: Exception) {
            AppLogger.e(TAG, "muteRemoteAudioStream($uid) failed", e)
        }
        serverParticipants = serverParticipants - uid
        rebuildGuestList()
        scope.launch {
            val code = _state.value.inviteCode
            val baseUrl = activeBaseUrl.ifBlank { settingsRepository.settings.first().guestCallApiBaseUrl }
            if (code.isBlank() || baseUrl.isBlank()) return@launch
            val result = runCatching { api.kick(baseUrl, code, hostKey, uid) }.getOrNull()
            if (result == null || !result.ok) {
                AppLogger.w(TAG, "Kick uid=$uid failed: ${result?.error}")
                _state.update {
                    it.copy(message = "Guest muted. Update the server files to fully remove guests.")
                }
            } else {
                AppLogger.i(TAG, "Guest uid=$uid removed by host")
            }
        }
    }

    private fun reapplyIndividualMutes() {
        val rtc = engine ?: return
        mutedGuestUids.forEach { uid ->
            try {
                rtc.muteRemoteAudioStream(uid, true)
            } catch (_: Exception) {
            }
        }
    }

    /** Merge server names + Agora presence + per-guest mute/level into [GuestCallUiState.guests]. */
    private fun rebuildGuestList() {
        val server = serverParticipants
        val uids = (server.keys + remoteGuestUids).filter { it !in kickedGuestUids }.toSortedSet()
        _state.update { cur ->
            if (cur.phase != GuestCallPhase.WAITING && cur.phase != GuestCallPhase.CONNECTED) {
                return@update cur.copy(guests = emptyList(), guestLevel = 0f)
            }
            val guests = uids.map { uid ->
                val p = server[uid]
                GuestParticipant(
                    uid = uid,
                    name = p?.name?.takeIf { it.isNotBlank() } ?: "Guest ${(uid - 2000).coerceAtLeast(1)}",
                    joinedAtMs = (p?.joinedAt ?: 0L) * 1000L,
                    muted = uid in mutedGuestUids,
                    level = if (uid in mutedGuestUids || cur.guestMuted) 0f else guestLevels[uid] ?: 0f,
                    connected = uid in remoteGuestUids
                )
            }
            cur.copy(
                guests = guests,
                guestLevel = guests.maxOfOrNull { it.level } ?: 0f
            )
        }
    }

    private fun clearGuestTracking() {
        serverParticipants = emptyMap()
        mutedGuestUids.clear()
        guestLevels.clear()
        kickedGuestUids.clear()
    }

    /** Host → guest talkback mute (does not change stream Mic On). */
    fun setHostMutedToGuest(muted: Boolean) {
        val next = _state.value.copy(hostMutedToGuest = muted)
        _state.value = next
        applyHostMuteToGuest(engine)
        AppLogger.i(TAG, "hostMutedToGuest=$muted")
    }

    fun setGuestVolume(volume: Float) {
        val v = volume.coerceIn(0f, 2f)
        val next = _state.value.copy(guestVolume = v)
        _state.value = next
        broadcastRepository.setGuestMix(v, next.guestMuted)
    }

    fun endCall() {
        // An invite still being created would otherwise finish later and open a call nobody wants.
        inviteJob?.cancel()
        inviteJob = null
        scope.launch {
            val code = _state.value.inviteCode
            val key = hostKey
            val savedBaseUrl = activeBaseUrl
            pollJob?.cancel()
            pollJob = null
            // Leave first, tell the server second: on a bad connection the request can take 20 s,
            // and the RJ's mic stayed open to the guests all that time.
            leaveAgora()
            remoteGuestUids.clear()
            clearGuestTracking()
            broadcastRepository.clearGuestPcm()
            broadcastRepository.setGuestMix(1f, false)
            _state.value = GuestCallUiState()
            if (code.isNotBlank()) {
                val baseUrl = savedBaseUrl.ifBlank { settingsRepository.settings.first().guestCallApiBaseUrl }
                if (baseUrl.isNotBlank()) runCatching { api.end(baseUrl, code, key) }
            }
        }
    }

    fun isSessionActive(): Boolean {
        val phase = _state.value.phase
        return phase == GuestCallPhase.CREATING ||
            phase == GuestCallPhase.WAITING ||
            phase == GuestCallPhase.CONNECTED ||
            phase == GuestCallPhase.ENDING
    }

    /** After minimize/restore, re-assert Agora mic publish (OS may have interrupted capture). */
    fun onAppForegrounded() {
        if (!isSessionActive()) return
        val rtc = engine ?: return
        try {
            applyHostMuteToGuest(rtc)
            rtc.enableLocalAudio(true)
            rtc.updateChannelMediaOptions(publishOptions())
            if (_state.value.guestMuted) {
                rtc.muteAllRemoteAudioStreams(true)
            }
            AppLogger.i(TAG, "Re-enabled Agora audio after app foreground")
        } catch (e: Exception) {
            AppLogger.e(TAG, "onAppForegrounded failed", e)
        }
    }

    private fun applyHostMuteToGuest(rtc: RtcEngine?) {
        val engine = rtc ?: return
        engine.muteLocalAudioStream(_state.value.hostMutedToGuest)
    }

    private fun startPolling(baseUrl: String, code: String) {
        pollJob?.cancel()
        if (code.isBlank()) return
        pollJob = scope.launch {
            while (isActive) {
                delay(2000)
                val status = runCatching { api.status(baseUrl, code, hostKey) }.getOrNull() ?: continue
                status.participants?.let { list ->
                    serverParticipants = list.mapNotNull { p -> p.uid?.let { it to p } }.toMap()
                }
                when (status.status) {
                    "connected", "waiting" -> {
                        rebuildGuestList()
                        val maxGuests = (status.maxGuests ?: _state.value.maxGuests).coerceIn(1, 8)
                        // Prefer Agora remote count when available; API count covers slot occupancy.
                        val apiCount = (status.guestCount ?: 0).coerceAtLeast(0)
                        val count = maxOf(remoteGuestUids.size, apiCount)
                        val phase = if (count > 0) {
                            GuestCallPhase.CONNECTED
                        } else {
                            GuestCallPhase.WAITING
                        }
                        if (_state.value.phase == GuestCallPhase.WAITING ||
                            _state.value.phase == GuestCallPhase.CONNECTED
                        ) {
                            _state.value = _state.value.copy(
                                phase = phase,
                                guestCount = count,
                                maxGuests = maxGuests,
                                message = if (count > 0) {
                                    connectedMessage(count, maxGuests)
                                } else {
                                    waitingMessage(0, maxGuests)
                                }
                            )
                        }
                    }
                    "ended" -> {
                        leaveAgora()
                        remoteGuestUids.clear()
                        clearGuestTracking()
                        broadcastRepository.clearGuestPcm()
                        _state.value = GuestCallUiState(message = "Call ended")
                        break
                    }
                }
            }
        }
    }

    private fun applyGuestPresenceFromRemotes() = _state.update { cur ->
        if (cur.phase != GuestCallPhase.WAITING && cur.phase != GuestCallPhase.CONNECTED) return@update cur
        val count = remoteGuestUids.size
        val maxGuests = cur.maxGuests.coerceIn(1, 8)
        cur.copy(
            phase = if (count > 0) GuestCallPhase.CONNECTED else GuestCallPhase.WAITING,
            guestCount = count,
            message = if (count > 0) {
                connectedMessage(count, maxGuests)
            } else {
                waitingMessage(0, maxGuests)
            }
        )
    }

    private fun waitingMessage(count: Int, maxGuests: Int): String {
        val slots = if (maxGuests <= 1) {
            "Waiting for guest"
        } else {
            "Waiting for guests ($count/$maxGuests)"
        }
        return "$slots… Mic On puts voices on stream"
    }

    private fun connectedMessage(count: Int, maxGuests: Int): String {
        return if (maxGuests <= 1) {
            "Guest connected — Mic On puts you + guest on stream"
        } else {
            "Guests $count/$maxGuests — Mic On puts you + guests on stream"
        }
    }

    private suspend fun joinAsHost(
        appId: String,
        token: String,
        channel: String,
        uid: Int,
        sampleRate: Int,
        channelCount: Int
    ) = withContext(Dispatchers.Main) {
        leaveAgora(keepSession = true)
        recordSampleRate = sampleRate
        recordChannelCount = channelCount.coerceIn(1, 2)
        recordFrames.set(0)
        recordPeak.set(0)

        // Keep local mic/VU alive until Agora has joined — then hand over.
        // (Stopping AudioRecord on Invite click was killing VU immediately.)
        broadcastRepository.setGuestCallCapture(true)

        val appCtx = application.applicationContext
        val rtc = RtcEngine.create(appCtx, appId, eventHandler)
            ?: throw IllegalStateException("Agora engine create returned null")
        engine = rtc
        rtc.setChannelProfile(Constants.CHANNEL_PROFILE_COMMUNICATION)
        rtc.setAudioProfile(
            Constants.AUDIO_PROFILE_MUSIC_STANDARD,
            Constants.AUDIO_SCENARIO_CHATROOM
        )
        rtc.enableAudio()
        rtc.disableVideo()
        rtc.setDefaultAudioRoutetoSpeakerphone(true)
        rtc.enableLocalAudio(true)
        applyHostMuteToGuest(rtc)

        // samplesPerCall = total interleaved samples for 10ms (e.g. 882 @ 44.1k stereo).
        val samplesPerCall = (recordSampleRate / 100) * recordChannelCount
        rtc.setRecordingAudioFrameParameters(
            recordSampleRate,
            recordChannelCount,
            Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
            samplesPerCall
        )
        rtc.setPlaybackAudioFrameParameters(
            recordSampleRate,
            recordChannelCount,
            Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
            samplesPerCall
        )
        rtc.registerAudioFrameObserver(audioFrameObserver)
        // Per-guest voice levels (also drives the GUEST meter): every 300 ms, smoothed.
        rtc.enableAudioVolumeIndication(300, 3, false)

        val code = rtc.joinChannel(token, channel, uid, publishOptions())
        if (code != 0) {
            leaveAgora()
            throw IllegalStateException("joinChannel failed ($code)")
        }
        AppLogger.i(
            TAG,
            "Host joined; waiting to hand mic to Agora samplesPerCall=$samplesPerCall"
        )
    }

    private fun leaveAgora(keepSession: Boolean = false) {
        val rtc = engine
        engine = null
        if (rtc != null) {
            try {
                rtc.registerAudioFrameObserver(null)
                rtc.leaveChannel()
            } catch (e: Exception) {
                AppLogger.e(TAG, "leaveChannel error", e)
            }
            try {
                RtcEngine.destroy()
            } catch (e: Exception) {
                AppLogger.e(TAG, "RtcEngine.destroy error", e)
            }
        }
        // Return mic to FCZCaster (or stop if Mic Off and call ended).
        broadcastRepository.setAgoraOwnsMic(false)
        if (!keepSession) {
            broadcastRepository.setGuestCallCapture(false)
            broadcastRepository.clearGuestPcm()
            BroadcastForegroundService.endGuestCall(application)
        }
    }

    /** Push Agora's already-mixed remote playback into the single guest bus for the radio mix. */
    private fun feedGuestsToMixer(
        samplesPerChannel: Int,
        channels: Int,
        buffer: ByteBuffer?
    ) {
        if (buffer == null || samplesPerChannel <= 0 || channels <= 0) return
        if (_state.value.guestMuted) return
        val sampleCount = samplesPerChannel * channels
        if (playbackScratch.size < sampleCount) playbackScratch = ShortArray(sampleCount)
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.rewind()
        val ordered = buffer.asShortBuffer()
        val toCopy = minOf(sampleCount, ordered.remaining())
        if (toCopy <= 0) return
        ordered.get(playbackScratch, 0, toCopy)
        val srcCh = channels.coerceAtLeast(1)
        val dstCh = recordChannelCount.coerceIn(1, 2)
        if (srcCh == dstCh) {
            broadcastRepository.writeGuestPcm(playbackScratch, 0, toCopy)
            return
        }
        // Rare mismatch: convert without reallocating every callback when possible.
        val frames = toCopy / srcCh
        if (frames <= 0) return
        val outLen = frames * dstCh
        val out = ShortArray(outLen)
        if (srcCh == 1 && dstCh == 2) {
            for (i in 0 until frames) {
                val s = playbackScratch[i]
                out[i * 2] = s
                out[i * 2 + 1] = s
            }
        } else {
            for (i in 0 until frames) {
                val l = playbackScratch[i * srcCh].toInt()
                val r = if (srcCh > 1) playbackScratch[i * srcCh + 1].toInt() else l
                out[i] = ((l + r) / 2).toShort()
            }
        }
        broadcastRepository.writeGuestPcm(out, 0, outLen)
    }

    /**
     * Convert Agora record PCM into mixer layout (rate/channels) so Mic On puts host on stream.
     * Guest already hears host via Agora encode; this path is only for VU + radio mix.
     */
    private fun feedHostMicToMixer(
        samplesPerChannel: Int,
        channels: Int,
        samplesPerSec: Int,
        bytesPerSample: Int,
        buffer: ByteBuffer
    ) {
        val srcFrames = samplesPerChannel
        val srcCount = srcFrames * channels
        ensureScratch(srcCount)
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.rewind()
        val limitBytes = (srcCount * bytesPerSample).coerceAtMost(buffer.capacity())
        if (limitBytes >= 2) {
            buffer.limit(limitBytes)
        }
        val ordered = buffer.asShortBuffer()
        val toCopy = minOf(srcCount, ordered.remaining())
        if (toCopy <= 0) return
        ordered.get(shortScratch, 0, toCopy)

        // Downmix to mono floats at source rate.
        val srcMonoFrames = toCopy / channels
        if (srcMonoFrames <= 0) return
        if (monoScratch.size < srcMonoFrames) monoScratch = FloatArray(srcMonoFrames)
        var peak = 0
        if (channels <= 1) {
            for (i in 0 until srcMonoFrames) {
                val s = shortScratch[i].toInt()
                val a = if (s < 0) -s else s
                if (a > peak) peak = a
                monoScratch[i] = s.toFloat()
            }
        } else {
            var si = 0
            for (i in 0 until srcMonoFrames) {
                val l = shortScratch[si].toInt()
                val r = shortScratch[si + 1].toInt()
                si += channels
                val m = (l + r) / 2
                val a = if (m < 0) -m else m
                if (a > peak) peak = a
                monoScratch[i] = m.toFloat()
            }
        }
        if (peak > recordPeak.get()) recordPeak.set(peak)

        // Resample mono to mixer rate if needed.
        val dstRate = recordSampleRate
        val srcRate = if (samplesPerSec > 0) samplesPerSec else dstRate
        val dstMonoFrames = if (srcRate == dstRate) {
            srcMonoFrames
        } else {
            maxOf(1, ((srcMonoFrames.toLong() * dstRate) / srcRate).toInt())
        }
        if (resampleScratch.size < dstMonoFrames) resampleScratch = FloatArray(dstMonoFrames)
        if (srcRate == dstRate) {
            System.arraycopy(monoScratch, 0, resampleScratch, 0, srcMonoFrames)
        } else {
            val scale = (srcMonoFrames - 1).toFloat().coerceAtLeast(1f) / (dstMonoFrames - 1).coerceAtLeast(1)
            for (i in 0 until dstMonoFrames) {
                val srcPos = i * scale
                val i0 = srcPos.toInt().coerceIn(0, srcMonoFrames - 1)
                val i1 = (i0 + 1).coerceAtMost(srcMonoFrames - 1)
                val frac = srcPos - i0
                resampleScratch[i] = monoScratch[i0] * (1f - frac) + monoScratch[i1] * frac
            }
        }

        // Expand to mixer channel count.
        val dstCh = recordChannelCount
        val outLen = dstMonoFrames * dstCh
        if (mixerScratch.size < outLen) mixerScratch = ShortArray(outLen)
        var oi = 0
        for (i in 0 until dstMonoFrames) {
            val s = resampleScratch[i].toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            if (dstCh <= 1) {
                mixerScratch[oi++] = s
            } else {
                mixerScratch[oi++] = s
                mixerScratch[oi++] = s
                for (c in 2 until dstCh) mixerScratch[oi++] = s
            }
        }
        broadcastRepository.writeMicPcm(mixerScratch, 0, outLen)

        val n = recordFrames.incrementAndGet()
        if (n == 1 || n % 500 == 0) {
            AppLogger.i(
                TAG,
                "host→mixer #$n peak=${recordPeak.get()} src=${samplesPerSec}Hz/${channels}ch → ${dstRate}Hz/${dstCh}ch out=$outLen"
            )
        }
    }

    private suspend fun renewHostToken() {
        val code = _state.value.inviteCode
        val base = activeBaseUrl
        if (code.isBlank() || base.isBlank() || hostKey.isBlank()) return
        val result = runCatching { api.renew(base, code, hostKey) }.getOrNull()
        val token = result?.token
        if (result?.ok == true && !token.isNullOrBlank()) {
            engine?.renewToken(token)
            AppLogger.i(TAG, "Agora token renewed")
        } else {
            AppLogger.e(TAG, "Token renew failed: ${result?.error}")
        }
    }

    private fun ensureScratch(size: Int) {
        if (shortScratch.size < size) shortScratch = ShortArray(size)
    }

    private fun unusedParams(): AudioParams =
        AudioParams(
            recordSampleRate,
            recordChannelCount,
            Constants.RAW_AUDIO_FRAME_OP_MODE_READ_ONLY,
            recordSampleRate / 100
        )

    companion object {
        private const val TAG = "GuestCallController"
        /** ERR_JOIN_CHANNEL_REJECTED, ERR_INVALID_APP_ID, ERR_INVALID_CHANNEL_NAME,
         *  ERR_TOKEN_EXPIRED, ERR_INVALID_TOKEN, ERR_CONNECTION_INTERRUPTED(kicked) */
        private val FATAL_AGORA_ERRORS = setOf(17, 101, 102, 109, 110, 123)
    }
}
