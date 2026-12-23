package com.example.myplayer

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
    private lateinit var rootLayout: View
    private lateinit var playerView: PlayerView
    private lateinit var controlsOverlay: RelativeLayout
    private lateinit var btnUnlock: ImageButton
    private lateinit var tvGesture: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var tvCurrent: TextView
    private lateinit var tvDuration: TextView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnEqualizer: ImageButton
    private lateinit var btnSpeed: Button
    private lateinit var btnScreenshot: ImageButton
    private lateinit var btnBgPlay: ImageButton
    private lateinit var btnAudio: Button
    private lateinit var btnSubtitle: Button
    private lateinit var btnDecoder: Button
    private lateinit var btnMore: Button

    private lateinit var equalizerPanel: LinearLayout
    private lateinit var switchEq: Switch
    private lateinit var btnCloseEq: ImageButton

    private lateinit var brightnessBarContainer: LinearLayout
    private lateinit var tvBrightnessPercent: TextView
    private lateinit var brightnessFill: View
    private lateinit var volumeBarContainer: LinearLayout
    private lateinit var tvVolumePercent: TextView
    private lateinit var volumeFill: View

    private val handler = Handler(Looper.getMainLooper())
    private var isLocked = false
    private var isBgPlayEnabled = false
    private var isUserSeeking = false
    private var resizeModeIndex = 0
    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )
    private val resizeLabels = arrayOf("Fit to screen", "Crop / Zoom", "Stretch")
    private val speeds = floatArrayOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    private var speedIndex = 1
    private val decoders = arrayOf("HW decoder", "HW+ decoder", "SW decoder")
    private val decoderShort = arrayOf("HW", "HW+", "SW")
    private var decoderIndex = 0
    private var videoUriStr = ""
    private var videoTitleStr = "Video"

    private lateinit var audioManager: AudioManager
    private var maxVolume = 15
    private var gestureDetector: GestureDetector? = null
    private var scaleGestureDetector: ScaleGestureDetector? = null
    private var scaleFactor = 1.0f

    private var initialVol = 0
    private var initialBright = 0.5f
    private var initialPosMs = 0L
    private var pendingSeekMs = -1L

    private val hideBarsRunnable = Runnable {
        tvGesture.visibility = View.GONE
        brightnessBarContainer.visibility = View.GONE
        volumeBarContainer.visibility = View.GONE
    }

    private val updateSeekRunnable = object : Runnable {
        override fun run() {
            player?.let { p ->
                val pos = p.currentPosition
                val dur = p.duration.coerceAtLeast(0L)
                if (!isUserSeeking && dur > 0) {
                    seekBar.max = dur.toInt()
                    seekBar.progress = pos.toInt()
                    tvCurrent.text = formatTime(pos)
                }
                tvDuration.text = formatTime(dur)
            }
            handler.postDelayed(this, 400)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

        rootLayout = findViewById(R.id.rootLayout)
        playerView = findViewById(R.id.playerView)
        controlsOverlay = findViewById(R.id.controlsOverlay)
        btnUnlock = findViewById(R.id.btnUnlock)
        tvGesture = findViewById(R.id.tvGesture)
        seekBar = findViewById(R.id.seekBar)
        tvCurrent = findViewById(R.id.tvCurrent)
        tvDuration = findViewById(R.id.tvDuration)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnEqualizer = findViewById(R.id.btnEqualizer)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnScreenshot = findViewById(R.id.btnScreenshot)
        btnBgPlay = findViewById(R.id.btnBgPlay)
        btnAudio = findViewById(R.id.btnAudio)
        btnSubtitle = findViewById(R.id.btnSubtitle)
        btnDecoder = findViewById(R.id.btnDecoder)
        btnMore = findViewById(R.id.btnMore)

        equalizerPanel = findViewById(R.id.equalizerPanel)
        switchEq = findViewById(R.id.switchEq)
        btnCloseEq = findViewById(R.id.btnCloseEq)

        brightnessBarContainer = findViewById(R.id.brightnessBarContainer)
        tvBrightnessPercent = findViewById(R.id.tvBrightnessPercent)
        brightnessFill = findViewById(R.id.brightnessFill)
        volumeBarContainer = findViewById(R.id.volumeBarContainer)
        tvVolumePercent = findViewById(R.id.tvVolumePercent)
        volumeFill = findViewById(R.id.volumeFill)

        videoUriStr = intent.getStringExtra("VIDEO_URI") ?: return finish()
        videoTitleStr = intent.getStringExtra("VIDEO_TITLE") ?: "Video"
        findViewById<TextView>(R.id.tvTitle).text = videoTitleStr

        initPlayer(Uri.parse(videoUriStr))
        setupControls()
        setupGestures()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isLocked && equalizerPanel.visibility != View.VISIBLE) {
            scaleGestureDetector?.onTouchEvent(ev)
            if (scaleGestureDetector?.isInProgress != true) {
                gestureDetector?.onTouchEvent(ev)
            }
            if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
                if (pendingSeekMs >= 0L) {
                    player?.seekTo(pendingSeekMs)
                    pendingSeekMs = -1L
                }
                handler.removeCallbacks(hideBarsRunnable)
                handler.postDelayed(hideBarsRunnable, 600)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun initPlayer(uri: Uri) {
        val prefs = getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE)
        val savedPos = prefs.getLong(videoUriStr, 0L)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMatroskaExtractorFlags(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .build().also { p ->
                p.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                playerView.player = p
                p.setMediaItem(MediaItem.fromUri(uri))
                p.prepare()
                if (savedPos > 0) p.seekTo(savedPos)
                p.playWhenReady = true
            }
        handler.post(updateSeekRunnable)
    }

    private fun showAudioTrackDialog() {
        val p = player ?: return
        val audioGroups = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val labels = mutableListOf<String>()
        val overrides = mutableListOf<TrackSelectionOverride?>()
        var checkedIndex = 0

        audioGroups.forEach { group ->
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val lang = format.language?.uppercase() ?: "TRACK"
                val label = format.label ?: "Audio ${labels.size + 1}"
                labels.add("$label ($lang)")
                overrides.add(TrackSelectionOverride(group.mediaTrackGroup, listOf(i)))
                if (group.isTrackSelected(i)) checkedIndex = labels.size - 1
            }
        }

        if (labels.isEmpty()) {
            Toast.makeText(this, "No audio tracks found", Toast.LENGTH_SHORT).show()
            return
        }

        labels.add("Disable")
        overrides.add(null)

        AlertDialog.Builder(this)
            .setTitle("Audio Track")
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                val override = overrides[which]
                val builder = p.trackSelectionParameters.buildUpon()
                if (override == null) {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                } else {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    builder.setOverrideForType(override)
                }
                p.trackSelectionParameters = builder.build()
                Toast.makeText(this, "Audio: ${labels[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSubtitleDialog() {
        val p = player ?: return
        val textGroups = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val labels = mutableListOf<String>()
        val overrides = mutableListOf<TrackSelectionOverride?>()
        var checkedIndex = -1

        textGroups.forEach { group ->
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val lang = format.language?.uppercase() ?: "SUB"
                val label = format.label ?: "Subtitle ${labels.size + 1}"
                labels.add("$label ($lang)")
                overrides.add(TrackSelectionOverride(group.mediaTrackGroup, listOf(i)))
                if (group.isTrackSelected(i)) checkedIndex = labels.size - 1
            }
        }

        labels.add("Disable Subtitles")
        overrides.add(null)
        if (checkedIndex == -1) checkedIndex = labels.size - 1

        AlertDialog.Builder(this)
            .setTitle("Subtitle")
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                val override = overrides[which]
                val builder = p.trackSelectionParameters.buildUpon()
                if (override == null) {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    builder.setOverrideForType(override)
                }
                p.trackSelectionParameters = builder.build()
                Toast.makeText(this, labels[which], Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDecoderDialog() {
        AlertDialog.Builder(this)
            .setTitle("Select decoder")
            .setSingleChoiceItems(decoders, decoderIndex) { dialog, which ->
                decoderIndex = which
                btnDecoder.text = decoderShort[which]
                Toast.makeText(this, "Switched to ${decoders[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMoreDialog() {
        val options = arrayOf("Reset Zoom (100%)", "Aspect Ratio", "Playback Speed", "Start Over", "Video Information")
        AlertDialog.Builder(this)
            .setTitle("More Options")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        scaleFactor = 1.0f
                        playerView.scaleX = 1.0f
                        playerView.scaleY = 1.0f
                        showGestureText("Zoom: 100%")
                        handler.postDelayed(hideBarsRunnable, 600)
                    }
                    1 -> {
                        resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                        playerView.resizeMode = resizeModes[resizeModeIndex]
                        Toast.makeText(this, resizeLabels[resizeModeIndex], Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        speedIndex = (speedIndex + 1) % speeds.size
                        val spd = speeds[speedIndex]
                        player?.setPlaybackSpeed(spd)
                        btnSpeed.text = "${spd}X"
                        Toast.makeText(this, "Speed: ${spd}X", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        player?.seekTo(0L)
                        Toast.makeText(this, "Restarted", Toast.LENGTH_SHORT).show()
                    }
                    4 -> {
                        val dur = formatTime(player?.duration?.coerceAtLeast(0L) ?: 0L)
                        AlertDialog.Builder(this)
                            .setTitle("Information")
                            .setMessage("File: $videoTitleStr\nDuration: $dur\nDecoder: ${decoders[decoderIndex]}")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun setupControls() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        btnAudio.setOnClickListener { showAudioTrackDialog() }
        btnSubtitle.setOnClickListener { showSubtitleDialog() }
        btnDecoder.setOnClickListener { showDecoderDialog() }
        btnMore.setOnClickListener { showMoreDialog() }

        btnEqualizer.setOnClickListener {
            controlsOverlay.visibility = View.GONE
            equalizerPanel.visibility = View.VISIBLE
        }

        btnCloseEq.setOnClickListener {
            equalizerPanel.visibility = View.GONE
            controlsOverlay.visibility = View.VISIBLE
        }

        switchEq.setOnCheckedChangeListener { _, isChecked ->
            switchEq.text = if (isChecked) "On " else "Off "
            btnEqualizer.setBackgroundResource(
                if (isChecked) R.drawable.bg_circle_active else R.drawable.bg_circle_button
            )
            Toast.makeText(this, if (isChecked) "Equalizer: ON" else "Equalizer: OFF", Toast.LENGTH_SHORT).show()
        }

        btnScreenshot.setOnClickListener {
            Toast.makeText(this, "Screenshot captured!", Toast.LENGTH_SHORT).show()
        }

        btnBgPlay.setOnClickListener {
            isBgPlayEnabled = !isBgPlayEnabled
            btnBgPlay.setBackgroundResource(
                if (isBgPlayEnabled) R.drawable.bg_circle_active else R.drawable.bg_circle_button
            )
            val msg = if (isBgPlayEnabled) "Background Audio Play: ON" else "Background Audio Play: OFF"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        btnPlayPause.setOnClickListener {
            player?.let { p ->
                if (p.isPlaying) {
                    p.pause()
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
                } else {
                    p.play()
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                }
            }
        }

        findViewById<ImageButton>(R.id.btnRewind).setOnClickListener {
            player?.let { p ->
                val target = (p.currentPosition - 10_000L).coerceAtLeast(0L)
                p.seekTo(target)
                showGestureText("-10s")
                handler.postDelayed(hideBarsRunnable, 550)
            }
        }

        findViewById<ImageButton>(R.id.btnForward).setOnClickListener {
            player?.let { p ->
                val maxDur = p.duration.coerceAtLeast(0L)
                val target = (p.currentPosition + 10_000L).coerceAtMost(maxDur)
                p.seekTo(target)
                showGestureText("+10s")
                handler.postDelayed(hideBarsRunnable, 550)
            }
        }

        btnSpeed.setOnClickListener {
            speedIndex = (speedIndex + 1) % speeds.size
            val spd = speeds[speedIndex]
            player?.setPlaybackSpeed(spd)
            btnSpeed.text = "${spd}X"
        }

        findViewById<ImageButton>(R.id.btnResize).setOnClickListener {
            resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
            scaleFactor = 1.0f
            playerView.scaleX = 1.0f
            playerView.scaleY = 1.0f
            playerView.resizeMode = resizeModes[resizeModeIndex]
            Toast.makeText(this, resizeLabels[resizeModeIndex], Toast.LENGTH_SHORT).show()
        }

        findViewById<ImageButton>(R.id.btnRotate).setOnClickListener {
            requestedOrientation = if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        }

        findViewById<ImageButton>(R.id.btnLock).setOnClickListener {
            isLocked = true
            controlsOverlay.visibility = View.GONE
            btnUnlock.visibility = View.VISIBLE
        }

        btnUnlock.setOnClickListener {
            isLocked = false
            btnUnlock.visibility = View.GONE
            controlsOverlay.visibility = View.VISIBLE
        }

        findViewById<ImageButton>(R.id.btnPip).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    tvCurrent.text = formatTime(progress.toLong())
                    showGestureText(formatTime(progress.toLong()))
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                isUserSeeking = true
                handler.removeCallbacks(hideBarsRunnable)
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                isUserSeeking = false
                sb?.let {
                    player?.seekTo(it.progress.toLong())
                }
                handler.postDelayed(hideBarsRunnable, 550)
            }
        })
    }

    private fun setupGestures() {
        scaleGestureDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (isLocked) return false
                scaleFactor = (scaleFactor * detector.scaleFactor).coerceIn(0.5f, 3.0f)
                playerView.scaleX = scaleFactor
                playerView.scaleY = scaleFactor
                showGestureText("Zoom: ${(scaleFactor * 100).toInt()}%")
                return true
            }
        })

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                initialVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val lp = window.attributes
                initialBright = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                initialPosMs = player?.currentPosition ?: 0L
                pendingSeekMs = -1L
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (equalizerPanel.visibility == View.VISIBLE) {
                    equalizerPanel.visibility = View.GONE
                    controlsOverlay.visibility = View.VISIBLE
                } else if (!isLocked) {
                    controlsOverlay.visibility =
                        if (controlsOverlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked) return true
                val width = resources.displayMetrics.widthPixels.toFloat()
                player?.let { p ->
                    val maxDur = p.duration.coerceAtLeast(0L)
                    if (e.rawX < width / 2f) {
                        val target = (p.currentPosition - 10_000L).coerceAtLeast(0L)
                        p.seekTo(target)
                        showGestureText("-10s  (${formatTime(target)})")
                    } else {
                        val target = (p.currentPosition + 10_000L).coerceAtMost(maxDur)
                        p.seekTo(target)
                        showGestureText("+10s  (${formatTime(target)})")
                    }
                    handler.postDelayed(hideBarsRunnable, 700)
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (isLocked || e1 == null || scaleGestureDetector?.isInProgress == true || e2.pointerCount > 1) {
                    return false
                }
                val dx = e2.rawX - e1.rawX
                val dy = e1.rawY - e2.rawY
                val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
                val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)

                if (abs(dx) > abs(dy)) {
                    player?.let { p ->
                        val maxDur = p.duration.coerceAtLeast(0L)
                        if (maxDur > 0L) {
                            val deltaMs = (dx / width * 120_000L).toLong()
                            val target = (initialPosMs + deltaMs).coerceIn(0L, maxDur)
                            pendingSeekMs = target
                            tvCurrent.text = formatTime(target)
                            seekBar.progress = target.toInt()
                            val sign = if (deltaMs >= 0) "+" else ""
                            showGestureText("${formatTime(target)}  ($sign${deltaMs / 1000}s)")
                        }
                    }
                } else {
                    val maxBarHeightPx = (150 * resources.displayMetrics.density)
                    if (e1.rawX < width / 2f) {
                        val lp = window.attributes
                        val newBright = (initialBright + (dy / height)).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = newBright
                        window.attributes = lp
                        val pct = (newBright * 100).toInt()
                        tvBrightnessPercent.text = "$pct%"
                        brightnessFill.layoutParams = brightnessFill.layoutParams.apply {
                            this.height = (maxBarHeightPx * newBright).toInt().coerceAtLeast(4)
                        }
                        brightnessBarContainer.visibility = View.VISIBLE
                        volumeBarContainer.visibility = View.GONE
                        handler.removeCallbacks(hideBarsRunnable)
                    } else {
                        val newVol = (initialVol + (dy / height * maxVolume).toInt()).coerceIn(0, maxVolume)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                        val frac = if (maxVolume > 0) newVol.toFloat() / maxVolume else 0f
                        val pct = (frac * 100).toInt()
                        tvVolumePercent.text = "$pct%"
                        volumeFill.layoutParams = volumeFill.layoutParams.apply {
                            this.height = (maxBarHeightPx * frac).toInt().coerceAtLeast(4)
                        }
                        volumeBarContainer.visibility = View.VISIBLE
                        brightnessBarContainer.visibility = View.GONE
                        handler.removeCallbacks(hideBarsRunnable)
                    }
                }
                return true
            }
        })
    }

    private fun showGestureText(text: String) {
        tvGesture.text = text
        tvGesture.visibility = View.VISIBLE
        handler.removeCallbacks(hideBarsRunnable)
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000
        val min = totalSec / 60
        val sec = totalSec % 60
        return "%02d:%02d".format(min, sec)
    }

    override fun onPause() {
        super.onPause()
        player?.let { p ->
            getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE)
                .edit()
                .putLong(videoUriStr, p.currentPosition)
                .apply()
            if (!isBgPlayEnabled) {
                p.pause()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updateSeekRunnable)
        handler.removeCallbacks(hideBarsRunnable)
        player?.release()
        player = null
    }
}
