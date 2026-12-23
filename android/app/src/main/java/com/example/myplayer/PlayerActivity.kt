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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    private var player: ExoPlayer? = null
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

    // Right-side Equalizer panel
    private lateinit var equalizerPanel: LinearLayout
    private lateinit var switchEq: Switch
    private lateinit var btnCloseEq: ImageButton

    // Side vertical animated bars
    private lateinit var brightnessBarContainer: LinearLayout
    private lateinit var tvBrightnessPercent: TextView
    private lateinit var brightnessFill: View
    private lateinit var volumeBarContainer: LinearLayout
    private lateinit var tvVolumePercent: TextView
    private lateinit var volumeFill: View

    private val handler = Handler(Looper.getMainLooper())
    private var isLocked = false
    private var isBgPlayEnabled = false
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
                seekBar.max = dur.toInt()
                seekBar.progress = pos.toInt()
                tvCurrent.text = formatTime(pos)
                tvDuration.text = formatTime(dur)
            }
            handler.postDelayed(this, 500)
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

    private fun initPlayer(uri: Uri) {
        val prefs = getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE)
        val savedPos = prefs.getLong(videoUriStr, 0L)

        player = ExoPlayer.Builder(this).build().also { p ->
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
            player?.let { p -> p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0)) }
        }

        findViewById<ImageButton>(R.id.btnForward).setOnClickListener {
            player?.let { p -> p.seekTo((p.currentPosition + 10_000).coerceAtMost(p.duration.coerceAtLeast(0))) }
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
                if (fromUser) player?.seekTo(progress.toLong())
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        var initialVol = 0
        var initialBright = 0.5f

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
                val width = playerView.width
                player?.let { p ->
                    val maxDur = p.duration.coerceAtLeast(0L)
                    if (e.x < width / 2) {
                        p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0L))
                        showGestureText("-10s")
                    } else {
                        p.seekTo((p.currentPosition + 10_000).coerceAtMost(maxDur))
                        showGestureText("+10s")
                    }
                }
                return true
            }

            override fun onDown(e: MotionEvent): Boolean {
                initialVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val lp = window.attributes
                initialBright = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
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
                val dx = e2.x - e1.x
                val dy = e1.y - e2.y
                val width = playerView.width.toFloat().coerceAtLeast(1f)
                val height = playerView.height.toFloat().coerceAtLeast(1f)

                if (abs(dx) > abs(dy)) {
                    val deltaMs = (dx / width * 60_000).toLong()
                    player?.let { p ->
                        val maxDur = p.duration.coerceAtLeast(0L)
                        val target = (p.currentPosition + deltaMs).coerceIn(0L, maxDur)
                        p.seekTo(target)
                        showGestureText(formatTime(target))
                    }
                } else {
                    val maxBarHeightPx = (150 * resources.displayMetrics.density)
                    if (e1.x < width / 2) {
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

        playerView.setOnTouchListener { _, event ->
            scaleGestureDetector?.onTouchEvent(event)
            if (scaleGestureDetector?.isInProgress != true) {
                gestureDetector?.onTouchEvent(event)
            }
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(hideBarsRunnable)
                handler.postDelayed(hideBarsRunnable, 550)
            }
            true
        }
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
