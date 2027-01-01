package com.rustplay.video

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.rustplay.video.databinding.ActivityMainBinding
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: VideoAdapter
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scanDeviceVideos()
        } else {
            binding.tvEmptyState.visibility = View.VISIBLE
            binding.tvEmptyState.text = getString(R.string.permission_needed_hint)
            Toast.makeText(this, R.string.permission_denied_toast, Toast.LENGTH_LONG).show()
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            openPlayer(uri, resolveDisplayName(uri))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvEngineBadge.text = RustCore.safeEngineInfo()

        adapter = VideoAdapter(
            onPlayClick = { video -> openPlayer(video.uri, video.title) },
            onAnalyzeClick = { video -> analyzeVideo(video.uri, video.title) }
        )

        binding.rvVideos.layoutManager = LinearLayoutManager(this)
        binding.rvVideos.adapter = adapter

        binding.btnPickFile.setOnClickListener {
            pickVideoLauncher.launch(arrayOf("video/*"))
        }

        binding.btnRefresh.setOnClickListener {
            checkPermissionAndScan()
        }

        checkPermissionAndScan()
    }

    private fun requiredVideoPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    private fun checkPermissionAndScan() {
        val perm = requiredVideoPermission()
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            scanDeviceVideos()
        } else {
            permissionLauncher.launch(perm)
        }
    }

    private fun scanDeviceVideos() {
        binding.progressBar.visibility = View.VISIBLE
        binding.tvEmptyState.visibility = View.GONE

        ioExecutor.execute {
            val videos = mutableListOf<VideoItem>()
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT
            )
            val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

            try {
                contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                    val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val title = cursor.getString(nameCol) ?: "Video #$id"
                        val duration = cursor.getLong(durCol)
                        val size = cursor.getLong(sizeCol)
                        val width = cursor.getInt(widthCol)
                        val height = cursor.getInt(heightCol)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        videos.add(VideoItem(id, title, uri, duration, size, width, height))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Scan error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }

            runOnUiThread {
                binding.progressBar.visibility = View.GONE
                binding.tvVideoCount.text = getString(R.string.video_count_format, videos.size)
                adapter.submitList(videos)
                binding.tvEmptyState.visibility = if (videos.isEmpty()) View.VISIBLE else View.GONE
                if (videos.isEmpty()) {
                    binding.tvEmptyState.text = getString(R.string.no_videos_found)
                }
            }
        }
    }

    private fun openPlayer(uri: Uri, title: String) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            data = uri
            putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    private fun analyzeVideo(uri: Uri, title: String) {
        ioExecutor.execute {
            val report = try {
                val buffer = ByteArray(65_536)
                val bytesRead = contentResolver.openInputStream(uri)?.use { stream ->
                    var total = 0
                    while (total < buffer.size) {
                        val read = stream.read(buffer, total, buffer.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    total
                } ?: 0

                if (bytesRead > 0) {
                    RustCore.safeAnalyzeHeader(buffer.copyOf(bytesRead))
                } else {
                    "Could not read bytes from selected video."
                }
            } catch (e: Exception) {
                "Analysis failed: ${e.localizedMessage}"
            }

            runOnUiThread {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Rust Binary Analysis — $title")
                    .setMessage(report)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "Video"
            }
        }
        return uri.lastPathSegment ?: "Video"
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
    }
}
