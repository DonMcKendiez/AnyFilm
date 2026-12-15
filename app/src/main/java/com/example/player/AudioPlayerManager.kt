package com.example.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.example.data.preferences.PreferencesManager
import com.example.lyrics.LyricLine
import com.example.lyrics.LyricsRepository
import com.example.lyrics.LyricsUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatModeState { OFF, ALL, ONE }

data class EqPreset(
    val name: String,
    val bands10: List<Int> // 10 bands in millibels (-1500..1500) -> 31,62,125,250,500,1k,2k,4k,8k,16k
)

object AudioPlayerManager {
    private const val TAG = "AudioPlayerManager"

    val EQ_FREQUENCIES = listOf("31Hz", "62Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

    val PRESETS = listOf(
        EqPreset("Normal", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        EqPreset("Bass Booster", listOf(750, 650, 520, 320, 120, 0, 0, 120, 220, 260)),
        EqPreset("Vocal Booster", listOf(-250, -180, 0, 280, 540, 620, 520, 320, 120, 0)),
        EqPreset("Treble Booster", listOf(0, 0, 0, 80, 160, 280, 480, 650, 780, 840)),
        EqPreset("Pop", listOf(-120, 180, 420, 480, 340, 0, -120, -140, 220, 360)),
        EqPreset("HipHop", listOf(640, 560, 320, 180, -120, -120, 160, 280, 380, 440)),
        EqPreset("Rock", listOf(520, 380, 220, -120, -240, -120, 240, 460, 560, 620)),
        EqPreset("Custom", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var appContext: Context? = null
    private var prefs: PreferencesManager? = null
    private var lyricsRepo: LyricsRepository? = null

    private var player: ExoPlayer? = null
    private var crossfadePlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var hwEqualizer: Equalizer? = null
    private var hwBassBoost: BassBoost? = null

    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var crossfadeJob: Job? = null
    private var lyricsJob: Job? = null

    // Reactive Compose state
    val queue = mutableStateListOf<LocalAudioTrack>()
    var currentIndex by mutableIntStateOf(-1)
    var currentTrack by mutableStateOf<LocalAudioTrack?>(null)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var playbackSpeed by mutableFloatStateOf(1.0f)
    var shuffleEnabled by mutableStateOf(false)
    var repeatMode by mutableStateOf(RepeatModeState.OFF)
    var sleepTimerRemainingSec by mutableLongStateOf(0L)
    var isFullNowPlayingVisible by mutableStateOf(false)
    val likedUris = mutableStateListOf<String>()

    // Equalizer & AudioFX state
    var eqEnabled by mutableStateOf(true)
    var eqPresetName by mutableStateOf("Normal")
    val eqBands = mutableStateListOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    var bassBoostStrength by mutableIntStateOf(200)
    var crossfadeEnabled by mutableStateOf(false)
    var crossfadeDurationMs by mutableIntStateOf(4000)

    // Synced lyrics state
    var lyricsState by mutableStateOf<LyricsUiState>(LyricsUiState.Idle)
    var lyricsAnimationStyle by mutableStateOf(PreferencesManager.LYRICS_SPOTIFY_FOCUS)

    @OptIn(UnstableApi::class)
    fun initIfNeeded(context: Context) {
        if (player != null) return
        val app = context.applicationContext
        appContext = app
        val p = PreferencesManager(app)
        prefs = p
        lyricsRepo = LyricsRepository(app)

        // Hydrate EQ & Lyrics preferences
        eqEnabled = p.eqEnabled
        eqPresetName = p.eqPresetName
        val savedBands = p.eqBandLevels.split(',').mapNotNull { it.trim().toIntOrNull() }
        for (i in 0 until 10) {
            eqBands[i] = savedBands.getOrElse(i) { 0 }
        }
        bassBoostStrength = p.bassBoostStrength
        crossfadeEnabled = p.crossfadeEnabled
        crossfadeDurationMs = p.crossfadeDurationMs
        lyricsAnimationStyle = p.lyricsAnimationStyle

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(app)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) attachAudioEffects(exo.audioSessionId)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = exo.duration.coerceAtLeast(currentTrack?.durationMs ?: 0L)
                if (playbackState == Player.STATE_ENDED) {
                    handleTrackEnded()
                }
            }
        })

        player = exo
        if (p.lockscreenControlsEnabled) {
            runCatching {
                mediaSession = MediaSession.Builder(app, exo)
                    .setId("dmxplay_audio_session")
                    .build()
            }
        }
        startProgressLoop()
    }

    fun refreshPreferences(context: Context) {
        val p = prefs ?: PreferencesManager(context.applicationContext).also { prefs = it }
        lyricsAnimationStyle = p.lyricsAnimationStyle
        crossfadeEnabled = p.crossfadeEnabled
        crossfadeDurationMs = p.crossfadeDurationMs
        eqEnabled = p.eqEnabled
        applyAudioEffects()
    }

    fun playTracks(
        context: Context,
        tracks: List<LocalAudioTrack>,
        startIndex: Int = 0,
        openFullPlayer: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        initIfNeeded(context)
        queue.clear()
        queue.addAll(tracks)
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        playAtIndex(safeIdx, withCrossfade = false)
        if (openFullPlayer) isFullNowPlayingVisible = true
    }

    fun playSingleUri(context: Context, uri: Uri, title: String = "Audio Track") {
        val track = LocalAudioTrack(
            id = uri.toString().hashCode().toLong(),
            uri = uri.toString(),
            path = uri.path.orEmpty(),
            title = title,
            artist = "Local Media",
            album = "DMXplay",
            albumId = 0L,
            albumArtUri = "",
            durationMs = 0L,
            folderName = "Device",
            sizeBytes = 0L,
            dateAddedSec = System.currentTimeMillis() / 1000L
        )
        playTracks(context, listOf(track), 0, openFullPlayer = true)
    }

    fun playAtIndex(index: Int, withCrossfade: Boolean = crossfadeEnabled) {
        val exo = player ?: return
        if (index !in queue.indices) return

        val nextTrack = queue[index]
        val wasPlaying = exo.isPlaying

        if (withCrossfade && wasPlaying && crossfadeDurationMs >= 500 && currentTrack != null) {
            performCrossfadeTo(nextTrack, index)
        } else {
            currentIndex = index
            currentTrack = nextTrack
            exo.setMediaItem(buildMediaItem(nextTrack))
            exo.prepare()
            exo.setPlaybackSpeed(playbackSpeed)
            exo.playWhenReady = true
            positionMs = 0L
            durationMs = nextTrack.durationMs
            loadLyricsForTrack(nextTrack)
        }
    }

    private fun performCrossfadeTo(nextTrack: LocalAudioTrack, nextIndex: Int) {
        val app = appContext ?: return
        val active = player ?: return
        crossfadeJob?.cancel()

        // Move active player to outgoing fade-out player and spin up clean incoming on main
        runCatching { crossfadePlayer?.release() }
        val outgoing = active
        crossfadePlayer = outgoing

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val incoming = ExoPlayer.Builder(app)
            .setAudioAttributes(audioAttrs, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        incoming.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) attachAudioEffects(incoming.audioSessionId)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffects(audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = incoming.duration.coerceAtLeast(currentTrack?.durationMs ?: 0L)
                if (playbackState == Player.STATE_ENDED) handleTrackEnded()
            }
        })

        player = incoming
        runCatching {
            mediaSession?.release()
            if (prefs?.lockscreenControlsEnabled == true) {
                mediaSession = MediaSession.Builder(app, incoming)
                    .setId("dmxplay_audio_session_${System.currentTimeMillis()}")
                    .build()
            }
        }

        currentIndex = nextIndex
        currentTrack = nextTrack
        incoming.volume = 0.05f
        incoming.setMediaItem(buildMediaItem(nextTrack))
        incoming.prepare()
        incoming.setPlaybackSpeed(playbackSpeed)
        incoming.playWhenReady = true
        positionMs = 0L
        durationMs = nextTrack.durationMs
        loadLyricsForTrack(nextTrack)

        val steps = 20
        val stepDelay = (crossfadeDurationMs / steps).coerceAtLeast(25)
        crossfadeJob = scope.launch {
            for (s in 1..steps) {
                val frac = s.toFloat() / steps.toFloat()
                runCatching {
                    incoming.volume = frac
                    outgoing.volume = (1f - frac).coerceAtLeast(0f)
                }
                delay(stepDelay.toLong())
            }
            runCatching {
                outgoing.stop()
                outgoing.release()
                if (crossfadePlayer === outgoing) crossfadePlayer = null
            }
        }
    }

    private fun buildMediaItem(track: LocalAudioTrack): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
        if (track.albumArtUri.isNotBlank()) {
            runCatching { metaBuilder.setArtworkUri(Uri.parse(track.albumArtUri)) }
        }
        return MediaItem.Builder()
            .setUri(track.uri)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun seekTo(ms: Long) {
        val exo = player ?: return
        val safe = ms.coerceAtLeast(0L)
        exo.seekTo(safe)
        positionMs = safe
    }

    fun skipNext() {
        if (queue.isEmpty()) return
        val nextIdx = if (shuffleEnabled && queue.size > 1) {
            val candidates = queue.indices.filter { it != currentIndex }
            candidates.random()
        } else {
            if (currentIndex + 1 < queue.size) currentIndex + 1 else 0
        }
        playAtIndex(nextIdx, withCrossfade = crossfadeEnabled)
    }

    fun skipPrevious() {
        val exo = player ?: return
        if (exo.currentPosition > 4000L) {
            seekTo(0L)
            return
        }
        if (queue.isEmpty()) return
        val prevIdx = if (currentIndex - 1 >= 0) currentIndex - 1 else queue.lastIndex
        playAtIndex(prevIdx, withCrossfade = false)
    }

    fun toggleShuffle() {
        shuffleEnabled = !shuffleEnabled
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatModeState.OFF -> RepeatModeState.ALL
            RepeatModeState.ALL -> RepeatModeState.ONE
            RepeatModeState.ONE -> RepeatModeState.OFF
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        playbackSpeed = clamped
        player?.setPlaybackSpeed(clamped)
    }

    fun toggleLikeCurrent() {
        val uri = currentTrack?.uri ?: return
        if (likedUris.contains(uri)) likedUris.remove(uri) else likedUris.add(uri)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            sleepTimerRemainingSec = 0L
            return
        }
        sleepTimerRemainingSec = minutes * 60L
        sleepTimerJob = scope.launch {
            while (sleepTimerRemainingSec > 0L && isActive) {
                delay(1000L)
                sleepTimerRemainingSec--
            }
            if (sleepTimerRemainingSec == 0L) {
                player?.pause()
            }
        }
    }

    fun setEqEnabledState(enabled: Boolean) {
        eqEnabled = enabled
        prefs?.eqEnabled = enabled
        applyAudioEffects()
    }

    fun selectEqPreset(preset: EqPreset) {
        eqPresetName = preset.name
        for (i in 0 until 10) {
            eqBands[i] = preset.bands10.getOrElse(i) { 0 }
        }
        prefs?.eqPresetName = preset.name
        prefs?.eqBandLevels = eqBands.joinToString(",")
        applyAudioEffects()
    }

    fun updateEqBand(index: Int, levelMb: Int) {
        if (index !in 0..9) return
        eqBands[index] = levelMb.coerceIn(-1500, 1500)
        eqPresetName = "Custom"
        prefs?.eqPresetName = "Custom"
        prefs?.eqBandLevels = eqBands.joinToString(",")
        applyAudioEffects()
    }

    fun setBassBoost(strength: Int) {
        bassBoostStrength = strength.coerceIn(0, 1000)
        prefs?.bassBoostStrength = bassBoostStrength
        applyAudioEffects()
    }

    fun setCrossfadeConfig(enabled: Boolean, durationMs: Int) {
        crossfadeEnabled = enabled
        crossfadeDurationMs = durationMs.coerceIn(500, 12000)
        prefs?.crossfadeEnabled = enabled
        prefs?.crossfadeDurationMs = crossfadeDurationMs
    }

    fun loadLyricsForTrack(track: LocalAudioTrack? = currentTrack, forceRefreshOnline: Boolean = false) {
        val target = track ?: return
        val repo = lyricsRepo ?: return
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            lyricsState = LyricsUiState.Loading(
                if (forceRefreshOnline) "Searching LRCLIB & online lyrics..."
                else "Checking synced lyrics..."
            )
            lyricsState = repo.loadLyrics(
                mediaUri = target.uri,
                title = target.title,
                artist = target.artist,
                durationMs = target.durationMs.coerceAtLeast(durationMs),
                localPath = target.path,
                forceRefreshOnline = forceRefreshOnline
            )
        }
    }

    fun generateAiLyricsForCurrent() {
        val target = currentTrack ?: return
        val repo = lyricsRepo ?: return
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            lyricsState = LyricsUiState.Loading("Generating Gemini AI synced lyrics...")
            lyricsState = repo.generateWithAi(
                mediaUri = target.uri,
                title = target.title,
                artist = target.artist,
                durationMs = target.durationMs.coerceAtLeast(durationMs).coerceAtLeast(180_000L)
            )
        }
    }

    fun saveManualLyricsForCurrent(lines: List<LyricLine>) {
        val target = currentTrack ?: return
        val repo = lyricsRepo ?: return
        scope.launch {
            val saved = repo.saveManualLyrics(
                mediaUri = target.uri,
                title = target.title,
                artist = target.artist,
                lines = lines,
                localPath = target.path
            )
            lyricsState = LyricsUiState.Success(saved)
        }
    }

    private fun handleTrackEnded() {
        if (repeatMode == RepeatModeState.ONE) {
            playAtIndex(currentIndex, withCrossfade = false)
            return
        }
        if (currentIndex + 1 < queue.size || repeatMode == RepeatModeState.ALL || shuffleEnabled) {
            skipNext()
        } else {
            isPlaying = false
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var triggeredAutoCrossfadeForUri: String? = null
            while (isActive) {
                val exo = player
                if (exo != null && exo.isPlaying) {
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    val dur = exo.duration.coerceAtLeast(currentTrack?.durationMs ?: 0L)
                    positionMs = pos
                    if (dur > 0L) durationMs = dur

                    if (
                        crossfadeEnabled &&
                        dur > crossfadeDurationMs + 3000L &&
                        dur - pos in 200L..crossfadeDurationMs.toLong() &&
                        queue.size > 1 &&
                        repeatMode != RepeatModeState.ONE &&
                        triggeredAutoCrossfadeForUri != currentTrack?.uri
                    ) {
                        triggeredAutoCrossfadeForUri = currentTrack?.uri
                        skipNext()
                    }
                }
                delay(180L)
            }
        }
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        runCatching {
            hwEqualizer?.release()
            hwBassBoost?.release()
            hwEqualizer = Equalizer(0, audioSessionId)
            hwBassBoost = BassBoost(0, audioSessionId)
            applyAudioEffects()
        }.onFailure {
            Log.w(TAG, "Hardware Equalizer unavailable on device", it)
        }
    }

    private fun applyAudioEffects() {
        val eq = hwEqualizer
        if (eq != null) {
            runCatching {
                eq.enabled = eqEnabled
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                for (hwBand in 0 until numBands) {
                    // Interpolate 10 virtual bands smoothly across hardware bands
                    val mappedIdx = ((hwBand.toFloat() / (numBands - 1).coerceAtLeast(1)) * 9f).toInt().coerceIn(0, 9)
                    val targetMb = eqBands[mappedIdx].coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(hwBand.toShort(), targetMb)
                }
            }
        }
        val bb = hwBassBoost
        if (bb != null) {
            runCatching {
                bb.enabled = eqEnabled && bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
        }
    }

    fun releaseAll() {
        progressJob?.cancel()
        sleepTimerJob?.cancel()
        crossfadeJob?.cancel()
        lyricsJob?.cancel()
        runCatching { hwEqualizer?.release() }
        runCatching { hwBassBoost?.release() }
        runCatching { mediaSession?.release() }
        runCatching { crossfadePlayer?.release() }
        runCatching { player?.release() }
        hwEqualizer = null
        hwBassBoost = null
        mediaSession = null
        crossfadePlayer = null
        player = null
    }
}
