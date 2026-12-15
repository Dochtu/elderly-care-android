package com.virhuman.testsdk.community.ui

import com.virhuman.testsdk.model.CommentItem

/**
 * 社区列表项不可变 UI 模型（配合 ListAdapter + DiffUtil 进行异步差量计算）。
 */
data class CommunityPostUiModel(
    val id: Int,
    val authorId: Int,
    val authorName: String,
    val authorAvatar: String?,
    val fallbackAvatarRes: Int,
    val content: String,
    val friendlyTime: String,
    val postTags: String,
    val locationTags: String,
    val imageUrls: List<String>,
    val audioUrl: String?,
    val likeCount: Int,
    val favCount: Int,
    val liked: Boolean,
    val favored: Boolean,
    val isOwner: Boolean,
    val isPlayingAudio: Boolean,
    val isTextExpanded: Boolean,
    val areCommentsExpanded: Boolean,
    val isCommentsLoading: Boolean,
    val comments: List<CommentItem>
)

/**
 * 社区页面单向数据流（UDF）UI 状态快照。
 */
data class CommunityUiState(
    val posts: List<CommunityPostUiModel> = emptyList(),
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val currentPage: Int = 1,
    val searchQuery: String = "",
    val isEmptyPlaceholderVisible: Boolean = false
)

/**
 * 社区页面一次性副作用事件（经由 Channel 发送，避免屏幕旋转或重新订阅时重复触发）。
 */
sealed interface CommunityUiEvent {
    data class ShowToast(val message: String) : CommunityUiEvent
    data class OpenCommentInput(val postId: Int) : CommunityUiEvent
    data class ConfirmDeletePost(val postId: Int) : CommunityUiEvent
    data class ConfirmDeleteComment(val postId: Int, val commentId: Int) : CommunityUiEvent
    data class OpenImageViewer(val urls: List<String>, val startIndex: Int) : CommunityUiEvent
}
