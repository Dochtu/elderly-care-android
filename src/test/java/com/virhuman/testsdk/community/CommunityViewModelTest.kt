package com.virhuman.testsdk.community

import com.google.gson.JsonParser
import com.virhuman.testsdk.community.data.CommunityRepository
import com.virhuman.testsdk.community.data.CommunitySessionProvider
import com.virhuman.testsdk.community.data.local.PostDao
import com.virhuman.testsdk.community.data.local.PostEntity
import com.virhuman.testsdk.community.data.remote.CommunityApiService
import com.virhuman.testsdk.community.data.remote.CreateCommentRequest
import com.virhuman.testsdk.community.ui.CommunityUiEvent
import com.virhuman.testsdk.community.ui.CommunityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial load fetches only page 1 into Room SSOT without N+1 comment requests and lazy loads comments on demand`() = runTest {
        val fakeApi = FakeCommunityApiService()
        val fakeDao = InMemoryPostDao()
        val fakeSession = FakeSessionProvider()
        val repository = CommunityRepository(
            apiService = fakeApi,
            postDao = fakeDao,
            sessionProvider = fakeSession,
            ioDispatcher = testDispatcher
        )

        val viewModel = CommunityViewModel(
            repository = repository,
            sessionProvider = fakeSession
        )

        val collectorJob = backgroundScope.launch(testDispatcher) {
            viewModel.uiState.collect {}
        }

        // 首屏仅请求第 1 页，评论接口调用次数为 0（彻底消除 N+1 串行拉评论）
        assertEquals(listOf(1), fakeApi.requestedPages)
        assertEquals(0, fakeApi.commentRequestCount)
        assertEquals(15, viewModel.uiState.value.posts.size)
        assertTrue(viewModel.uiState.value.hasMore)

        // 触发下一页增量分页
        viewModel.loadNextPage()
        assertEquals(listOf(1, 2), fakeApi.requestedPages)
        assertEquals(20, viewModel.uiState.value.posts.size)

        // 点击单条帖子评论时才按需懒加载该帖评论，并通过 Channel 发送一次性事件
        viewModel.onCommentActionClicked(postId = 101)
        assertEquals(1, fakeApi.commentRequestCount)
        val event = viewModel.events.first()
        assertTrue(event is CommunityUiEvent.OpenCommentInput)
        assertEquals(101, (event as CommunityUiEvent.OpenCommentInput).postId)

        val post101 = viewModel.uiState.value.posts.first { it.id == 101 }
        assertEquals(1, post101.comments.size)
        assertEquals("真不错！", post101.comments.first().content)

        collectorJob.cancel()
    }

    @Test
    fun `confirmDeleteComment rolls back comment list when delete API fails`() = runTest {
        val fakeApi = FakeCommunityApiService().apply { failDeleteComment = true }
        val fakeDao = InMemoryPostDao()
        val fakeSession = FakeSessionProvider()
        val repository = CommunityRepository(
            apiService = fakeApi,
            postDao = fakeDao,
            sessionProvider = fakeSession,
            ioDispatcher = testDispatcher
        )
        val viewModel = CommunityViewModel(repository = repository, sessionProvider = fakeSession)
        val collectorJob = backgroundScope.launch(testDispatcher) {
            viewModel.uiState.collect {}
        }

        viewModel.onToggleCommentsSection(postId = 101)
        assertEquals(1, viewModel.uiState.value.posts.first { it.id == 101 }.comments.size)

        viewModel.confirmDeleteComment(postId = 101, commentId = 9001)
        assertEquals(1, viewModel.uiState.value.posts.first { it.id == 101 }.comments.size)
        assertTrue(viewModel.events.first() is CommunityUiEvent.ShowToast)

        collectorJob.cancel()
    }

    private class FakeSessionProvider : CommunitySessionProvider {
        private val liked = mutableSetOf<Int>()
        override fun getToken(): String = "unit-test-token"
        override fun getUserId(): Int = 7
        override fun getUsername(): String = "测试长者"
        override fun getAvatarUrl(): String = ""
        override fun getLikedPostIds(): Set<Int> = liked
        override fun setPostLiked(postId: Int, liked: Boolean) {
            if (liked) this.liked.add(postId) else this.liked.remove(postId)
        }
    }

    private class InMemoryPostDao : PostDao {
        private val flow = MutableStateFlow<List<PostEntity>>(emptyList())

        override fun observeAllPosts(): Flow<List<PostEntity>> = flow
        override suspend fun count(): Int = flow.value.size
        override suspend fun findById(postId: Int): PostEntity? = flow.value.find { it.id == postId }
        override suspend fun searchCachedPosts(keyword: String): List<PostEntity> =
            flow.value.filter { it.content.contains(keyword) }

        override suspend fun upsertPosts(posts: List<PostEntity>) {
            val map = flow.value.associateBy { it.id }.toMutableMap()
            posts.forEach { map[it.id] = it }
            flow.value = map.values.sortedBy { it.sortOrder }
        }

        override suspend fun clearAll() {
            flow.value = emptyList()
        }

        override suspend fun deleteById(postId: Int) {
            flow.value = flow.value.filterNot { it.id == postId }
        }

        override suspend fun updateLikeState(postId: Int, liked: Boolean, likeCount: Int) {
            flow.value = flow.value.map {
                if (it.id == postId) it.copy(liked = liked, likeCount = likeCount) else it
            }
        }

        override suspend fun updateFavState(postId: Int, favored: Boolean, favCount: Int) {
            flow.value = flow.value.map {
                if (it.id == postId) it.copy(favored = favored, favCount = favCount) else it
            }
        }
    }

    private class FakeCommunityApiService : CommunityApiService {
        val requestedPages = mutableListOf<Int>()
        var commentRequestCount = 0
        var failDeleteComment = false

        override suspend fun getPostsPage(page: Int, pageSize: Int) = run {
            requestedPages.add(page)
            val count = if (page == 1) 15 else 5
            val records = (1..count).joinToString(",") { idx ->
                val id = page * 100 + idx
                """{"id":$id,"content":"帖子#$id","likeCount":2,"author":{"id":1,"realname":"张大爷"}}"""
            }
            JsonParser.parseString(
                """{"success":true,"data":{"page":$page,"size":$pageSize,"total":20,"records":[$records]}}"""
            ).asJsonObject
        }

        override suspend fun searchPosts(keyword: String) =
            JsonParser.parseString("""{"success":true,"data":[]}""").asJsonObject

        override suspend fun getUserCollects(userId: Int) =
            JsonParser.parseString("""{"success":true,"data":[]}""").asJsonObject

        override suspend fun getCommentsByPost(postId: Int) = run {
            commentRequestCount++
            JsonParser.parseString(
                """{"success":true,"data":[{"id":9001,"userId":8,"content":"真不错！","user":{"username":"李奶奶"}}]}"""
            ).asJsonObject
        }

        override suspend fun createComment(body: CreateCommentRequest): Response<ResponseBody> =
            Response.success(ResponseBody.create(MediaType.parse("application/json"), "{}"))

        override suspend fun deleteComment(commentId: Int): Response<ResponseBody> =
            if (failDeleteComment) {
                Response.error(500, ResponseBody.create(MediaType.parse("application/json"), "{}"))
            } else {
                Response.success(ResponseBody.create(MediaType.parse("application/json"), "{}"))
            }

        override suspend fun deletePost(postId: Int): Response<ResponseBody> =
            Response.success(ResponseBody.create(MediaType.parse("application/json"), "{}"))
    }
}
