package com.virhuman.testsdk.community.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.virhuman.testsdk.R
import com.virhuman.testsdk.community.data.CommunityRepository
import com.virhuman.testsdk.community.data.CommunitySessionProvider
import com.virhuman.testsdk.community.data.local.PostEntity
import com.virhuman.testsdk.model.CommentItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 社区模块 ViewModel：
 * - 通过 Hilt 注入 CommunityRepository 与 CommunitySessionProvider；
 * - 基于 viewModelScope + StateFlow 输出不可变 UI 状态树，驱动单向数据流（UDF）；
 * - 基于 Channel 处理 Toast、弹窗确认等一次性 UI 事件；
 * - 支持分页增量加载与评论按需懒加载。
 */
@HiltViewModel
class CommunityViewModel @Inject constructor(
    private val repository: CommunityRepository,
    private val sessionProvider: CommunitySessionProvider
) : ViewModel() {

    private data class OverlayState(
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = true,
        val currentPage: Int = 1,
        val searchQuery: String = "",
        val searchResults: List<PostEntity>? = null,
        val playingAudioPostId: Int? = null,
        val expandedTextIds: Set<Int> = emptySet(),
        val expandedCommentIds: Set<Int> = emptySet(),
        val loadingCommentIds: Set<Int> = emptySet(),
        val commentsByPostId: Map<Int, List<CommentItem>> = emptyMap(),
        val hasCompletedInitialLoad: Boolean = false
    )

    private val overlayFlow = MutableStateFlow(OverlayState())

    private val _events = Channel<CommunityUiEvent>(Channel.BUFFERED)
    val events: Flow<CommunityUiEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<CommunityUiState> = combine(
        repository.observePosts,
        overlayFlow
    ) { cachedEntities, overlay ->
        val sourceEntities = overlay.searchResults ?: cachedEntities
        val currentUid = sessionProvider.getUserId()
        val uiPosts = sourceEntities.map { entity ->
            entity.toUiModel(
                currentUid = currentUid,
                playingAudioPostId = overlay.playingAudioPostId,
                isTextExpanded = overlay.expandedTextIds.contains(entity.id),
                areCommentsExpanded = overlay.expandedCommentIds.contains(entity.id),
                isCommentsLoading = overlay.loadingCommentIds.contains(entity.id),
                comments = overlay.commentsByPostId[entity.id].orEmpty()
            )
        }
        CommunityUiState(
            posts = uiPosts,
            isRefreshing = overlay.isRefreshing,
            isLoadingMore = overlay.isLoadingMore,
            hasMore = overlay.hasMore && overlay.searchResults == null,
            currentPage = overlay.currentPage,
            searchQuery = overlay.searchQuery,
            isEmptyPlaceholderVisible = overlay.hasCompletedInitialLoad &&
                !overlay.isRefreshing &&
                uiPosts.isEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CommunityUiState(isRefreshing = true)
    )

    init {
        refresh()
    }

    fun refresh() {
        val activeQuery = overlayFlow.value.searchQuery
        if (activeQuery.isNotBlank()) {
            submitSearch(activeQuery)
            return
        }
        if (overlayFlow.value.isRefreshing) return

        overlayFlow.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            repository.fetchPage(page = 1, isRefresh = true)
                .onSuccess { pageResult ->
                    overlayFlow.update {
                        it.copy(
                            isRefreshing = false,
                            currentPage = pageResult.currentPage,
                            hasMore = pageResult.hasMore,
                            searchResults = null,
                            hasCompletedInitialLoad = true
                        )
                    }
                }
                .onFailure { err ->
                    overlayFlow.update {
                        it.copy(
                            isRefreshing = false,
                            hasCompletedInitialLoad = true
                        )
                    }
                    _events.trySend(
                        CommunityUiEvent.ShowToast(err.message ?: "刷新失败，已展示离线缓存")
                    )
                }
        }
    }

    fun loadNextPage() {
        val snapshot = overlayFlow.value
        if (snapshot.isRefreshing ||
            snapshot.isLoadingMore ||
            !snapshot.hasMore ||
            snapshot.searchResults != null
        ) {
            return
        }

        val nextPage = snapshot.currentPage + 1
        overlayFlow.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            repository.fetchPage(page = nextPage, isRefresh = false)
                .onSuccess { pageResult ->
                    overlayFlow.update {
                        it.copy(
                            isLoadingMore = false,
                            currentPage = pageResult.currentPage,
                            hasMore = pageResult.hasMore
                        )
                    }
                }
                .onFailure {
                    overlayFlow.update { it.copy(isLoadingMore = false) }
                    _events.trySend(CommunityUiEvent.ShowToast("加载更多失败，请稍后重试"))
                }
        }
    }

    fun submitSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            clearSearch()
            return
        }
        overlayFlow.update { it.copy(isRefreshing = true, searchQuery = query) }
        viewModelScope.launch {
            repository.searchPosts(query)
                .onSuccess { list ->
                    overlayFlow.update {
                        it.copy(
                            isRefreshing = false,
                            searchResults = list,
                            hasCompletedInitialLoad = true
                        )
                    }
                    if (list.isEmpty()) {
                        _events.trySend(CommunityUiEvent.ShowToast("未找到匹配的社区动态"))
                    }
                }
                .onFailure {
                    overlayFlow.update { it.copy(isRefreshing = false) }
                    _events.trySend(CommunityUiEvent.ShowToast("搜索出错，请稍后重试"))
                }
        }
    }

    fun clearSearch() {
        val hadSearch = overlayFlow.value.searchQuery.isNotEmpty() || overlayFlow.value.searchResults != null
        overlayFlow.update { it.copy(searchQuery = "", searchResults = null) }
        if (hadSearch) {
            refresh()
        }
    }

    fun onToggleExpandText(postId: Int) {
        overlayFlow.update { state ->
            val updated = state.expandedTextIds.toMutableSet()
            if (!updated.add(postId)) {
                updated.remove(postId)
            }
            state.copy(expandedTextIds = updated)
        }
    }

    fun onToggleLike(postId: Int) {
        viewModelScope.launch {
            repository.toggleLike(postId)
            overlayFlow.update { state ->
                val searchList = state.searchResults ?: return@update state
                state.copy(
                    searchResults = searchList.map { post ->
                        if (post.id == postId) {
                            val nextLiked = !post.liked
                            post.copy(
                                liked = nextLiked,
                                likeCount = (post.likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                            )
                        } else {
                            post
                        }
                    }
                )
            }
        }
    }

    fun onToggleFavorite(postId: Int) {
        viewModelScope.launch {
            repository.toggleFavorite(postId)
                .onSuccess { favored ->
                    overlayFlow.update { state ->
                        val searchList = state.searchResults ?: return@update state
                        state.copy(
                            searchResults = searchList.map { post ->
                                if (post.id == postId) post.copy(favored = favored) else post
                            }
                        )
                    }
                }
                .onFailure { err ->
                    _events.trySend(CommunityUiEvent.ShowToast(err.message ?: "请先登录后再收藏"))
                }
        }
    }

    /**
     * 点击评论按钮：按需懒加载该帖评论（若尚未加载），并唤起评论输入框。
     */
    fun onCommentActionClicked(postId: Int) {
        ensureCommentsLoadedLazy(postId)
        _events.trySend(CommunityUiEvent.OpenCommentInput(postId))
    }

    /**
     * 展开或折叠单条帖子的评论区；首次展开时触发按需懒加载。
     */
    fun onToggleCommentsSection(postId: Int) {
        val isCurrentlyExpanded = overlayFlow.value.expandedCommentIds.contains(postId)
        if (isCurrentlyExpanded) {
            overlayFlow.update { it.copy(expandedCommentIds = it.expandedCommentIds - postId) }
        } else {
            ensureCommentsLoadedLazy(postId)
        }
    }

    private fun ensureCommentsLoadedLazy(postId: Int) {
        val snapshot = overlayFlow.value
        if (snapshot.loadingCommentIds.contains(postId)) return
        val alreadyLoaded = snapshot.commentsByPostId.containsKey(postId)
        overlayFlow.update {
            it.copy(
                expandedCommentIds = it.expandedCommentIds + postId,
                loadingCommentIds = if (alreadyLoaded) it.loadingCommentIds else (it.loadingCommentIds + postId)
            )
        }
        if (alreadyLoaded) return

        viewModelScope.launch {
            repository.fetchCommentsForPost(postId)
                .onSuccess { comments ->
                    overlayFlow.update {
                        it.copy(
                            loadingCommentIds = it.loadingCommentIds - postId,
                            commentsByPostId = it.commentsByPostId + (postId to comments)
                        )
                    }
                }
                .onFailure {
                    overlayFlow.update { it.copy(loadingCommentIds = it.loadingCommentIds - postId) }
                }
        }
    }

    fun submitComment(postId: Int, content: String) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            _events.trySend(CommunityUiEvent.ShowToast("请输入评论内容"))
            return
        }
        viewModelScope.launch {
            repository.submitComment(postId, trimmed)
                .onSuccess { newComment ->
                    overlayFlow.update { state ->
                        val existing = state.commentsByPostId[postId].orEmpty()
                        state.copy(
                            expandedCommentIds = state.expandedCommentIds + postId,
                            commentsByPostId = state.commentsByPostId + (postId to (existing + newComment))
                        )
                    }
                    _events.trySend(CommunityUiEvent.ShowToast("评论发表成功"))
                }
                .onFailure { err ->
                    _events.trySend(CommunityUiEvent.ShowToast(err.message ?: "评论发表失败，请重试"))
                }
        }
    }

    fun requestDeletePost(postId: Int, authorId: Int) {
        val currentUid = sessionProvider.getUserId()
        if (currentUid <= 0 || currentUid != authorId) return
        _events.trySend(CommunityUiEvent.ConfirmDeletePost(postId))
    }

    fun confirmDeletePost(postId: Int) {
        viewModelScope.launch {
            repository.deletePost(postId)
                .onSuccess {
                    overlayFlow.update { state ->
                        state.copy(
                            searchResults = state.searchResults?.filterNot { it.id == postId },
                            commentsByPostId = state.commentsByPostId - postId
                        )
                    }
                    _events.trySend(CommunityUiEvent.ShowToast("帖子已删除"))
                }
                .onFailure { err ->
                    _events.trySend(CommunityUiEvent.ShowToast(err.message ?: "删除失败，请重试"))
                }
        }
    }

    fun requestDeleteComment(postId: Int, commentId: Int) {
        _events.trySend(CommunityUiEvent.ConfirmDeleteComment(postId, commentId))
    }

    fun confirmDeleteComment(postId: Int, commentId: Int) {
        val previousComments = overlayFlow.value.commentsByPostId[postId].orEmpty()
        overlayFlow.update { state ->
            val updatedList = previousComments.filterNot { it.id == commentId }
            state.copy(commentsByPostId = state.commentsByPostId + (postId to updatedList))
        }
        viewModelScope.launch {
            repository.deleteComment(commentId)
                .onFailure {
                    overlayFlow.update { state ->
                        state.copy(commentsByPostId = state.commentsByPostId + (postId to previousComments))
                    }
                    _events.trySend(CommunityUiEvent.ShowToast("评论删除失败，请重试"))
                }
        }
    }

    fun onAudioPlaybackChanged(playingPostId: Int?) {
        overlayFlow.update { it.copy(playingAudioPostId = playingPostId) }
    }

    fun onImageClicked(urls: List<String>, index: Int) {
        if (urls.isNotEmpty()) {
            _events.trySend(CommunityUiEvent.OpenImageViewer(urls, index))
        }
    }

    private fun PostEntity.toUiModel(
        currentUid: Int,
        playingAudioPostId: Int?,
        isTextExpanded: Boolean,
        areCommentsExpanded: Boolean,
        isCommentsLoading: Boolean,
        comments: List<CommentItem>
    ): CommunityPostUiModel {
        return CommunityPostUiModel(
            id = id,
            authorId = authorId,
            authorName = authorName,
            authorAvatar = authorAvatar,
            fallbackAvatarRes = resolveFallbackAvatarRes(authorId),
            content = content,
            friendlyTime = friendlyTime,
            postTags = postTags,
            locationTags = locationTags,
            imageUrls = CommunityRepository.parseImageUrls(imagesCsv),
            audioUrl = audioUrl,
            likeCount = likeCount,
            favCount = favCount,
            liked = liked,
            favored = favored,
            isOwner = currentUid > 0 && currentUid == authorId,
            isPlayingAudio = playingAudioPostId == id,
            isTextExpanded = isTextExpanded,
            areCommentsExpanded = areCommentsExpanded,
            isCommentsLoading = isCommentsLoading,
            comments = comments
        )
    }
    private fun resolveFallbackAvatarRes(authorId: Int): Int {
        return when (((authorId % 4) + 4) % 4) {
            1 -> R.drawable.laoren1
            2 -> R.drawable.laoren2
            3 -> R.drawable.laoren3
            else -> R.drawable.background1
        }
    }
}
