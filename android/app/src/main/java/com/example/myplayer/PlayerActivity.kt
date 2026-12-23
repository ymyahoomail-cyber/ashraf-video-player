package com.example.myplayer

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.ScaleGestureDetector
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

@UnstableApi
class PlayerActivity : AppCompatActivity() {

    // ==================== Views ====================
    private lateinit var playerView: PlayerView
    private lateinit var controlsOverlay: View
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private lateinit var btnBack: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var btnPipTop: ImageButton
    private lateinit var btnAudioTrack: ImageButton
    private lateinit var btnSubtitle: ImageButton
    private lateinit var btnDecoder: Button
    private lateinit var btnMore: ImageButton
    private lateinit var btnEqualizer: ImageButton
    private lateinit var btnSpeed: Button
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
    private lateinit var equalizerPanel: View
    private lateinit var switchEq: SwitchCompat
    private lateinit var btnCloseEq: ImageButton
    private lateinit var eqBand0: SeekBar
    private lateinit var eqBand1: SeekBar
    private lateinit var eqBand2: SeekBar
    private lateinit var eqBand3: SeekBar
    private lateinit var eqBand4: SeekBar
    private lateinit var brightnessBarContainer: View
    private lateinit var tvBrightnessPercent: TextView
    private lateinit var brightnessFill: View
    private lateinit var volumeBarContainer: View
    private lateinit var tvVolumePercent: TextView
    private lateinit var volumeFill: View
    private lateinit var tvGesture: TextView
    private lateinit var btnUnlock: ImageButton

    // ==================== Player ====================
    private lateinit var player: ExoPlayer
    private var currentUri: Uri? = null
    private var videoTitle: String = ""
    private var currentMediaItem: MediaItem? = null

    // ==================== State ====================
    private var isLocked = false
    private var isBackgroundPlay = false
    private var isControlsVisible = true
    private var currentSpeed = 1.0f
    private var currentAspectIndex = 0
    private var currentDecoderMode = 0 // 0=HW, 1=HW+, 2=SW
    private var currentRotation = 0

    // ==================== Gesture ====================
    private lateinit var gestureDetector: GestureDetector
    private lateinit var scaleDetector: ScaleGestureDetector
    private var gestureLocked = false
    private var isSwipingVertical = false
    private var isDraggingSeekBar = false
    private var swipeAccumulatedDx = 0f
    private var swipeAccumulatedDy = 0f
    private var swipeStartPosition = 0L
    private var swipeStartBrightness = 0f
    private var swipeStartVolume = 0f
    private val swipeThreshold = 60f
    private var isSeekingByGesture = false

    // ==================== Equalizer ====================
    private var equalizer: Equalizer? = null
    private val eqSeekBars = mutableListOf<SeekBar>()

    // ==================== Handler & Coroutine ====================
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var hideBarsRunnable: Runnable? = null
    private var progressUpdateJob: Job? = null

    // ==================== Prefs ====================
    private val prefs by lazy { getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE) }

    // ==================== Lifecycle ====================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        bindViews()
        setupPlayer()
        setupGestures()
        setupControls()
        setupEqualizerPanel()
        loadMedia()
        enterImmersiveMode()
        startProgressUpdates()
    }

    override fun onPause() {
        super.onPause()
        saveResumePosition()
        if (!isBackgroundPlay && !isInPictureInPictureMode) {
            if (::player.isInitialized && player.isPlaying) {
                player.pause()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        saveResumePosition()
        progressUpdateJob?.cancel()
        hideBarsRunnable?.let { handler.removeCallbacks(it) }
        handler.removeCallbacksAndMessages(null)
        try {
            equalizer?.release()
        } catch (_: Exception) {}
        equalizer = null
        if (::player.isInitialized) {
            player.release()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enterImmersiveMode()
    }

    // ==================== Bind ====================
    private fun bindViews() {
        playerView = findViewById(R.id.playerView)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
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
        switchEq = findViewById(R.id.switchEq)
        btnCloseEq = findViewById(R.id.btnCloseEq)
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

    // ==================== Player Setup ====================
    private fun setupPlayer() {
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setExtractorsFactory(extractorsFactory)

        val renderersFactory = DefaultRenderersFactory(this)
            .setExtensionRendererMode(
                when (currentDecoderMode) {
                    0 -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                    1 -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                    else -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                }
            )

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        playerView.player = player
        playerView.useController = false

        player.seekParameters = SeekParameters.CLOSEST_SYNC

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    updateDuration()
                    attachEqualizer()
                    if (!isSeekingByGesture) {
                        restoreResumePositionOnce()
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseIcon(isPlaying)
                if (isPlaying) scheduleHideControls() else cancelHideControls()
            }

            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@PlayerActivity,
                    "Playback error: ${error.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }

            override fun onTracksChanged(tracks: Tracks) {
                // Track list refresh handled on-demand via dialogs
            }
        })
    }

    private var resumeRestored = false

    private fun restoreResumePositionOnce() {
        if (resumeRestored) return
        resumeRestored = true
        val uriKey = currentUri?.toString() ?: return
        val savedPos = prefs.getLong("pos_$uriKey", 0L)
        if (savedPos > 0 && player.duration > 0 && savedPos < player.duration - 1000) {
            player.seekTo(savedPos)
        }
    }

    private fun restoreResumePosition() {
        restoreResumePositionOnce()
    }

    private fun saveResumePosition() {
        val uriKey = currentUri?.toString() ?: return
        if (!::player.isInitialized) return
        val pos = player.currentPosition
        if (pos > 0) {
            prefs.edit().putLong("pos_$uriKey", pos).apply()
        }
    }

    // ==================== Load Media ====================
    private fun loadMedia() {
        val uriString = intent.getStringExtra("VIDEO_URI")
        videoTitle = intent.getStringExtra("VIDEO_TITLE") ?: "Video"
        if (uriString.isNullOrEmpty()) {
            Toast.makeText(this, "No video URI", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentUri = Uri.parse(uriString)
        tvTitle.text = videoTitle

        val item = MediaItem.fromUri(currentUri!!)
        currentMediaItem = item
        player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = true
    }

    private fun reloadCurrentMediaItem() {
        val item = currentMediaItem ?: return
        player.setMediaItem(item)
        player.prepare()
    }

    // ==================== Equalizer ====================
    private fun setupEqualizerPanel() {
        eqSeekBars.clear()
        eqSeekBars.add(eqBand0)
        eqSeekBars.add(eqBand1)
        eqSeekBars.add(eqBand2)
        eqSeekBars.add(eqBand3)
        eqSeekBars.add(eqBand4)

        for ((index, sb) in eqSeekBars.withIndex()) {
            sb.max = 2000
            sb.progress = 1000
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && switchEq.isChecked) {
                        applyBandLevel(index, progress - 1000)
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }

        switchEq.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                attachEqualizer()
                equalizer?.enabled = true
            } else {
                equalizer?.enabled = false
            }
        }

        btnCloseEq.setOnClickListener {
            equalizerPanel.visibility = View.GONE
        }
    }

    private fun attachEqualizer() {
        if (!::player.isInitialized) return
        val sessionId = player.audioSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return

        try {
            equalizer?.release()
            equalizer = Equalizer(0, sessionId).apply {
                enabled = switchEq.isChecked
                val range = bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val bandCount = numberOfBands.toInt()
                val uiBands = min(eqSeekBars.size, bandCount)
                for (i in 0 until uiBands) {
                    setBandLevel(i.toShort(), 0)
                }
                for (i in 0 until uiBands) {
                    val sb = eqSeekBars[i]
                    sb.max = maxLevel - minLevel
                    sb.progress = -minLevel
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Equalizer unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyBandLevel(band: Int, level: Int) {
        try {
            equalizer?.setBandLevel(band.toShort(), level.toShort())
        } catch (_: Exception) {}
    }

    // ==================== Gesture ====================
    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isLocked) return false
                toggleControls()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked || gestureLocked) return false
                val screenWidth = resources.displayMetrics.widthPixels
                when {
                    e.x < screenWidth / 3 -> safeSeek(player.currentPosition - 10000, "-10s")
                    e.x > screenWidth * 2 / 3 -> safeSeek(player.currentPosition + 10000, "+10s")
                    else -> togglePlayPause()
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (isLocked || gestureLocked) return false
                if (e1 == null) return false

                swipeAccumulatedDx += distanceX
                swipeAccumulatedDy += distanceY

                if (!isSwipingVertical &&
                    abs(swipeAccumulatedDx) > abs(swipeAccumulatedDy) &&
                    abs(swipeAccumulatedDx) > swipeThreshold
                ) {
                    val duration = player.duration
                    if (duration <= 0) return true
                    val screenW = resources.displayMetrics.widthPixels.toFloat()
                    val deltaMs = (-swipeAccumulatedDx / screenW * 60000f).toLong()
                    val target = (swipeStartPosition + deltaMs).coerceIn(0L, duration)
                    isSeekingByGesture = true
                    if (player.isCurrentMediaItemSeekable) {
                        player.seekTo(target)
                    }
                    showGestureText(formatTime(target))
                    return true
                } else if (abs(swipeAccumulatedDy) > abs(swipeAccumulatedDx) &&
                    abs(swipeAccumulatedDy) > swipeThreshold
                ) {
                    isSwipingVertical = true
                    val screenH = resources.displayMetrics.heightPixels.toFloat()
                    val delta = -swipeAccumulatedDy / screenH
                    val halfW = resources.displayMetrics.widthPixels / 2
                    if (e1.x < halfW) {
                        adjustBrightness(delta)
                    } else {
                        adjustVolume(delta)
                    }
                    return true
                }
                return false
            }
        })

        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (isLocked) return false
                val surface = playerView.videoSurfaceView ?: return false
                val newScale = (surface.scaleX * detector.scaleFactor).coerceIn(0.5f, 3.0f)
                surface.scaleX = newScale
                surface.scaleY = newScale
                showGestureText("${(newScale * 100).toInt()}%")
                return true
            }
        })

        playerView.setOnTouchListener { _, event ->
            if (isLocked) return@setOnTouchListener true
            handleTouch(event)
            true
        }
    }

    private fun handleTouch(event: MotionEvent) {
        if (isTouchOnControl(event)) {
            gestureLocked = true
            return
        }
        gestureLocked = false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeAccumulatedDx = 0f
                swipeAccumulatedDy = 0f
                isSwipingVertical = false
                isSeekingByGesture = false
                swipeStartPosition = if (::player.isInitialized) player.currentPosition else 0L
                swipeStartBrightness = currentScreenBrightness()
                swipeStartVolume = currentVolumeFraction()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isSwipingVertical = false
                swipeAccumulatedDx = 0f
                swipeAccumulatedDy = 0f
                isSeekingByGesture = false
            }
        }

        gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)
    }

    private fun isTouchOnControl(event: MotionEvent): Boolean {
        val views = listOf(
            seekBar, btnPlayPause, btnRewind, btnForward, btnBack,
            btnLock, btnUnlock, btnBgPlay, btnPip, btnPipTop, btnEqualizer,
            btnSpeed, btnScreenshot, btnRotate, btnMore, btnAudioTrack,
            btnSubtitle, btnDecoder, btnAspect, btnResize, topBar, bottomBar,
            equalizerPanel
        )
        val rx = event.rawX.toInt()
        val ry = event.rawY.toInt()
        for (v in views) {
            if (v.visibility != View.VISIBLE) continue
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            val rect = Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
            if (rect.contains(rx, ry)) return true
        }
        return false
    }

    // ==================== Safe Seek ====================
    private fun safeSeek(targetMs: Long, label: String) {
        if (!::player.isInitialized) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return
        if (!player.isCurrentMediaItemSeekable) {
            Toast.makeText(this, "This file is not seekable", Toast.LENGTH_SHORT).show()
            return
        }
        val clamped = targetMs.coerceIn(0L, duration)
        player.seekTo(clamped)
        showGestureText(label)
    }

    private fun showGestureText(text: String) {
        tvGesture.text = text
        tvGesture.visibility = View.VISIBLE
        handler.removeCallbacks(gestureHideRunnable)
        handler.postDelayed(gestureHideRunnable, 800)
    }

    private val gestureHideRunnable = Runnable { tvGesture.visibility = View.GONE }

    // ==================== Controls ====================
    private fun setupControls() {
        btnBack.setOnClickListener { saveResumePosition(); finish() }
        btnPlayPause.setOnClickListener { togglePlayPause() }
        btnRewind.setOnClickListener { safeSeek(player.currentPosition - 10000, "-10s") }
        btnForward.setOnClickListener { safeSeek(player.currentPosition + 10000, "+10s") }
        btnLock.setOnClickListener { lockScreen(true) }
        btnUnlock.setOnClickListener { lockScreen(false) }
        btnBgPlay.setOnClickListener { toggleBackgroundPlay() }
        btnPip.setOnClickListener { enterPip() }
        btnPipTop.setOnClickListener { enterPip() }
        btnEqualizer.setOnClickListener { toggleEqualizerPanel() }
        btnSpeed.setOnClickListener { showSpeedDialog() }
        btnScreenshot.setOnClickListener { takeScreenshot() }
        btnRotate.setOnClickListener { rotateScreen() }
        btnAspect.setOnClickListener { cycleAspectRatio() }
        btnResize.setOnClickListener { cycleResizeMode() }
        btnMore.setOnClickListener { showMoreDialog() }
        btnAudioTrack.setOnClickListener { showAudioTrackDialog() }
        btnSubtitle.setOnClickListener { showSubtitleDialog() }
        btnDecoder.setOnClickListener { showDecoderDialog() }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    tvCurrent.text = formatTime(progress.toLong())
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {
                isDraggingSeekBar = true
                cancelHideControls()
            }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                isDraggingSeekBar = false
                val target = sb?.progress?.toLong() ?: 0L
                if (player.isCurrentMediaItemSeekable) {
                    player.seekTo(target)
                }
                scheduleHideControls()
            }
        })
    }

    private fun togglePlayPause() {
        if (player.isPlaying) player.pause() else player.play()
    }

    private fun updatePlayPauseIcon(isPlaying: Boolean) {
        btnPlayPause.setImageResource(
            if (isPlaying) android.R.drawable.ic_media_pause
            else android.R.drawable.ic_media_play
        )
    }

    private fun lockScreen(lock: Boolean) {
        isLocked = lock
        btnLock.visibility = if (lock) View.GONE else View.VISIBLE
        btnUnlock.visibility = if (lock) View.VISIBLE else View.GONE
        if (lock) {
            controlsOverlay.visibility = View.GONE
        } else {
            controlsOverlay.visibility = View.VISIBLE
            showControls()
        }
    }

    private fun toggleBackgroundPlay() {
        isBackgroundPlay = !isBackgroundPlay
        btnBgPlay.setBackgroundResource(
            if (isBackgroundPlay) R.drawable.bg_circle_active
            else R.drawable.bg_circle_button
        )
        Toast.makeText(
            this,
            if (isBackgroundPlay) "Background audio: enabled"
            else "Background audio: disabled",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    private fun toggleEqualizerPanel() {
        equalizerPanel.visibility =
            if (equalizerPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun showSpeedDialog() {
        val speeds = arrayOf("0.5X", "0.75X", "1X", "1.25X", "1.5X", "2X")
        val values = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        AlertDialog.Builder(this)
            .setTitle("Playback Speed")
            .setItems(speeds) { _, which ->
                currentSpeed = values[which]
                player.setPlaybackSpeed(currentSpeed)
                btnSpeed.text = speeds[which]
            }
            .show()
    }

    private fun rotateScreen() {
        val surface = playerView.videoSurfaceView
        currentRotation = (currentRotation + 90) % 360
        surface?.rotation = currentRotation.toFloat()
        showGestureText("Rotate $currentRotation°")
    }

    private fun cycleAspectRatio() {
        val modes = intArrayOf(
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
        )
        val labels = arrayOf("Fit", "Crop", "Stretch")
        currentAspectIndex = (currentAspectIndex + 1) % modes.size
        playerView.resizeMode = modes[currentAspectIndex]
        showGestureText(labels[currentAspectIndex])
    }

    private fun cycleResizeMode() {
        val next = (playerView.resizeMode + 1) % 5
        playerView.resizeMode = next
        showGestureText("Mode $next")
    }

    private fun showMoreDialog() {
        val options = arrayOf("Audio Track", "Subtitle", "Aspect Ratio", "Resize Mode")
        AlertDialog.Builder(this)
            .setTitle("More")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAudioTrackDialog()
                    1 -> showSubtitleDialog()
                    2 -> cycleAspectRatio()
                    3 -> cycleResizeMode()
                }
            }
            .show()
    }

    private fun showAudioTrackDialog() {
        val tracks = player.currentTracks
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        if (audioGroups.isEmpty()) {
            Toast.makeText(this, "No audio track info", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Audio track: default", Toast.LENGTH_SHORT).show()
    }

    private fun showSubtitleDialog() {
        Toast.makeText(this, "Subtitles: default", Toast.LENGTH_SHORT).show()
    }

    private fun showDecoderDialog() {
        val options = arrayOf("HW (Hardware)", "HW+ (Extension fallback)", "SW (Software)")
        AlertDialog.Builder(this)
            .setTitle("Decoder Mode")
            .setSingleChoiceItems(options, currentDecoderMode) { dialog, which ->
                currentDecoderMode = which
                btnDecoder.text = when (which) { 0 -> "HW"; 1 -> "HW+"; else -> "SW" }
                dialog.dismiss()
                rebuildPlayerAndReload()
            }
            .show()
    }

    private fun rebuildPlayerAndReload() {
        if (!::player.isInitialized) return
        val pos = player.currentPosition
        val wasPlaying = player.isPlaying
        try {
            equalizer?.release()
        } catch (_: Exception) {}
        equalizer = null
        player.release()
        resumeRestored = true
        setupPlayer()
        val item = currentMediaItem ?: return
        player.setMediaItem(item)
        player.prepare()
        player.seekTo(pos)
        player.playWhenReady = wasPlaying
        attachEqualizer()
        updatePlayPauseIcon(wasPlaying)
    }

    // ==================== PixelCopy Screenshot ====================
    private fun takeScreenshot() {
        val surfaceView = playerView.videoSurfaceView as? SurfaceView
        if (surfaceView == null || surfaceView.width <= 0 || surfaceView.height <= 0) {
            Toast.makeText(this, "Surface not ready", Toast.LENGTH_SHORT).show()
            return
        }
        val bmp = Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
        val thread = HandlerThread("PixelCopier").apply { start() }
        val h = Handler(thread.looper)
        PixelCopy.request(surfaceView, bmp, { result ->
            thread.quitSafely()
            if (result == PixelCopy.SUCCESS) {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { saveBitmapToGallery(bmp) }
                    if (saved) {
                        Toast.makeText(this@PlayerActivity, "Screenshot saved", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@PlayerActivity, "Screenshot failed", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                runOnUiThread {
                    Toast.makeText(this@PlayerActivity, "Screenshot failed", Toast.LENGTH_SHORT).show()
                }
            }
        }, h)
    }

    private fun saveBitmapToGallery(bitmap: Bitmap): Boolean {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val filename = "MyPlayer_${stamp}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MyPlayer")
                }
            }
            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // ==================== Brightness / Volume Bars ====================
    private fun currentScreenBrightness(): Float {
        val a = window.attributes
        return if (a.screenBrightness < 0) 0.5f else a.screenBrightness
    }

    private fun adjustBrightness(delta: Float) {
        val attrs = window.attributes
        val current = currentScreenBrightness()
        val newVal = (current + delta * 0.5f).coerceIn(0.01f, 1f)
        attrs.screenBrightness = newVal
        window.attributes = attrs

        val trackHeightPx = (140f * resources.displayMetrics.density).toInt()
        val fillPx = (trackHeightPx * newVal).toInt().coerceIn(0, trackHeightPx)
        val lp = brightnessFill.layoutParams
        lp.height = fillPx
        brightnessFill.layoutParams = lp
        brightnessFill.requestLayout()
        tvBrightnessPercent.text = "${(newVal * 100).toInt()}%"
        brightnessBarContainer.visibility = View.VISIBLE
        handler.removeCallbacks(brightnessHideRunnable)
        handler.postDelayed(brightnessHideRunnable, 1000)
    }

    private val brightnessHideRunnable = Runnable { brightnessBarContainer.visibility = View.GONE }

    private fun currentVolumeFraction(): Float {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max <= 0) 0f else am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun adjustVolume(delta: Float) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val newVol = (current + (delta * max).toInt()).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)

        val fraction = newVol.toFloat() / max
        val trackHeightPx = (140f * resources.displayMetrics.density).toInt()
        val fillPx = (trackHeightPx * fraction).toInt().coerceIn(0, trackHeightPx)
        val lp = volumeFill.layoutParams
        lp.height = fillPx
        volumeFill.layoutParams = lp
        volumeFill.requestLayout()
        tvVolumePercent.text = "${(fraction * 100).toInt()}%"
        volumeBarContainer.visibility = View.VISIBLE
        handler.removeCallbacks(volumeHideRunnable)
        handler.postDelayed(volumeHideRunnable, 1000)
    }

    private val volumeHideRunnable = Runnable { volumeBarContainer.visibility = View.GONE }

    // ==================== Controls Visibility ====================
    private fun toggleControls() {
        isControlsVisible = !isControlsVisible
        controlsOverlay.visibility = if (isControlsVisible) View.VISIBLE else View.GONE
        if (isControlsVisible) scheduleHideControls() else cancelHideControls()
    }

    private fun showControls() {
        isControlsVisible = true
        controlsOverlay.visibility = View.VISIBLE
        scheduleHideControls()
    }

    private fun scheduleHideControls() {
        cancelHideControls()
        hideBarsRunnable = Runnable {
            if (::player.isInitialized && player.isPlaying && !isLocked && !isDraggingSeekBar) {
                controlsOverlay.visibility = View.GONE
                isControlsVisible = false
            }
        }
        handler.postDelayed(hideBarsRunnable!!, 3000)
    }

    private fun cancelHideControls() {
        hideBarsRunnable?.let { handler.removeCallbacks(it) }
        hideBarsRunnable = null
    }

    // ==================== Progress Updates ====================
    private fun startProgressUpdates() {
        progressUpdateJob?.cancel()
        progressUpdateJob = scope.launch {
            while (isActive) {
                if (::player.isInitialized && player.duration > 0) {
                    val pos = player.currentPosition
                    val dur = player.duration
                    if (!isDraggingSeekBar) {
                        seekBar.max = dur.toInt()
                        seekBar.progress = pos.toInt()
                        tvCurrent.text = formatTime(pos)
                        tvTotal.text = formatTime(dur)
                    }
                }
                delay(200)
            }
        }
    }

    private fun updateDuration() {
        if (!::player.isInitialized) return
        val dur = player.duration
        if (dur > 0) {
            tvTotal.text = formatTime(dur)
            seekBar.max = dur.toInt()
        }
    }

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec)
        else "%02d:%02d".format(m, sec)
    }

    // ==================== Immersive Mode ====================
    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
