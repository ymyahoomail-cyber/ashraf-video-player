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
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.RelativeLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
    private lateinit var btnSpeed: Button
    private lateinit var btnAudio: Button

    private val handler = Handler(Looper.getMainLooper())
    private var isLocked = false
    private var resizeModeIndex = 0
    private val resizeModes = intArrayOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )
    private val speeds = floatArrayOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    private var speedIndex = 1
    private var videoUriStr = ""

    private lateinit var audioManager: AudioManager
    private var maxVolume = 15
    private var gestureDetector: GestureDetector? = null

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
        btnSpeed = findViewById(R.id.btnSpeed)
        btnAudio = findViewById(R.id.btnAudio)

        videoUriStr = intent.getStringExtra("VIDEO_URI") ?: return finish()
        findViewById<TextView>(R.id.tvTitle).text = intent.getStringExtra("VIDEO_TITLE") ?: "Video"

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
        if (audioGroups.isEmpty()) {
            Toast.makeText(this, "No audio tracks found", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = mutableListOf<String>()
        val overrides = mutableListOf<TrackSelectionOverride>()
        var checkedIndex = 0

        audioGroups.forEach { group ->
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val lang = format.language?.uppercase() ?: "TRACK"
                val label = format.label ?: "Audio ${labels.size + 1}"
                labels.add("$label ($lang)")
                overrides.add(TrackSelectionOverride(group.mediaTrackGroup, listOf(i)))
                if (group.isTrackSelected(i)) {
                    checkedIndex = labels.size - 1
                }
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Audio Track")
            .setSingleChoiceItems(labels.toTypedArray(), checkedIndex) { dialog, which ->
                p.trackSelectionParameters = p.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(overrides[which])
                    .build()
                Toast.makeText(this, "Selected: ${labels[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupControls() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        btnAudio.setOnClickListener { showAudioTrackDialog() }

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
            playerView.resizeMode = resizeModes[resizeModeIndex]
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

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!isLocked) {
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
                if (isLocked || e1 == null) return false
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
                    if (e1.x < width / 2) {
                        val lp = window.attributes
                        val newBright = (initialBright + (dy / height)).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = newBright
                        window.attributes = lp
                        showGestureText("Brightness: ${(newBright * 100).toInt()}%")
                    } else {
                        val newVol = (initialVol + (dy / height * maxVolume).toInt()).coerceIn(0, maxVolume)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                        showGestureText("Volume: ${(newVol * 100 / maxVolume)}%")
                    }
                }
                return true
            }
        })

        playerView.setOnTouchListener { _, event ->
            gestureDetector?.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                handler.postDelayed({ tvGesture.visibility = View.GONE }, 400)
            }
            true
        }
    }

    private fun showGestureText(text: String) {
        tvGesture.text = text
        tvGesture.visibility = View.VISIBLE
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
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updateSeekRunnable)
        player?.release()
        player = null
    }
}
