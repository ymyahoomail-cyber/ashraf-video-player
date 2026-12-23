package com.example.myplayer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myplayer.core.ThumbnailLoader

data class VideoItem(
    val uri: Uri,
    val title: String,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long
)

data class FolderItem(
    val name: String,
    val count: Int,
    val hasNew: Boolean
)

class MainActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var tvHeader: TextView
    private lateinit var btnBack: ImageView

    private val allVideos = mutableListOf<VideoItem>()
    private var currentFolder: String? = null
    private val sevenDaysSec = 7L * 24L * 60L * 60L

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) loadVideos()
        else Toast.makeText(this, "Storage permission required", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#111111"))
            setPadding(dp(12), dp(14), dp(12), dp(14))
        }

        btnBack = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_revert)
            setColorFilter(Color.WHITE)
            visibility = View.GONE
            setPadding(0, 0, dp(12), 0)
            setOnClickListener { showFolders() }
        }

        tvHeader = TextView(this).apply {
            text = "Folders"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnRefresh = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_rotate)
            setColorFilter(Color.WHITE)
            setOnClickListener { loadVideos() }
        }

        topBar.addView(btnBack)
        topBar.addView(tvHeader)
        topBar.addView(btnRefresh)

        recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        root.addView(topBar)
        root.addView(recyclerView)
        setContentView(root)

        checkPermissionAndLoad()
    }

    override fun onResume() {
        super.onResume()
        if (allVideos.isNotEmpty()) {
            if (currentFolder == null) showFolders() else showVideos(currentFolder!!)
        }
    }

    private fun checkPermissionAndLoad() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            loadVideos()
        } else {
            permissionLauncher.launch(perm)
        }
    }

    private fun isVideoNew(video: VideoItem): Boolean {
        val prefs = getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE)
        val played = prefs.getBoolean("played_${video.uri}", false)
        if (played) return false
        val nowSec = System.currentTimeMillis() / 1000L
        return (nowSec - video.dateAddedSec) in 0..sevenDaysSec
    }

    private fun loadVideos() {
        allVideos.clear()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED
        )
        val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            sort
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())
                allVideos.add(
                    VideoItem(
                        uri = uri,
                        title = cursor.getString(nameCol) ?: "Video",
                        folder = cursor.getString(bucketCol) ?: "Internal Storage",
                        durationMs = cursor.getLong(durCol),
                        sizeBytes = cursor.getLong(sizeCol),
                        width = cursor.getInt(wCol),
                        height = cursor.getInt(hCol),
                        dateAddedSec = cursor.getLong(dateCol)
                    )
                )
            }
        }

        if (currentFolder == null) showFolders() else showVideos(currentFolder!!)
    }

    private fun showFolders() {
        currentFolder = null
        tvHeader.text = "Folders"
        btnBack.visibility = View.GONE

        val grouped = allVideos.groupBy { it.folder }
        val folders = grouped.map { (name, list) ->
            FolderItem(
                name = name,
                count = list.size,
                hasNew = list.any { isVideoNew(it) }
            )
        }.sortedByDescending { it.hasNew }

        recyclerView.adapter = FolderAdapter(folders) { folder ->
            showVideos(folder.name)
        }
    }

    private fun showVideos(folderName: String) {
        currentFolder = folderName
        tvHeader.text = folderName
        btnBack.visibility = View.VISIBLE

        val list = allVideos.filter { it.folder == folderName }
        recyclerView.adapter = VideoAdapter(list, ::isVideoNew) { video ->
            getSharedPreferences("myplayer_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("played_${video.uri}", true)
                .apply()

            startActivity(
                Intent(this, PlayerActivity::class.java).apply {
                    putExtra("VIDEO_URI", video.uri.toString())
                    putExtra("VIDEO_TITLE", video.title)
                }
            )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private class FolderAdapter(
        private val items: List<FolderItem>,
        private val onClick: (FolderItem) -> Unit
    ) : RecyclerView.Adapter<FolderAdapter.VH>() {

        class VH(val root: LinearLayout, val title: TextView, val sub: TextView, val newBadge: TextView) :
            RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            fun px(v: Int) = (v * d).toInt()

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(14), px(12), px(14), px(12))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_folder)
                layoutParams = LinearLayout.LayoutParams(px(54), px(46))
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(14), 0, px(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val title = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 15f
                maxLines = 1
            }

            val sub = TextView(ctx).apply {
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 12f
            }

            val newBadge = TextView(ctx).apply {
                text = "NEW"
                setTextColor(Color.WHITE)
                textSize = 10f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_new_badge)
                setPadding(px(6), px(2), px(6), px(2))
                visibility = View.GONE
            }

            textCol.addView(title)
            textCol.addView(sub)
            row.addView(icon)
            row.addView(textCol)
            row.addView(newBadge)
            return VH(row, title, sub, newBadge)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.name
            holder.sub.text = "${item.count} videos"
            holder.newBadge.visibility = if (item.hasNew) View.VISIBLE else View.GONE
            holder.root.setOnClickListener { onClick(item) }
        }
    }

    private class VideoAdapter(
        private val items: List<VideoItem>,
        private val isNewFn: (VideoItem) -> Boolean,
        private val onClick: (VideoItem) -> Unit
    ) : RecyclerView.Adapter<VideoAdapter.VH>() {

        class VH(
            val root: LinearLayout,
            val thumb: ImageView,
            val title: TextView,
            val sub: TextView,
            val newBadge: TextView
        ) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val d = ctx.resources.displayMetrics.density
            fun px(v: Int) = (v * d).toInt()

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(12), px(8), px(12), px(8))
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val thumb = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.parseColor("#1F2937"))
                layoutParams = LinearLayout.LayoutParams(px(112), px(64))
            }

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(12), 0, px(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val title = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 14f
                maxLines = 2
            }

            val sub = TextView(ctx).apply {
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 11f
                setPadding(0, px(3), 0, 0)
            }

            val newBadge = TextView(ctx).apply {
                text = "NEW"
                setTextColor(Color.WHITE)
                textSize = 10f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_new_badge)
                setPadding(px(6), px(2), px(6), px(2))
                visibility = View.GONE
            }

            textCol.addView(title)
            textCol.addView(sub)
            row.addView(thumb)
            row.addView(textCol)
            row.addView(newBadge)
            return VH(row, thumb, title, sub, newBadge)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            val mb = item.sizeBytes / (1024 * 1024)
            holder.sub.text = "${formatDuration(item.durationMs)} • ${item.width}x${item.height} • ${mb} MB"
            holder.newBadge.visibility = if (isNewFn(item)) View.VISIBLE else View.GONE
            ThumbnailLoader.load(holder.thumb.context, item.uri, holder.thumb)
            holder.root.setOnClickListener { onClick(item) }
        }

        private fun formatDuration(ms: Long): String {
            val totalSec = ms / 1000
            val hr = totalSec / 3600
            val min = (totalSec % 3600) / 60
            val sec = totalSec % 60
            return if (hr > 0) "%d:%02d:%02d".format(hr, min, sec)
            else "%02d:%02d".format(min, sec)
        }
    }
}
