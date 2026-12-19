package com.virhuman.testsdk.fragments

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SearchView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.virhuman.testsdk.community.ui.CommunityAudioPlayer
import com.virhuman.testsdk.community.ui.CommunityDialogs
import com.virhuman.testsdk.community.ui.CommunityPostAdapter
import com.virhuman.testsdk.community.ui.CommunityUiEvent
import com.virhuman.testsdk.community.ui.CommunityViewModel
import com.virhuman.testsdk.databinding.FragmentFeaturesBinding
import com.virhuman.testsdk.net.UserApi
import com.virhuman.testsdk.ui.CreatePostActivity
import com.virhuman.testsdk.ui.MainContainerActivity
import com.virhuman.testsdk.ui.MyHomeActivity
import com.virhuman.testsdk.ui.NotificationsActivity
import com.virhuman.testsdk.utils.AuthStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * 社区交互页（Kotlin 渐进式 MVVM 重构视图层）：
 * - 仅承担视图绑定、列表滚动监听与一次性事件响应，总行数控制在 300 行内（原 Java 版 2004 行）；
 * - 使用 ViewBinding 并在 onDestroyView 置空，避免 Fragment 视图树泄漏；
 * - 使用 repeatOnLifecycle(Lifecycle.State.RESUMED) 配合宿主 setMaxLifecycle 在 Tab 隐藏时暂停收集。
 */
@AndroidEntryPoint
class FeaturesFragment : Fragment() {

    private var _binding: FragmentFeaturesBinding? = null
    private val binding: FragmentFeaturesBinding
        get() = checkNotNull(_binding) { "FragmentFeaturesBinding accessed outside view lifecycle" }

    private val viewModel: CommunityViewModel by viewModels()

    private var postAdapter: CommunityPostAdapter? = null
    private var audioPlayer: CommunityAudioPlayer? = null
    private var activeDialog: Dialog? = null

    private val createPostLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refresh()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFeaturesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        audioPlayer = CommunityAudioPlayer { playingPostId ->
            viewModel.onAudioPlaybackChanged(playingPostId)
        }
        setupRecyclerView()
        setupTopBarAndActions()
        setupSearchAndTagPills()
        observeStateAndEvents()
    }

    private fun setupRecyclerView() {
        val layoutManager = LinearLayoutManager(requireContext())
        val adapter = CommunityPostAdapter(object : CommunityPostAdapter.Listener {
            override fun onToggleLike(postId: Int) = viewModel.onToggleLike(postId)
            override fun onToggleFavorite(postId: Int) = viewModel.onToggleFavorite(postId)
            override fun onCommentClick(postId: Int) = viewModel.onCommentActionClicked(postId)
            override fun onToggleExpandText(postId: Int) = viewModel.onToggleExpandText(postId)
            override fun onToggleAudio(postId: Int, audioUrl: String) {
                audioPlayer?.toggle(postId, audioUrl)
            }
            override fun onImageClick(urls: List<String>, index: Int) {
                viewModel.onImageClicked(urls, index)
            }
            override fun onLongPressPost(postId: Int, authorId: Int) {
                viewModel.requestDeletePost(postId, authorId)
            }
            override fun onLongPressOwnComment(postId: Int, commentId: Int) {
                viewModel.requestDeleteComment(postId, commentId)
            }
        })
        postAdapter = adapter

        binding.rvPosts.layoutManager = layoutManager
        binding.rvPosts.setItemViewCacheSize(12)
        binding.rvPosts.adapter = adapter
        binding.rvPosts.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                val ctx = context ?: return
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    Glide.with(ctx).resumeRequests()
                } else {
                    Glide.with(ctx).pauseRequests()
                }
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val total = layoutManager.itemCount
                val lastVisible = layoutManager.findLastVisibleItemPosition()
                if (total > 0 && lastVisible >= total - PAGINATION_PREFETCH_THRESHOLD) {
                    viewModel.loadNextPage()
                }
            }
        })

        binding.swipeRefresh.setOnRefreshListener { viewModel.refresh() }
    }

    private fun setupTopBarAndActions() {
        binding.ivNotifications.setOnClickListener {
            startActivity(Intent(requireContext(), NotificationsActivity::class.java))
        }
        binding.btnAddPost.setOnClickListener {
            createPostLauncher.launch(Intent(requireContext(), CreatePostActivity::class.java))
        }
        binding.ivCommunityHome.setOnClickListener { navigateToMyCommunityHome() }
    }

    private fun setupSearchAndTagPills() {
        val searchText = binding.searchView.findViewById<View>(androidx.appcompat.R.id.search_src_text)
        searchText?.setOnFocusChangeListener { _, hasFocus ->
            val host = activity as? MainContainerActivity ?: return@setOnFocusChangeListener
            if (hasFocus) host.hideBottomNavigation() else host.showBottomNavigation()
        }

        binding.searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                val keyword = query?.trim().orEmpty()
                if (keyword.isNotEmpty()) {
                    viewModel.submitSearch(keyword)
                } else {
                    viewModel.clearSearch()
                }
                hideKeyboardAndRestoreNav()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                if (newText.isNullOrBlank() && viewModel.uiState.value.searchQuery.isNotEmpty()) {
                    viewModel.clearSearch()
                }
                return false
            }
        })

        binding.tagContainer.children.filterIsInstance<TextView>().forEach { chip ->
            chip.isClickable = true
            chip.isFocusable = true
            chip.setOnClickListener {
                val tagKeyword = chip.text.toString().removePrefix("#").trim()
                binding.searchView.setQuery(tagKeyword, true)
            }
        }
    }

    private fun observeStateAndEvents() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    viewModel.uiState.collect { state ->
                        binding.swipeRefresh.isRefreshing = state.isRefreshing
                        binding.tvPlaceholder.isVisible = state.isEmptyPlaceholderVisible
                        postAdapter?.submitList(state.posts)
                    }
                }
                launch {
                    viewModel.events.collect { event -> handleUiEvent(event) }
                }
            }
        }
    }

    private fun handleUiEvent(event: CommunityUiEvent) {
        val ctx = context ?: return
        when (event) {
            is CommunityUiEvent.ShowToast -> {
                Toast.makeText(ctx, event.message, Toast.LENGTH_SHORT).show()
            }
            is CommunityUiEvent.OpenCommentInput -> {
                activeDialog?.dismiss()
                activeDialog = CommunityDialogs.showCommentInputDialog(ctx) { content ->
                    viewModel.submitComment(event.postId, content)
                }
            }
            is CommunityUiEvent.ConfirmDeletePost -> {
                activeDialog?.dismiss()
                activeDialog = CommunityDialogs.showDeleteConfirmDialog(
                    context = ctx,
                    title = "删除帖子",
                    message = "确定要删除这条帖子吗？删除后无法恢复。"
                ) { viewModel.confirmDeletePost(event.postId) }
            }
            is CommunityUiEvent.ConfirmDeleteComment -> {
                activeDialog?.dismiss()
                activeDialog = CommunityDialogs.showDeleteConfirmDialog(
                    context = ctx,
                    title = "删除评论",
                    message = "确定要删除这条评论吗？删除后无法恢复。"
                ) { viewModel.confirmDeleteComment(event.postId, event.commentId) }
            }
            is CommunityUiEvent.OpenImageViewer -> {
                activeDialog?.dismiss()
                activeDialog = CommunityDialogs.showImageViewerDialog(ctx, event.urls, event.startIndex)
            }
        }
    }

    private fun navigateToMyCommunityHome() {
        val act = activity ?: return
        val userId = AuthStore.getUserId(act)
        if (userId <= 0) {
            Toast.makeText(act, "请先登录", Toast.LENGTH_SHORT).show()
            return
        }
        UserApi.getUserProfile(act, userId, object : UserApi.UserInfoCallback {
            override fun onSuccess(response: UserApi.UserInfoResponse?) {
                val host = activity ?: return
                host.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    val intent = Intent(host, MyHomeActivity::class.java).apply {
                        val data = response?.data
                        putExtra("author_id", data?.id ?: userId)
                        putExtra("username", data?.username)
                        putExtra("realname", data?.realname)
                        putExtra("avatar", data?.avatar)
                    }
                    startActivity(intent)
                }
            }

            override fun onFailure(errorMessage: String?, t: Throwable?) {
                val host = activity ?: return
                host.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    startActivity(Intent(host, MyHomeActivity::class.java).putExtra("author_id", userId))
                }
            }
        })
    }

    private fun hideKeyboardAndRestoreNav() {
        val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.searchView.windowToken, 0)
        binding.searchView.clearFocus()
        (activity as? MainContainerActivity)?.showBottomNavigation()
    }

    override fun onStop() {
        super.onStop()
        audioPlayer?.stop()
    }

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        audioPlayer?.stop()
        audioPlayer = null
        context?.let { Glide.with(it).resumeRequests() }
        binding.rvPosts.clearOnScrollListeners()
        binding.rvPosts.adapter = null
        postAdapter = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val PAGINATION_PREFETCH_THRESHOLD = 3
    }
}
