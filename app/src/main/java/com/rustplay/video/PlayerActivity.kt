package com.rustplay.video

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.rustplay.video.databinding.ActivityPlayerBinding
import java.util.concurrent.Executors

class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var player: ExoPlayer? = null
    private var videoUri: Uri? = null
    private var videoTitle: String = "RustPlay"
    private var currentSpeedIndex: Int = 2 // 1.0x
    private val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    private var srtContent: String? = null
    private var subtitleOffsetMs: Long = 0L
    private var lastPlaybackPosition: Long = 0L
    private var playWhenReady: Boolean = true

    private val subtitleHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val subtitleRunnable = object : Runnable {
        override fun run() {
            val activePlayer = player
            val content = srtContent
            if (activePlayer != null && !content.isNullOrEmpty()) {
                val posMs = activePlayer.currentPosition
                val line = RustCore.safeFindSubtitle(content, posMs, subtitleOffsetMs)
                if (line.isNotEmpty()) {
                    binding.tvSubtitleOverlay.text = line
                    binding.tvSubtitleOverlay.visibility = View.VISIBLE
                } else {
                    binding.tvSubtitleOverlay.visibility = View.GONE
                }
            } else {
                binding.tvSubtitleOverlay.visibility = View.GONE
            }
            subtitleHandler.postDelayed(this, 100L)
        }
    }

    private val pickSubtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            loadSrtSubtitle(uri)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        videoUri = intent.data
        videoTitle = intent.getStringExtra(EXTRA_VIDEO_TITLE)
            ?: videoUri?.lastPathSegment
            ?: getString(R.string.app_name)

        binding.tvPlayerTitle.text = videoTitle
        binding.btnSpeed.text = "${speeds[currentSpeedIndex]}x"

        binding.btnBack.setOnClickListener { finish() }
        binding.btnSpeed.setOnClickListener { cyclePlaybackSpeed() }
        binding.btnSubtitles.setOnClickListener { showSubtitleMenu() }
        binding.btnAnalyzeCurrent.setOnClickListener { analyzeCurrentVideo() }
        binding.btnRotate.setOnClickListener { toggleOrientation() }

        binding.playerView.setControllerVisibilityListener(
            androidx.media3.ui.PlayerView.ControllerVisibilityListener { visibility ->
                binding.topOverlayBar.visibility = visibility
            }
        )

        hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        initializePlayer()
    }

    override fun onStop() {
        super.onStop()
        subtitleHandler.removeCallbacks(subtitleRunnable)
        releasePlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
    }

    private fun initializePlayer() {
        val uri = videoUri
        if (uri == null) {
            Toast.makeText(this, R.string.invalid_video_uri, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val exoPlayer = ExoPlayer.Builder(this).build().also { p ->
            binding.playerView.player = p
            p.setMediaItem(MediaItem.fromUri(uri))
            p.playbackParameters = PlaybackParameters(speeds[currentSpeedIndex])
            p.seekTo(lastPlaybackPosition)
            p.playWhenReady = playWhenReady
            p.prepare()
        }
        player = exoPlayer
        subtitleHandler.post(subtitleRunnable)
    }

    private fun releasePlayer() {
        player?.let { p ->
            lastPlaybackPosition = p.currentPosition
            playWhenReady = p.playWhenReady
            p.release()
        }
        player = null
    }

    private fun cyclePlaybackSpeed() {
        currentSpeedIndex = (currentSpeedIndex + 1) % speeds.size
        val speed = speeds[currentSpeedIndex]
        player?.playbackParameters = PlaybackParameters(speed)
        binding.btnSpeed.text = "${speed}x"
        Toast.makeText(this, "Speed: ${speed}x", Toast.LENGTH_SHORT).show()
    }

    private fun showSubtitleMenu() {
        val options = arrayOf(
            "Load .SRT Subtitle File",
            "Sync Delay: -0.5s (Earlier)",
            "Sync Delay: +0.5s (Later)",
            "Reset Sync Offset (0.0s)",
            "Disable Subtitles"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Rust SRT Subtitles (Offset: ${subtitleOffsetMs}ms)")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickSubtitleLauncher.launch(arrayOf("*/*"))
                    1 -> {
                        subtitleOffsetMs -= 500L
                        Toast.makeText(this, "Offset: ${subtitleOffsetMs}ms", Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        subtitleOffsetMs += 500L
                        Toast.makeText(this, "Offset: ${subtitleOffsetMs}ms", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        subtitleOffsetMs = 0L
                        Toast.makeText(this, "Subtitle sync reset", Toast.LENGTH_SHORT).show()
                    }
                    4 -> {
                        srtContent = null
                        binding.tvSubtitleOverlay.visibility = View.GONE
                        Toast.makeText(this, "Subtitles cleared", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun loadSrtSubtitle(uri: Uri) {
        ioExecutor.execute {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    val summary = RustCore.safeParseSrt(text)
                    srtContent = text
                    subtitleOffsetMs = 0L
                    runOnUiThread {
                        Toast.makeText(this, summary, Toast.LENGTH_LONG).show()
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(this, "Subtitle file is empty", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "SRT error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun analyzeCurrentVideo() {
        val uri = videoUri ?: return
        ioExecutor.execute {
            val report = try {
                val buffer = ByteArray(65_536)
                val readCount = contentResolver.openInputStream(uri)?.use { stream ->
                    var total = 0
                    while (total < buffer.size) {
                        val r = stream.read(buffer, total, buffer.size - total)
                        if (r <= 0) break
                        total += r
                    }
                    total
                } ?: 0
                if (readCount > 0) RustCore.safeAnalyzeHeader(buffer.copyOf(readCount))
                else "Unable to read header bytes."
            } catch (e: Exception) {
                "Header read error: ${e.localizedMessage}"
            }

            runOnUiThread {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Rust Binary Analysis")
                    .setMessage(report)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun toggleOrientation() {
        requestedOrientation =
            if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        const val EXTRA_VIDEO_TITLE = "extra_video_title"
    }
}
