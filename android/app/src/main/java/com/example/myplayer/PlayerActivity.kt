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
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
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

    private fun setupControls() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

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
            player?.let { p -> p.seekTo((p.currentPosition + 10_000).coerceAtMost(p.duration)) }
        }

        btnSpeed.setOnClickListener {
            speedIndex = (speedIndex + 1) % speeds.size
            val spd = speeds[speedIndex]
            player?.setPlaybackSpeed(spd)
            btnSpeed.text = "${spd}x"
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
