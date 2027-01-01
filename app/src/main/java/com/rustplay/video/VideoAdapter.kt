package com.rustplay.video

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.rustplay.video.databinding.ItemVideoBinding
import java.util.concurrent.Executors

class VideoAdapter(
    private val onPlayClick: (VideoItem) -> Unit,
    private val onAnalyzeClick: (VideoItem) -> Unit
) : ListAdapter<VideoItem, VideoAdapter.VideoViewHolder>(DiffCallback) {

    private val thumbExecutor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val thumbCache = LruCache<Long, Bitmap>(48)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoViewHolder {
        val binding = ItemVideoBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return VideoViewHolder(binding)
    }

    override fun onBindViewHolder(holder: VideoViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class VideoViewHolder(
        private val binding: ItemVideoBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: VideoItem) {
            binding.tvVideoTitle.text = item.title
            binding.tvDurationBadge.text = RustCore.safeFormatDuration(item.durationMs)
            binding.tvVideoMeta.text =
                "${RustCore.safeFormatFileSize(item.sizeBytes)}  •  ${item.resolutionLabel}"

            binding.root.setOnClickListener { onPlayClick(item) }
            binding.btnAnalyze.setOnClickListener { onAnalyzeClick(item) }

            binding.ivThumbnail.tag = item.id
            val cached = thumbCache.get(item.id)
            if (cached != null) {
                binding.ivThumbnail.setImageBitmap(cached)
            } else {
                binding.ivThumbnail.setImageResource(R.drawable.ic_video_placeholder)
                val context = binding.root.context.applicationContext
                thumbExecutor.execute {
                    val bmp = loadThumbnail(context, item)
                    if (bmp != null) {
                        thumbCache.put(item.id, bmp)
                        mainHandler.post {
                            if (binding.ivThumbnail.tag == item.id) {
                                binding.ivThumbnail.setImageBitmap(bmp)
                            }
                        }
                    }
                }
            }
        }

        private fun loadThumbnail(context: android.content.Context, item: VideoItem): Bitmap? {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(item.uri, Size(320, 180), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, item.uri)
                        retriever.getFrameAtTime(1_000_000L)
                    } finally {
                        retriever.release()
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    companion object {
        private val DiffCallback = object : DiffUtil.ItemCallback<VideoItem>() {
            override fun areItemsTheSame(oldItem: VideoItem, newItem: VideoItem): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: VideoItem, newItem: VideoItem): Boolean =
                oldItem == newItem
        }
    }
}
