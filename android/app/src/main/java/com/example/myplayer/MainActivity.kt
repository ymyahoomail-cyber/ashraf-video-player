package com.example.myplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.myplayer.core.MediaFolderModel
import com.example.myplayer.core.MediaItemModel
import com.example.myplayer.core.MediaScanner
import com.example.myplayer.core.ThumbnailLoader

class MainActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var recentRecycler: RecyclerView
    private lateinit var tvHeaderTitle: TextView
    private lateinit var btnBackFolder: ImageButton
    private lateinit var btnSearch: ImageButton
    private lateinit var btnRefresh: ImageButton
    private lateinit var etSearch: EditText

    private var allVideos = listOf<MediaItemModel>()
    private var allFolders = listOf<MediaFolderModel>()
    private var currentFolder: MediaFolderModel? = null
    private var currentQuery = ""

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) loadVideos()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        recycler = findViewById(R.id.videoRecycler)
        recentRecycler = findViewById(R.id.recentRecycler)
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        btnBackFolder = findViewById(R.id.btnBackFolder)
        btnSearch = findViewById(R.id.btnSearch)
        btnRefresh = findViewById(R.id.btnRefresh)
        etSearch = findViewById(R.id.etSearch)

        recycler.layoutManager = LinearLayoutManager(this)
        recentRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        btnBackFolder.setOnClickListener { showFolders() }
        btnRefresh.setOnClickListener { loadVideos() }

        btnSearch.setOnClickListener {
            if (etSearch.visibility == View.VISIBLE) {
                etSearch.setText("")
                etSearch.visibility = View.GONE
            } else {
                etSearch.visibility = View.VISIBLE
                etSearch.requestFocus()
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString()?.trim()?.lowercase() ?: ""
                renderCurrentView()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    etSearch.visibility == View.VISIBLE -> {
                        etSearch.setText("")
                        etSearch.visibility = View.GONE
                    }
                    currentFolder != null -> showFolders()
                    else -> finish()
                }
            }
        })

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

    private fun loadVideos() {
        allVideos = MediaScanner.scanVideos(this)
        allFolders = MediaScanner.groupByFolder(allVideos)
        recentRecycler.adapter = RecentAdapter(allVideos.take(10)) { openPlayer(it) }
        renderCurrentView()
    }

    private fun renderCurrentView() {
        val folder = currentFolder
        if (folder == null) showFolders() else showVideos(folder)
    }

    private fun showFolders() {
        currentFolder = null
        tvHeaderTitle.text = "Folders"
        btnBackFolder.visibility = View.GONE
        recentRecycler.visibility = if (allVideos.isNotEmpty() && currentQuery.isEmpty()) View.VISIBLE else View.GONE

        val filtered = if (currentQuery.isEmpty()) allFolders else {
            allFolders.filter { it.name.lowercase().contains(currentQuery) }
        }
        recycler.adapter = FolderAdapter(filtered) { folder ->
            showVideos(folder)
        }
        animateList()
    }

    private fun showVideos(folder: MediaFolderModel) {
        currentFolder = folder
        tvHeaderTitle.text = folder.name
        btnBackFolder.visibility = View.VISIBLE
        recentRecycler.visibility = View.GONE

        val videosInFolder = allVideos.filter {
            (it.folderPath.ifEmpty { it.folderName }) == folder.path
        }
        val filtered = if (currentQuery.isEmpty()) videosInFolder else {
            videosInFolder.filter { it.title.lowercase().contains(currentQuery) }
        }
        recycler.adapter = VideoAdapter(filtered) { openPlayer(it) }
        animateList()
    }

    private fun openPlayer(video: MediaItemModel) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra("VIDEO_URI", video.uri.toString())
            putExtra("VIDEO_TITLE", video.title)
        }
        startActivity(intent)
    }

    private fun animateList() {
        val anim = AlphaAnimation(0f, 1f).apply { duration = 180 }
        recycler.startAnimation(anim)
    }

    class RecentAdapter(
        private val items: List<MediaItemModel>,
        private val onClick: (MediaItemModel) -> Unit
    ) : RecyclerView.Adapter<RecentAdapter.VH>() {

        class VH(
            val root: LinearLayout,
            val thumb: ImageView,
            val title: TextView,
            val dur: TextView
        ) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#181818"))
                    cornerRadius = 18f
                }
                clipToOutline = true
                layoutParams = RecyclerView.LayoutParams(340, 260).apply { marginEnd = 16 }
            }
            val thumb = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.parseColor("#242424"))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 160)
            }
            val info = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(14, 10, 14, 10)
            }
            val title = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val dur = TextView(ctx).apply {
                setTextColor(Color.parseColor("#60A5FA"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
            }
            info.addView(title)
            info.addView(dur)
            root.addView(thumb)
            root.addView(info)
            return VH(root, thumb, title, dur)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            holder.dur.text = formatDuration(item.durationMs)
            ThumbnailLoader.load(holder.itemView.context, item.uri, holder.thumb)
            holder.root.setOnClickListener { onClick(item) }
        }

        override fun getItemCount() = items.size
    }

    class FolderAdapter(
        private val items: List<MediaFolderModel>,
        private val onClick: (MediaFolderModel) -> Unit
    ) : RecyclerView.Adapter<FolderAdapter.VH>() {

        class VH(val row: LinearLayout, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(16, 20, 16, 20)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_folder)
                layoutParams = LinearLayout.LayoutParams(112, 96).apply { marginEnd = 28 }
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 15f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val sub = TextView(ctx).apply {
                setTextColor(Color.parseColor("#9AA0A6"))
                textSize = 12f
            }
            col.addView(title)
            col.addView(sub)
            row.addView(icon)
            row.addView(col)
            return VH(row, title, sub)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val folder = items[position]
            holder.title.text = folder.name
            holder.sub.text = "${folder.itemCount} video${if (folder.itemCount == 1) "" else "s"}"
            holder.row.setOnClickListener { onClick(folder) }
        }

        override fun getItemCount() = items.size
    }

    class VideoAdapter(
        private val items: List<MediaItemModel>,
        private val onClick: (MediaItemModel) -> Unit
    ) : RecyclerView.Adapter<VideoAdapter.VH>() {

        class VH(
            val row: LinearLayout,
            val thumb: ImageView,
            val title: TextView,
            val sub: TextView
        ) : RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val ctx = parent.context
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(12, 16, 12, 16)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val thumb = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1F1F1F"))
                    cornerRadius = 14f
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(160, 100).apply { marginEnd = 24 }
            }
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 14f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            val sub = TextView(ctx).apply {
                setTextColor(Color.parseColor("#9AA0A6"))
                textSize = 12f
            }
            col.addView(title)
            col.addView(sub)
            row.addView(thumb)
            row.addView(col)
            return VH(row, thumb, title, sub)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.title.text = item.title
            val sizeMb = item.sizeBytes / (1024 * 1024)
            holder.sub.text = "${formatDuration(item.durationMs)} • ${item.width}x${item.height} • ${sizeMb} MB"
            ThumbnailLoader.load(holder.itemView.context, item.uri, holder.thumb)
            holder.row.setOnClickListener { onClick(item) }
        }

        override fun getItemCount() = items.size
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val hrs = totalSec / 3600
    val min = (totalSec % 3600) / 60
    val sec = totalSec % 60
    return if (hrs > 0) "%d:%02d:%02d".format(hrs, min, sec) else "%02d:%02d".format(min, sec)
}
