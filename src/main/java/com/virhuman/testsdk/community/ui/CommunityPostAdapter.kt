package com.virhuman.testsdk.community.ui

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.virhuman.testsdk.R
import com.virhuman.testsdk.databinding.ItemPostBinding
import com.virhuman.testsdk.model.CommentItem

/**
 * 社区动态列表适配器：
 * 采用 ListAdapter + DiffUtil 异步计算差量更新，替代全量 notifyDataSetChanged()，
 * 并通过 ViewBinding 绑定视图，支持评论按需展开渲染与语音播放状态同步。
 */
class CommunityPostAdapter(
    private val listener: Listener
) : ListAdapter<CommunityPostUiModel, CommunityPostAdapter.PostViewHolder>(DiffCallback) {

    interface Listener {
        fun onToggleLike(postId: Int)
        fun onToggleFavorite(postId: Int)
        fun onCommentClick(postId: Int)
        fun onToggleExpandText(postId: Int)
        fun onToggleAudio(postId: Int, audioUrl: String)
        fun onImageClick(urls: List<String>, index: Int)
        fun onLongPressPost(postId: Int, authorId: Int)
        fun onLongPressOwnComment(postId: Int, commentId: Int)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PostViewHolder {
        val binding = ItemPostBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PostViewHolder(binding, listener)
    }

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: PostViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        val changes = payloads.filterIsInstance<Set<*>>().flatten().filterIsInstance<ChangePayload>()
        if (changes.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        holder.bindPartial(getItem(position), changes.toSet())
    }

    class PostViewHolder(
        private val binding: ItemPostBinding,
        private val listener: Listener
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(post: CommunityPostUiModel) {
            val context = binding.root.context
            val density = context.resources.displayMetrics.density

            if (!post.authorAvatar.isNullOrBlank()) {
                Glide.with(context)
                    .load(post.authorAvatar)
                    .placeholder(post.fallbackAvatarRes)
                    .error(post.fallbackAvatarRes)
                    .circleCrop()
                    .into(binding.ivPostAvatar)
            } else {
                binding.ivPostAvatar.setImageResource(post.fallbackAvatarRes)
            }

            binding.tvPostName.text = post.authorName
            binding.tvPostTime.text = post.friendlyTime

            bindContent(post)

            if (post.postTags.isNotBlank()) {
                binding.tvPostTags.visibility = View.VISIBLE
                binding.tvPostTags.text = "标签: ${post.postTags}"
            } else {
                binding.tvPostTags.visibility = View.GONE
            }

            if (post.locationTags.isNotBlank()) {
                binding.tvPostLocation.visibility = View.VISIBLE
                binding.tvPostLocation.text = "位置: ${post.locationTags}"
            } else {
                binding.tvPostLocation.visibility = View.GONE
            }

            bindImages(post.imageUrls, density)
            bindAudio(post)
            bindLike(post)
            bindFavorite(post)

            binding.commentBtnLayout.setOnClickListener { listener.onCommentClick(post.id) }

            bindComments(post, density)

            binding.root.setOnLongClickListener {
                if (post.isOwner) {
                    listener.onLongPressPost(post.id, post.authorId)
                    true
                } else {
                    false
                }
            }
        }

        fun bindPartial(post: CommunityPostUiModel, changes: Set<ChangePayload>) {
            val density = binding.root.context.resources.displayMetrics.density
            if (ChangePayload.LIKE in changes) {
                bindLike(post)
            }
            if (ChangePayload.FAVORITE in changes) {
                bindFavorite(post)
            }
            if (ChangePayload.AUDIO in changes) {
                bindAudio(post)
            }
            if (ChangePayload.TEXT_EXPAND in changes) {
                bindContent(post)
            }
            if (ChangePayload.COMMENTS in changes) {
                bindComments(post, density)
            }
        }

        private fun bindContent(post: CommunityPostUiModel) {
            if (post.content.length > MAX_PREVIEW_CHARS) {
                binding.tvPostMore.visibility = View.VISIBLE
                if (post.isTextExpanded) {
                    binding.tvPostText.text = post.content
                    binding.tvPostText.maxLines = Int.MAX_VALUE
                    binding.tvPostMore.text = "收起"
                } else {
                    binding.tvPostText.text = post.content.take(MAX_PREVIEW_CHARS) + "..."
                    binding.tvPostText.maxLines = 4
                    binding.tvPostMore.text = "更多"
                }
                binding.tvPostMore.setOnClickListener { listener.onToggleExpandText(post.id) }
            } else {
                binding.tvPostText.text = post.content
                binding.tvPostText.maxLines = Int.MAX_VALUE
                binding.tvPostMore.visibility = View.GONE
                binding.tvPostMore.setOnClickListener(null)
            }
        }

        private fun bindLike(post: CommunityPostUiModel) {
            binding.ivLike.setImageResource(
                if (post.liked) R.drawable.ic_heart_red else R.drawable.ic_heart_black
            )
            binding.tvLikeCount.text = post.likeCount.toString()
            binding.likeBtn.setOnClickListener { listener.onToggleLike(post.id) }
        }

        private fun bindFavorite(post: CommunityPostUiModel) {
            binding.ivFav.setImageResource(
                if (post.favored) R.drawable.ic_star_yellow else R.drawable.ic_star_black
            )
            binding.tvFavCount.visibility = View.GONE
            binding.favBtnLayout.setOnClickListener { listener.onToggleFavorite(post.id) }
        }

        private fun bindAudio(post: CommunityPostUiModel) {
            val url = post.audioUrl
            if (url.isNullOrBlank()) {
                binding.audioContainer.visibility = View.GONE
                binding.ivAudioPlay.setOnClickListener(null)
                return
            }
            binding.audioContainer.visibility = View.VISIBLE
            binding.ivAudioPlay.setImageResource(
                if (post.isPlayingAudio) R.drawable.ic_pause else R.drawable.ic_play
            )
            binding.waveformAudioPost.setMax(100)
            binding.waveformAudioPost.setProgress(if (post.isPlayingAudio) 60 else 0)
            binding.tvAudioDurationPost.text = if (post.isPlayingAudio) "播放中" else "语音"
            binding.ivAudioPlay.setOnClickListener { listener.onToggleAudio(post.id, url) }
        }

        private fun bindImages(urls: List<String>, density: Float) {
            binding.imgContainer.removeAllViews()
            if (urls.isEmpty()) {
                binding.imgContainer.visibility = View.GONE
                return
            }
            binding.imgContainer.visibility = View.VISIBLE
            val context = binding.root.context

            if (urls.size == 1) {
                val card = CardView(context).apply {
                    radius = 8f * density
                    cardElevation = 0f
                    layoutParams = LinearLayout.LayoutParams(
                        (260 * density).toInt(),
                        (176 * density).toInt()
                    ).apply { bottomMargin = (8 * density).toInt() }
                }
                val banner = ImageView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                card.addView(banner)
                Glide.with(context)
                    .load(urls[0])
                    .placeholder(R.drawable.laoren1)
                    .error(R.drawable.laoren1)
                    .centerCrop()
                    .transform(RoundedCorners((10 * density).toInt()))
                    .into(banner)
                card.setOnClickListener { listener.onImageClick(urls, 0) }
                binding.imgContainer.addView(card)
                return
            }

            val grid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val columns = 3
            val spacing = (4 * density).toInt()
            val imageSize = (94 * density).toInt()
            var row: LinearLayout? = null

            urls.forEachIndexed { index, url ->
                if (index % columns == 0) {
                    row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = spacing }
                    }
                    grid.addView(row)
                }
                val card = CardView(context).apply {
                    radius = 6f * density
                    cardElevation = 0f
                    layoutParams = LinearLayout.LayoutParams(imageSize, imageSize).apply {
                        if (index % columns != 0) marginStart = spacing
                    }
                }
                val iv = ImageView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                card.addView(iv)
                Glide.with(context)
                    .load(url)
                    .placeholder(R.drawable.laoren1)
                    .error(R.drawable.laoren1)
                    .centerCrop()
                    .into(iv)
                card.setOnClickListener { listener.onImageClick(urls, index) }
                row?.addView(card)
            }
            binding.imgContainer.addView(grid)
        }

        private fun bindComments(post: CommunityPostUiModel, density: Float) {
            binding.commentsContainer.removeAllViews()
            if (!post.areCommentsExpanded || (post.comments.isEmpty() && !post.isCommentsLoading)) {
                binding.commentsContainer.visibility = View.GONE
                return
            }
            binding.commentsContainer.visibility = View.VISIBLE
            val context = binding.root.context

            if (post.isCommentsLoading && post.comments.isEmpty()) {
                val loadingTv = TextView(context).apply {
                    text = "正在加载评论..."
                    textSize = 13f
                    setTextColor(0xFF888888.toInt())
                    setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
                }
                binding.commentsContainer.addView(loadingTv)
                return
            }

            post.comments.forEachIndexed { idx, comment ->
                binding.commentsContainer.addView(createCommentRow(post.id, comment, density))
                if (idx < post.comments.lastIndex) {
                    val divider = View(context).apply {
                        setBackgroundColor(0xFFEEEEEE.toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            (1 * density).toInt().coerceAtLeast(1)
                        ).apply { marginStart = (52 * density).toInt() }
                    }
                    binding.commentsContainer.addView(divider)
                }
            }
        }

        private fun createCommentRow(postId: Int, comment: CommentItem, d: Float): View {
            val context = binding.root.context
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
                setBackgroundColor(0xFFF5F5F5.toInt())
            }
            val avatarView = ImageView(context).apply {
                val size = (32 * d).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            if (!comment.authorAvatar.isNullOrBlank()) {
                Glide.with(context)
                    .load(comment.authorAvatar)
                    .placeholder(R.drawable.ic_avatar_placeholder)
                    .error(R.drawable.ic_avatar_placeholder)
                    .circleCrop()
                    .into(avatarView)
            } else {
                avatarView.setImageResource(R.drawable.ic_avatar_placeholder)
            }
            row.addView(avatarView)

            val contentCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { marginStart = (10 * d).toInt() }
            }
            contentCol.addView(TextView(context).apply {
                text = comment.authorName
                textSize = 14f
                setTextColor(0xFF333333.toInt())
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            contentCol.addView(TextView(context).apply {
                text = comment.content
                textSize = 14f
                setTextColor(0xFF333333.toInt())
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, (3 * d).toInt(), 0, 0)
            })
            contentCol.addView(TextView(context).apply {
                text = comment.createTime
                textSize = 12f
                setTextColor(0xFF999999.toInt())
                setPadding(0, (3 * d).toInt(), 0, 0)
            })
            row.addView(contentCol)

            if (comment.isOwner) {
                row.setOnLongClickListener {
                    listener.onLongPressOwnComment(postId, comment.id)
                    true
                }
            }
            return row
        }
    }

    enum class ChangePayload {
        LIKE,
        FAVORITE,
        AUDIO,
        TEXT_EXPAND,
        COMMENTS
    }

    companion object {
        private const val MAX_PREVIEW_CHARS = 150

        val DiffCallback = object : DiffUtil.ItemCallback<CommunityPostUiModel>() {
            override fun areItemsTheSame(
                oldItem: CommunityPostUiModel,
                newItem: CommunityPostUiModel
            ): Boolean = oldItem.id == newItem.id

            override fun areContentsTheSame(
                oldItem: CommunityPostUiModel,
                newItem: CommunityPostUiModel
            ): Boolean = oldItem == newItem

            override fun getChangePayload(
                oldItem: CommunityPostUiModel,
                newItem: CommunityPostUiModel
            ): Any? {
                if (oldItem.authorName != newItem.authorName ||
                    oldItem.authorAvatar != newItem.authorAvatar ||
                    oldItem.fallbackAvatarRes != newItem.fallbackAvatarRes ||
                    oldItem.friendlyTime != newItem.friendlyTime ||
                    oldItem.postTags != newItem.postTags ||
                    oldItem.locationTags != newItem.locationTags ||
                    oldItem.imageUrls != newItem.imageUrls ||
                    oldItem.content != newItem.content ||
                    oldItem.audioUrl != newItem.audioUrl ||
                    oldItem.isOwner != newItem.isOwner
                ) {
                    return null
                }
                val changes = mutableSetOf<ChangePayload>()
                if (oldItem.liked != newItem.liked || oldItem.likeCount != newItem.likeCount) {
                    changes.add(ChangePayload.LIKE)
                }
                if (oldItem.favored != newItem.favored) {
                    changes.add(ChangePayload.FAVORITE)
                }
                if (oldItem.isPlayingAudio != newItem.isPlayingAudio) {
                    changes.add(ChangePayload.AUDIO)
                }
                if (oldItem.isTextExpanded != newItem.isTextExpanded) {
                    changes.add(ChangePayload.TEXT_EXPAND)
                }
                if (oldItem.areCommentsExpanded != newItem.areCommentsExpanded ||
                    oldItem.isCommentsLoading != newItem.isCommentsLoading ||
                    oldItem.comments != newItem.comments
                ) {
                    changes.add(ChangePayload.COMMENTS)
                }
                return changes.takeIf { it.isNotEmpty() }
            }
        }
    }
}
