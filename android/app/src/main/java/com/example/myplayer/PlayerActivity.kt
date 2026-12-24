package com.example.myplayer

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ScaleGestureDetector
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var player: ExoPlayer
    private lateinit var controlsOverlay: FrameLayout
    private lateinit var btnBack: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var btnPipTop: ImageButton
    private lateinit var btnAudioTrack: ImageButton
    private lateinit var btnSubtitle: ImageButton
    private lateinit var btnDecoder: TextView
    private lateinit var btnMore: ImageButton
    private lateinit var btnEqualizer: ImageButton
    private lateinit var btnSpeed: TextView
    private lateinit var btnScreenshot: ImageButton
    private lateinit var btnBgPlay: ImageButton
    private lateinit var btnRotate: ImageButton
    private lateinit var btnPip: ImageButton
    private lateinit var tvCurrent: TextView
    private lateinit var tvTotal: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var btnLock: ImageButton
    private lateinit var btnRewind: ImageButton
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var btnAspect: ImageButton
    private lateinit var btnResize: ImageButton
    private lateinit var equalizerPanel: LinearLayout
    private lateinit var btnCloseEq: ImageButton
    private lateinit var switchEq: SwitchCompat
    private lateinit var eqBand0: SeekBar
    private lateinit var eqBand1: SeekBar
    private lateinit var eqBand2: SeekBar
    private lateinit var eqBand3: SeekBar
    private lateinit var eqBand4: SeekBar
    private lateinit var brightnessBarContainer: LinearLayout
    private lateinit var tvBrightnessPercent: TextView
    private lateinit var brightnessFill: View
    private lateinit var volumeBarContainer: LinearLayout
    private lateinit var tvVolumePercent: TextView
    private lateinit var volumeFill: View
    private lateinit var tvGesture: TextView
    private lateinit var btnUnlock: ImageButton

    private var videoUri: Uri? = null
    private var videoTitle: String = ""
    private var currentMediaItem: MediaItem? = null

    private var resumePositionRestored = false
    private var durationMs: Long = 0L

    private var equalizer: Equalizer? = null
    private var equalizerEnabled = false

    private var decoderMode = DECODER_HW
    private var isLocked = false
    private var backgroundPlayEnabled = false
    private var currentAspect = ASPECT_FIT
    private var currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT

    private val handler = Handler(Looper.getMainLooper())
    private var controlsVisible = true
    private var hideControlsRunnable: Runnable? = null
    private var volumeHideRunnable: Runnable? = null
    private var brightnessHideRunnable: Runnable? = null
    private var gestureReadoutRunnable: Runnable? = null

    private var progressJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    private var swipeStartPosition = 0L
    private var swipeStartX = 0f
    private var swipeStartY = 0f
    private var swipeStartBrightness = 0.7f
    private var swipeStartVolume = 0.7f
    private var gestureMode = GESTURE_NONE
    private var swipeAreaWidth = 0
    private var swipeAreaHeight = 0

    private var scaleFactor = 1f
    private var currentBrightness = 0.7f
    private var currentVolume = 0.7f

    private var isSeekBarDragging = false
    private var pendingSeekAfterReady = -1L

    companion object {
        private const val TAG = "PlayerActivity"
        private const val PREFS_NAME = "myplayer_prefs"
        private const val KEY_POS_PREFIX = "pos_"

        private const val DECODER_HW = 0
        private const val DECODER_HW_PLUS = 1
        private const val DECODER_SW = 2

        private const val ASPECT_FIT = 0
        private const val ASPECT_STRETCH = 1
        private const val ASPECT_CROP = 2

        private const val GESTURE_NONE = 0
        private const val GESTURE_BRIGHTNESS = 1
        private const val GESTURE_VOLUME = 2
        private const val GESTURE_SEEK = 3

        private const val SEEK_DELTA_MS = 10_000L
        private const val CONTROLS_HIDE_DELAY = 3000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        videoUri = intent.getData ?: intent.getStringExtra("VIDEO_URI")?.let { Uri.parse(it) }
        videoTitle = intent.getStringExtra("VIDEO_TITLE") ?: videoUri?.lastPathSegment ?: "Video"

        if (videoUri == null) {
            Toast.makeText(this, "Invalid video URI", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentMediaItem = MediaItem.fromUri(videoUri!!)

        bindViews()
        setupPlayer()
        setupListeners()
        setupGestures()
        setupEqualizerPanel()
        enterImmersiveMode()
        updateTitle()
        startProgressUpdates()
        showControls()
    }

    private fun bindViews() {
        playerView = findViewById(R.id.playerView)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        btnBack = findViewById(R.id.btnBack)
        tvTitle = findViewById(R.id.tvTitle)
        btnPipTop = findViewById(R.id.btnPipTop)
        btnAudioTrack = findViewById(R.id.btnAudioTrack)
        btnSubtitle = findViewById(R.id.btnSubtitle)
        btnDecoder = findViewById(R.id.btnDecoder)
        btnMore = findViewById(R.id.btnMore)
        btnEqualizer = findViewById(R.id.btnEqualizer)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnScreenshot = findViewById(R.id.btnScreenshot)
        btnBgPlay = findViewById(R.id.btnBgPlay)
        btnRotate = findViewById(R.id.btnRotate)
        btnPip = findViewById(R.id.btnPip)
        tvCurrent = findViewById(R.id.tvCurrent)
        tvTotal = findViewById(R.id.tvTotal)
        seekBar = findViewById(R.id.seekBar)
        btnLock = findViewById(R.id.btnLock)
        btnRewind = findViewById(R.id.btnRewind)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnForward = findViewById(R.id.btnForward)
        btnAspect = findViewById(R.id.btnAspect)
        btnResize = findViewById(R.id.btnResize)
        equalizerPanel = findViewById(R.id.equalizerPanel)
        btnCloseEq = findViewById(R.id.btnCloseEq)
        switchEq = findViewById(R.id.switchEq)
        eqBand0 = findViewById(R.id.eqBand0)
        eqBand1 = findViewById(R.id.eqBand1)
        eqBand2 = findViewById(R.id.eqBand2)
        eqBand3 = findViewById(R.id.eqBand3)
        eqBand4 = findViewById(R.id.eqBand4)
        brightnessBarContainer = findViewById(R.id.brightnessBarContainer)
        tvBrightnessPercent = findViewById(R.id.tvBrightnessPercent)
        brightnessFill = findViewById(R.id.brightnessFill)
        volumeBarContainer = findViewById(R.id.volumeBarContainer)
        tvVolumePercent = findViewById(R.id.tvVolumePercent)
        volumeFill = findViewById(R.id.volumeFill)
        tvGesture = findViewById(R.id.tvGesture)
        btnUnlock = findViewById(R.id.btnUnlock)
    }

    private fun buildExtractorsFactory(): DefaultExtractorsFactory {
        return DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(false)
            .setMkvExtractorMaxInputSize(16 * 1024 * 1024)
    }

    private fun buildRenderersFactory(): DefaultRenderersFactory {
        return DefaultRenderersFactory(this).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            when (decoderMode) {
                DECODER_HW, DECODER_HW_PLUS -> setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    DefaultRenderersFactory.DEFAULT_MEDIA_CODEC_SELECTOR.getDecoderInfos(
                        mimeType, requiresSecureDecoder, requiresTunnelingDecoder
                    ).filter { !it.softwareOnly }
                }
                else -> setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    DefaultRenderersFactory.DEFAULT_MEDIA_CODEC_SELECTOR.getDecoderInfos(
                        mimeType, requiresSecureDecoder, requiresTunnelingDecoder
                    ).filter { it.softwareOnly }
                }
            }
        }
    }

    private fun setupPlayer() {
        val extractorsFactory = buildExtractorsFactory()
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)
        val renderersFactory = buildRenderersFactory()

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        player.setHandleAudioBecomingNoisy(true)

        playerView.player = player
        playerView.useController = false
        playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT

        player.addListener(buildPlayerListener())

        player.setMediaItem(currentMediaItem!!)
        player.prepare()
        player.playWhenReady = true
    }

    private fun buildPlayerListener(): Player.Listener {
        return object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = if (player.duration > 0) player.duration else 0L
                    updateDuration()
                    seekBar.max = durationMs.toInt().coerceAtLeast(1)
                    restoreResumePositionOnce()
                    if (pendingSeekAfterReady >= 0L) {
                        val target = pendingSeekAfterReady
                        pendingSeekAfterReady = -1L
                        if (player.isCurrentMediaItemSeekable) player.seekTo(target)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseIcon()
                if (isPlaying) scheduleHideControls() else cancelHideControls()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                playerView.resizeMode = currentResizeMode
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "Player error: ${error.errorCodeName}", error)
                Toast.makeText(this@PlayerActivity, "Playback error: ${error.errorCodeName}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreResumePositionOnce() {
        if (resumePositionRestored) return
        if (player.playbackState != Player.STATE_READY) return
        resumePositionRestored = true

        val uriKey = videoUri?.toString()?.hashCode()?.toString() ?: return
        val savedPos = prefs().getLong(KEY_POS_PREFIX + uriKey, 0L)
        if (savedPos > 1000L && player.duration > 0 && savedPos < player.duration - 2000L) {
            if (player.isCurrentMediaItemSeekable) player.seekTo(savedPos)
        }
    }

    private fun saveResumePosition() {
        val uriKey = videoUri?.toString()?.hashCode()?.toString() ?: return
        val pos = player.currentPosition
        val dur = if (player.duration > 0) player.duration else durationMs
        if (pos > 1000L && dur > 0 && pos < dur - 1000L) {
            prefs().edit().putLong(KEY_POS_PREFIX + uriKey, pos).apply()
        } else {
            prefs().edit().remove(KEY_POS_PREFIX + uriKey).apply()
        }
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun updateTitle() {
        tvTitle.text = videoTitle
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupListeners() {
        btnBack.setOnClickListener { finish() }
        btnPipTop.setOnClickListener { enterPip() }
        btnPip.setOnClickListener { enterPip() }
        btnAudioTrack.setOnClickListener { showAudioTrackDialog() }
        btnSubtitle.setOnClickListener { showSubtitleDialog() }
        btnDecoder.setOnClickListener { cycleDecoder() }
        btnMore.setOnClickListener { showMoreMenu() }
        btnEqualizer.setOnClickListener { toggleEqualizerPanel() }
        btnCloseEq.setOnClickListener { equalizerPanel.visibility = View.GONE }

        switchEq.setOnCheckedChangeListener { _, isChecked ->
            equalizerEnabled = isChecked
            if (isChecked) attachEqualizer() else detachEqualizer()
        }

        setupEqualizerBand(eqBand0, 0)
        setupEqualizerBand(eqBand1, 1)
        setupEqualizerBand(eqBand2, 2)
        setupEqualizerBand(eqBand3, 3)
        setupEqualizerBand(eqBand4, 4)

        btnSpeed.setOnClickListener { showSpeedDialog() }
        btnScreenshot.setOnClickListener { takeScreenshot() }
        btnBgPlay.setOnClickListener { toggleBackgroundPlay() }
        btnRotate.setOnClickListener { rotateScreen() }
        btnAspect.setOnClickListener { cycleAspect() }
        btnResize.setOnClickListener { cycleResizeMode() }
        btnLock.setOnClickListener { lockScreen() }
        btnUnlock.setOnClickListener { unlockScreen() }

        btnRewind.setOnClickListener {
            if (isLocked) return@setOnClickListener
            safeSeekBy(-SEEK_DELTA_MS)
            showControls()
        }

        btnForward.setOnClickListener {
            if (isLocked) return@setOnClickListener
            safeSeekBy(SEEK_DELTA_MS)
            showControls()
        }

        btnPlayPause.setOnClickListener {
            if (isLocked) return@setOnClickListener
            if (player.isPlaying) player.pause() else player.play()
            showControls()
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    tvCurrent.text = formatTime(progress.toLong())
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isSeekBarDragging = true
                cancelHideControls()
                try {
                    player.setScrubbingModeEnabled(true)
                } catch (_: Throwable) {
                }
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isSeekBarDragging = false
                val target = seekBar?.progress?.toLong() ?: return
                try {
                    player.setScrubbingModeEnabled(false)
                } catch (_: Throwable) {
                }
                safeSeekTo(target)
                showControls()
            }
        })
    }

    private fun safeSeekTo(targetMs: Long) {
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_BUFFERING) {
            pendingSeekAfterReady = targetMs
            return
        }
        if (!player.isCurrentMediaItemSeekable) {
            Toast.makeText(this, "File not seekable (missing cues)", Toast.LENGTH_SHORT).show()
            return
        }
        val dur = if (player.duration > 0) player.duration else durationMs
        val clamped = targetMs.coerceIn(0L, dur.coerceAtLeast(0L))
        player.seekTo(clamped)
    }

    private fun safeSeekBy(deltaMs: Long) {
        if (!player.isCurrentMediaItemSeekable) {
            Toast.makeText(this, "File not seekable (missing cues)", Toast.LENGTH_SHORT).show()
            return
        }
        val dur = if (player.duration > 0) player.duration else durationMs
        val target = (player.currentPosition + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        player.seekTo(target)
    }

    private fun setupEqualizerPanel() {
        equalizerPanel.visibility = View.GONE
        brightnessBarContainer.visibility = View.GONE
        volumeBarContainer.visibility = View.GONE
        tvGesture.visibility = View.GONE
        btnUnlock.visibility = View.GONE
    }

    private fun setupEqualizerBand(seekBar: SeekBar, bandIndex: Int) {
        seekBar.max = 2000
        seekBar.progress = 1000
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || !equalizerEnabled) return
                val eq = equalizer ?: return
                try {
                    val range = eq.bandLevelRange
                    val minLevel = range[0].toInt()
                    val maxLevel = range[1].toInt()
                    val normalized = (progress - 1000) / 1000f
                    val level = if (normalized >= 0f) {
                        (normalized * maxLevel).toInt()
                    } else {
                        (normalized * -minLevel).toInt().let { -it }
                    }
                    eq.setBandLevel(bandIndex.toShort(), level.toShort())
                } catch (e: Exception) {
                    Log.w(TAG, "Equalizer band error", e)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun toggleEqualizerPanel() {
        if (equalizerPanel.visibility == View.VISIBLE) {
            equalizerPanel.visibility = View.GONE
        } else {
            equalizerPanel.visibility = View.VISIBLE
            syncEqualizerUi()
        }
        showControls()
    }

    private fun syncEqualizerUi() {
        val eq = equalizer ?: return
        try {
            val range = eq.bandLevelRange
            val minLevel = range[0].toInt()
            val maxLevel = range[1].toInt()
            val numBands = eq.numberOfBands.toInt()
            val bands = listOf(eqBand0, eqBand1, eqBand2, eqBand3, eqBand4)
            for (i in 0 until minOf(numBands, bands.size)) {
                val level = eq.getBandLevel(i.toShort()).toInt()
                val normalized = if (level >= 0) {
                    if (maxLevel != 0) level.toFloat() / maxLevel else 0f
                } else {
                    if (minLevel != 0) level.toFloat() / minLevel else 0f
                }
                bands[i].progress = (1000 + (normalized * 1000).toInt()).coerceIn(0, 2000)
            }
        } catch (e: Exception) {
            Log.w(TAG, "syncEqualizerUi error", e)
        }
    }

    private fun attachEqualizer() {
        try {
            detachEqualizer()
            val sessionId = player.audioSessionId
            if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) {
                handler.postDelayed({ if (equalizerEnabled) attachEqualizer() }, 200)
                return
            }
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
            syncEqualizerUi()
        } catch (e: Exception) {
            Log.w(TAG, "attachEqualizer failed", e)
            equalizerEnabled = false
            switchEq.isChecked = false
        }
    }

    private fun detachEqualizer() {
        try {
            equalizer?.enabled = false
            equalizer?.release()
        } catch (_: Exception) {
        }
        equalizer = null
    }

    private fun cycleDecoder() {
        decoderMode = (decoderMode + 1) % 3
        btnDecoder.text = getDecoderLabel()
        rebuildPlayerAndReload()
    }

    private fun getDecoderLabel(): String = when (decoderMode) {
        DECODER_HW -> "HW"
        DECODER_HW_PLUS -> "HW+"
        else -> "SW"
    }

    private fun rebuildPlayerAndReload() {
        val pos = player.currentPosition
        val wasPlaying = player.playWhenReady
        val mediaItem = player.currentMediaItem ?: currentMediaItem ?: return

        detachEqualizer()

        playerView.player = null
        player.release()

        val extractorsFactory = buildExtractorsFactory()
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)
        val renderersFactory = buildRenderersFactory()

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        player.setHandleAudioBecomingNoisy(true)
        playerView.player = player
        playerView.useController = false
        playerView.resizeMode = currentResizeMode

        player.addListener(buildPlayerListener())

        player.setMediaItem(mediaItem)
        player.prepare()
        pendingSeekAfterReady = pos
        player.playWhenReady = wasPlaying

        if (equalizerEnabled) {
            handler.postDelayed({ if (equalizerEnabled) attachEqualizer() }, 300)
        }
    }

    private fun showAudioTrackDialog() {
        val tracks = player.currentTracks
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }

        if (audioGroups.isEmpty()) {
            Toast.makeText(this, "No audio tracks found", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = mutableListOf<String>()
        val groupRefs = mutableListOf<Pair<Tracks.Group, Int>>()

        for (group in audioGroups) {
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val lang = (format.language ?: "und").uppercase(Locale.getDefault())
                val label = format.label ?: ""
                val channels = format.channelCount
                val display = buildString {
                    append(lang)
                    if (label.isNotEmpty()) append(" - $label")
                    if (channels > 0) append(" - ${channels}ch")
                    if (group.isTrackSelected(i)) append(" (selected)")
                }
                labels.add(display)
                groupRefs.add(group to i)
            }
        }

        var selected = -1
        for (idx in groupRefs.indices) {
            val (g, i) = groupRefs[idx]
            if (g.isTrackSelected(i)) {
                selected = idx
                break
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Audio Track")
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, which ->
                val (group, trackIndex) = groupRefs[which]
                val override = TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(override)
                    .build()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSubtitleDialog() {
        val tracks = player.currentTracks
        val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

        val labels = mutableListOf<String>()
        labels.add("Off")

        val groupRefs = mutableListOf<Pair<Tracks.Group, Int>>()
        for (group in textGroups) {
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val lang = (format.language ?: "und").uppercase(Locale.getDefault())
                val label = format.label ?: ""
                val display = buildString {
                    append(lang)
                    if (label.isNotEmpty()) append(" - $label")
                    if (group.isTrackSelected(i)) append(" (selected)")
                }
                labels.add(display)
                groupRefs.add(group to i)
            }
        }

        if (labels.size == 1) {
            Toast.makeText(this, "No subtitles found", Toast.LENGTH_SHORT).show()
            return
        }

        var selected = 0
        for (idx in groupRefs.indices) {
            val (g, i) = groupRefs[idx]
            if (g.isTrackSelected(i)) {
                selected = idx + 1
                break
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Subtitle")
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, which ->
                if (which == 0) {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                } else {
                    val (group, trackIndex) = groupRefs[which - 1]
                    val override = TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(override)
                        .build()
                }
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMoreMenu() {
        val items = arrayOf("Audio Track", "Subtitle", "Decoder: ${getDecoderLabel()}")
        AlertDialog.Builder(this)
            .setTitle("More")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showAudioTrackDialog()
                    1 -> showSubtitleDialog()
                    2 -> cycleDecoder()
                }
            }
            .show()
    }

    private fun showSpeedDialog() {
        val speeds = arrayOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x")
        val values = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        AlertDialog.Builder(this)
            .setTitle("Playback Speed")
            .setItems(speeds) { _, which ->
                player.setPlaybackSpeed(values[which])
                btnSpeed.text = speeds[which].uppercase(Locale.getDefault())
            }
            .show()
    }

    private fun takeScreenshot() {
        val surfaceView = playerView.videoSurfaceView as? SurfaceView ?: run {
            Toast.makeText(this, "Surface not available", Toast.LENGTH_SHORT).show()
            return
        }
        if (surfaceView.width <= 0 || surfaceView.height <= 0) {
            Toast.makeText(this, "Surface not ready", Toast.LENGTH_SHORT).show()
            return
        }
        val bitmap = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(surfaceView, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val dir = File(getExternalFilesDir(null), "Pictures/MyPlayer")
                        dir.mkdirs()
                        val file = File(dir, "screenshot_${System.currentTimeMillis()}.png")
                        FileOutputStream(file).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                    }
                    Toast.makeText(this@PlayerActivity, "Screenshot saved", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(this@PlayerActivity, "Screenshot failed", Toast.LENGTH_SHORT).show()
            }
        }, handler)
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPictureInPictureMode()
        } else {
            Toast.makeText(this, "PiP requires Android 8+", Toast.LENGTH_SHORT).show()
        }
    }

    private fun lockScreen() {
        isLocked = true
        btnLock.visibility = View.GONE
        btnUnlock.visibility = View.VISIBLE
        btnBack.visibility = View.GONE
        tvTitle.visibility = View.GONE
        btnPipTop.visibility = View.GONE
        btnAudioTrack.visibility = View.GONE
        btnSubtitle.visibility = View.GONE
        btnDecoder.visibility = View.GONE
        btnMore.visibility = View.GONE
        btnEqualizer.visibility = View.GONE
        btnSpeed.visibility = View.GONE
        btnScreenshot.visibility = View.GONE
        btnBgPlay.visibility = View.GONE
        btnRotate.visibility = View.GONE
        btnPip.visibility = View.GONE
        btnRewind.visibility = View.GONE
        btnPlayPause.visibility = View.GONE
        btnForward.visibility = View.GONE
        btnAspect.visibility = View.GONE
        btnResize.visibility = View.GONE
        cancelHideControls()
    }

    private fun unlockScreen() {
        isLocked = false
        btnLock.visibility = View.VISIBLE
        btnUnlock.visibility = View.GONE
        btnBack.visibility = View.VISIBLE
        tvTitle.visibility = View.VISIBLE
        btnPipTop.visibility = View.VISIBLE
        btnAudioTrack.visibility = View.VISIBLE
        btnSubtitle.visibility = View.VISIBLE
        btnDecoder.visibility = View.VISIBLE
        btnMore.visibility = View.VISIBLE
        btnEqualizer.visibility = View.VISIBLE
        btnSpeed.visibility = View.VISIBLE
        btnScreenshot.visibility = View.VISIBLE
        btnBgPlay.visibility = View.VISIBLE
        btnRotate.visibility = View.VISIBLE
        btnPip.visibility = View.VISIBLE
        btnRewind.visibility = View.VISIBLE
        btnPlayPause.visibility = View.VISIBLE
        btnForward.visibility = View.VISIBLE
        btnAspect.visibility = View.VISIBLE
        btnResize.visibility = View.VISIBLE
        showControls()
    }

    private fun toggleBackgroundPlay() {
        backgroundPlayEnabled = !backgroundPlayEnabled
        btnBgPlay.setBackgroundResource(
            if (backgroundPlayEnabled) R.drawable.bg_circle_active else R.drawable.bg_circle_button
        )
        Toast.makeText(
            this,
            if (backgroundPlayEnabled) "Background play ON" else "Background play OFF",
            Toast.LENGTH_SHORT
        ).show()
        showControls()
    }

    private fun rotateScreen() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        showControls()
    }

    private fun cycleAspect() {
        currentAspect = (currentAspect + 1) % 3
        when (currentAspect) {
            ASPECT_FIT -> {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                Toast.makeText(this, "Aspect: Fit", Toast.LENGTH_SHORT).show()
            }
            ASPECT_STRETCH -> {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                Toast.makeText(this, "Aspect: Stretch", Toast.LENGTH_SHORT).show()
            }
            else -> {
                currentResizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                Toast.makeText(this, "Aspect: Crop", Toast.LENGTH_SHORT).show()
            }
        }
        playerView.resizeMode = currentResizeMode
        showControls()
    }

    private fun cycleResizeMode() {
        currentResizeMode = when (currentResizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        playerView.resizeMode = currentResizeMode
        showControls()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isLocked) {
                    toggleControls()
                    return true
                }
                toggleControls()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked) return true
                val width = playerView.width
                if (width <= 0) return true
                when {
                    e.x < width * 0.4f -> {
                        safeSeekBy(-SEEK_DELTA_MS)
                        showGestureText("-10s")
