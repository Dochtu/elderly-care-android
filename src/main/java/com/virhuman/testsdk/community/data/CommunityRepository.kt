package com.virhuman.testsdk.community.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.virhuman.testsdk.community.data.local.PostDao
import com.virhuman.testsdk.community.data.local.PostEntity
import com.virhuman.testsdk.community.data.remote.CommunityApiService
import com.virhuman.testsdk.community.data.remote.CreateCommentRequest
import com.virhuman.testsdk.community.data.remote.PageFetchResult
import com.virhuman.testsdk.community.di.IoDispatcher
import com.virhuman.testsdk.model.CommentItem
import com.virhuman.testsdk.net.ApiConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

/**
 * 抽象当前登录态与本地点赞偏好，支持构造函数依赖注入（DI）与纯 JVM 单元测试。
 */
interface CommunitySessionProvider {
    fun getToken(): String?
    fun getUserId(): Int
    fun getUsername(): String
    fun getAvatarUrl(): String
    fun getLikedPostIds(): Set<Int>
    fun setPostLiked(postId: Int, liked: Boolean)
}

/**
 * 社区数据仓库（MVVM + Repository 分层）：
 * - 以 Room（PostDao）作为单一数据源（SSOT），实现社区动态离线秒开；
 * - 将原有的 do-while 全量拉页 + N+1 串行拉评论，重构为按页增量加载 + 评论按需懒加载。
 */
@Singleton
class CommunityRepository @Inject constructor(
    private val apiService: CommunityApiService,
    private val postDao: PostDao,
    private val sessionProvider: CommunitySessionProvider,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    val observePosts: Flow<List<PostEntity>> = postDao.observeAllPosts()

    suspend fun fetchPage(
        page: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        isRefresh: Boolean = page == 1
    ): Result<PageFetchResult> = withContext(ioDispatcher) {
        val token = sessionProvider.getToken()?.trim().orEmpty()
        if (token.isEmpty()) {
            seedFallbackIfEmpty()
            return@withContext Result.success(
                PageFetchResult(
                    fetchedCount = SAMPLE_POST_COUNT,
                    currentPage = 1,
                    hasMore = false,
                    fromFallbackSeed = true
                )
            )
        }

        runSuspendCatching {
            val root = apiService.getPostsPage(page = page, pageSize = pageSize)
            val success = root.optBoolean("success", true)
            if (!success) {
                throw IllegalStateException(root.optString("message", "社区列表加载失败"))
            }

            val collectedIds = if (isRefresh) fetchCollectedPostIdsSafely() else emptySet()
            val likedIds = sessionProvider.getLikedPostIds()

            val dataElement = root.get("data")
            var resolvedPage = page
            var totalPages = page
            val rawArray: JsonArray? = when {
                dataElement != null && dataElement.isJsonObject -> {
                    val dataObj = dataElement.asJsonObject
                    resolvedPage = dataObj.optInt("page", page)
                    val total = dataObj.optInt("total", 0)
                    val size = dataObj.optInt("size", pageSize).coerceAtLeast(1)
                    totalPages = if (total > 0) ceil(total.toDouble() / size).toInt() else resolvedPage
                    dataObj.optArray("records") ?: dataObj.optArray("data")
                }
                dataElement != null && dataElement.isJsonArray -> {
                    totalPages = 1
                    dataElement.asJsonArray
                }
                else -> null
            }

            val baseOrder = (resolvedPage - 1).coerceAtLeast(0) * pageSize
            val entities = parsePostEntities(
                array = rawArray,
                baseOrder = baseOrder,
                collectedIds = collectedIds,
                likedIds = likedIds
            )

            if (isRefresh) {
                postDao.replaceFirstPage(entities)
            } else if (entities.isNotEmpty()) {
                postDao.upsertPosts(entities)
            }

            val hasMore = entities.size >= pageSize && resolvedPage < totalPages
            PageFetchResult(
                fetchedCount = entities.size,
                currentPage = resolvedPage,
                hasMore = hasMore
            )
        }.recoverCatching { error ->
            if (postDao.count() == 0) {
                seedFallbackIfEmpty()
                PageFetchResult(
                    fetchedCount = SAMPLE_POST_COUNT,
                    currentPage = 1,
                    hasMore = false,
                    fromFallbackSeed = true
                )
            } else {
                throw error
            }
        }
    }

    suspend fun searchPosts(keyword: String): Result<List<PostEntity>> = withContext(ioDispatcher) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        val token = sessionProvider.getToken()?.trim().orEmpty()
        if (token.isEmpty()) {
            return@withContext Result.success(postDao.searchCachedPosts(trimmed))
        }

        runSuspendCatching {
            val root = apiService.searchPosts(trimmed)
            if (!root.optBoolean("success", true)) {
                throw IllegalStateException("搜索请求未成功")
            }
            val dataElement = root.get("data")
            val array = when {
                dataElement != null && dataElement.isJsonObject -> {
                    val obj = dataElement.asJsonObject
                    obj.optArray("records") ?: obj.optArray("data")
                }
                dataElement != null && dataElement.isJsonArray -> dataElement.asJsonArray
                else -> null
            }
            parsePostEntities(
                array = array,
                baseOrder = 0,
                collectedIds = emptySet(),
                likedIds = sessionProvider.getLikedPostIds()
            )
        }.recoverCatching {
            postDao.searchCachedPosts(trimmed)
        }
    }

    /**
     * 按需懒加载单条帖子的评论列表，彻底消除原首屏 N+1 串行查评论阻塞。
     */
    suspend fun fetchCommentsForPost(postId: Int): Result<List<CommentItem>> = withContext(ioDispatcher) {
        if (postId <= 0 || sessionProvider.getToken().isNullOrBlank()) {
            return@withContext Result.success(emptyList())
        }
        runSuspendCatching {
            val currentUid = sessionProvider.getUserId()
            val root = apiService.getCommentsByPost(postId)
            val array = root.optArray("data") ?: return@runSuspendCatching emptyList()
            val result = ArrayList<CommentItem>(array.size())
            for (element in array) {
                if (!element.isJsonObject) continue
                val obj = element.asJsonObject
                val userObj = obj.optObject("user")
                val username = userObj?.optString("username", "用户") ?: "用户"
                val avatar = userObj?.optString("avatar", "") ?: ""
                val content = obj.optString("content", "")
                val rawTime = obj.optString("createTime", "")
                val commentId = obj.optInt("id", 0)
                val commentUid = obj.optInt("userId", 0)
                result.add(
                    CommentItem(
                        commentId,
                        username,
                        avatar,
                        content,
                        formatFriendlyTime(rawTime, fallback = "刚刚"),
                        currentUid > 0 && commentUid == currentUid
                    )
                )
            }
            result
        }
    }

    suspend fun submitComment(postId: Int, content: String): Result<CommentItem> = withContext(ioDispatcher) {
        val userId = sessionProvider.getUserId()
        if (userId <= 0) {
            return@withContext Result.failure(IllegalStateException("请先登录后评论"))
        }
        runSuspendCatching {
            val response = apiService.createComment(
                CreateCommentRequest(postId = postId, userId = userId, content = content)
            )
            if (!response.isSuccessful) {
                throw IllegalStateException("评论发表失败(${response.code()})")
            }
            CommentItem(
                0,
                sessionProvider.getUsername().ifBlank { "我" },
                sessionProvider.getAvatarUrl(),
                content,
                "刚刚",
                true
            )
        }
    }

    suspend fun deleteComment(commentId: Int): Result<Unit> = withContext(ioDispatcher) {
        if (commentId <= 0) {
            return@withContext Result.success(Unit)
        }
        runSuspendCatching {
            val response = apiService.deleteComment(commentId)
            if (!response.isSuccessful) {
                throw IllegalStateException("评论删除失败(${response.code()})")
            }
        }
    }

    suspend fun deletePost(postId: Int): Result<Unit> = withContext(ioDispatcher) {
        runSuspendCatching {
            if (postId > 0 && !sessionProvider.getToken().isNullOrBlank()) {
                val response = apiService.deletePost(postId)
                if (!response.isSuccessful) {
                    throw IllegalStateException("删除帖子失败(${response.code()})")
                }
            }
            postDao.deleteById(postId)
        }
    }

    /** 仅更新本地点赞状态与缓存计数（当前后端暂未提供帖子点赞同步接口）。 */
    suspend fun toggleLike(postId: Int): Result<Boolean> = withContext(ioDispatcher) {
        runSuspendCatching {
            val current = postDao.findById(postId) ?: return@runSuspendCatching false
            val nextLiked = !current.liked
            val nextCount = (current.likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
            sessionProvider.setPostLiked(postId, nextLiked)
            postDao.updateLikeState(postId, nextLiked, nextCount)
            nextLiked
        }
    }

    /** 仅更新本地收藏状态与缓存计数（当前后端暂未提供社区收藏切换接口）。 */
    suspend fun toggleFavorite(postId: Int): Result<Boolean> = withContext(ioDispatcher) {
        val userId = sessionProvider.getUserId()
        if (userId <= 0) {
            return@withContext Result.failure(IllegalStateException("请先登录后再收藏"))
        }
        runSuspendCatching {
            val current = postDao.findById(postId) ?: return@runSuspendCatching false
            val nextFav = !current.favored
            val nextCount = (current.favCount + if (nextFav) 1 else -1).coerceAtLeast(0)
            postDao.updateFavState(postId, nextFav, nextCount)
            nextFav
        }
    }

    private suspend fun fetchCollectedPostIdsSafely(): Set<Int> {
        val uid = sessionProvider.getUserId()
        if (uid <= 0) return emptySet()
        return runSuspendCatching {
            val root = apiService.getUserCollects(uid)
            val arr = root.optArray("data") ?: return@runSuspendCatching emptySet()
            val ids = HashSet<Int>()
            for (el in arr) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                var pid = obj.optInt("postId", -1)
                if (pid <= 0) {
                    pid = obj.optObject("post")?.optInt("id", -1) ?: -1
                }
                if (pid > 0) ids.add(pid)
            }
            ids
        }.getOrDefault(emptySet())
    }

    private suspend fun seedFallbackIfEmpty() {
        if (postDao.count() > 0) return
        val now = System.currentTimeMillis()
        val samples = listOf(
            PostEntity(
                id = -1,
                authorId = 1,
                authorName = "张大爷",
                authorAvatar = null,
                title = "",
                content = "今天公园里的花开得真好，心情舒畅！拍了几张大家看看。",
                createTime = "",
                friendlyTime = "10分钟前",
                postTags = "今日晒花",
                locationTags = "社区花园",
                imagesCsv = null,
                audioUrl = null,
                likeCount = 12,
                favCount = 3,
                liked = false,
                favored = false,
                sortOrder = 0,
                updatedAt = now
            ),
            PostEntity(
                id = -2,
                authorId = 2,
                authorName = "李奶奶",
                authorAvatar = null,
                title = "",
                content = "小雨真是太贴心了，今天提醒我吃药，还给我讲了个笑话！",
                createTime = "",
                friendlyTime = "30分钟前",
                postTags = "和小雨的趣事",
                locationTags = "",
                imagesCsv = null,
                audioUrl = null,
                likeCount = 18,
                favCount = 5,
                liked = false,
                favored = false,
                sortOrder = 1,
                updatedAt = now
            ),
            PostEntity(
                id = -3,
                authorId = 3,
                authorName = "王叔叔",
                authorAvatar = null,
                title = "",
                content = "新学了一段京剧《空城计》，大伙儿给指点指点！",
                createTime = "",
                friendlyTime = "1小时前",
                postTags = "每日一歌",
                locationTags = "",
                imagesCsv = null,
                audioUrl = null,
                likeCount = 9,
                favCount = 2,
                liked = false,
                favored = false,
                sortOrder = 2,
                updatedAt = now
            ),
            PostEntity(
                id = -4,
                authorId = 4,
                authorName = "赵阿姨",
                authorAvatar = null,
                title = "",
                content = "孙子教我跳的广场舞，这首曲子真带劲！",
                createTime = "",
                friendlyTime = "2小时前",
                postTags = "每日一歌",
                locationTags = "",
                imagesCsv = null,
                audioUrl = null,
                likeCount = 15,
                favCount = 4,
                liked = false,
                favored = false,
                sortOrder = 3,
                updatedAt = now
            )
        )
        postDao.replaceFirstPage(samples)
    }

    private fun parsePostEntities(
        array: JsonArray?,
        baseOrder: Int,
        collectedIds: Set<Int>,
        likedIds: Set<Int>
    ): List<PostEntity> {
        if (array == null || array.size() == 0) return emptyList()
        val now = System.currentTimeMillis()
        val list = ArrayList<PostEntity>(array.size())
        for (index in 0 until array.size()) {
            val element = array.get(index)
            if (!element.isJsonObject) continue
            val p = element.asJsonObject
            val postId = p.optInt("id", 0)
            val author = p.optObject("author")
            val authorName = author?.optString(
                "realname",
                author.optString("username", "用户")
            )?.ifBlank { "用户" } ?: "用户"
            val authorId = author?.optInt("id", author.optInt("userId", p.optInt("authorId", 0)))
                ?: p.optInt("authorId", 0)
            val authorAvatar = author?.optString("avatar", "")?.takeIf { it.isNotBlank() && it != "null" }

            val rawTime = p.optString("createTime", "")
            val rawAudio = p.optString("audioUrl", "").trim()
            val audioUrl = rawAudio.takeIf { it.isNotEmpty() && it != "null" }
            val rawImages = p.optString("images", "").trim()
            val imagesCsv = rawImages.takeIf { it.isNotEmpty() && it != "null" }

            val isLiked = likedIds.contains(postId)
            val rawLikeCount = p.optInt("likeCount", 0)
            val resolvedLikeCount = if (isLiked && rawLikeCount <= 0) 1 else rawLikeCount

            list.add(
                PostEntity(
                    id = if (postId != 0) postId else -(baseOrder + index + 100),
                    authorId = authorId,
                    authorName = authorName,
                    authorAvatar = normalizeMediaUrl(authorAvatar),
                    title = p.optString("title", ""),
                    content = p.optString("content", ""),
                    createTime = rawTime,
                    friendlyTime = formatFriendlyTime(rawTime, fallback = "刚刚"),
                    postTags = p.optString("postTags", ""),
                    locationTags = p.optString("locationTags", ""),
                    imagesCsv = imagesCsv,
                    audioUrl = normalizeMediaUrl(audioUrl),
                    likeCount = resolvedLikeCount,
                    favCount = p.optInt("favCount", 0),
                    liked = isLiked,
                    favored = collectedIds.contains(postId),
                    sortOrder = baseOrder + index,
                    updatedAt = now
                )
            )
        }
        return list
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 15
        private const val SAMPLE_POST_COUNT = 4

        fun normalizeMediaUrl(rawUrl: String?): String? {
            val cleaned = rawUrl?.trim()
                ?.replace("\\/", "/")
                ?.removeSurrounding("\"")
                ?.trim()
                .orEmpty()
            if (cleaned.isEmpty() || cleaned == "null") return null
            if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
                return cleaned
            }
            val base = ApiConfig.BASE_URL.trimEnd('/')
            val path = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
            return "$base$path"
        }

        fun parseImageUrls(imagesCsv: String?): List<String> {
            if (imagesCsv.isNullOrBlank() || imagesCsv == "null") return emptyList()
            return imagesCsv.split(",")
                .mapNotNull { normalizeMediaUrl(it) }
        }

        fun formatFriendlyTime(rawTime: String?, fallback: String = "未知时间"): String {
            if (rawTime.isNullOrBlank()) return fallback
            return runCatching {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
                val date = parser.parse(rawTime) ?: return@runCatching rawTime
                val diffMs = (System.currentTimeMillis() - date.time).coerceAtLeast(0L)
                val minutes = diffMs / 60_000L
                val hours = minutes / 60L
                val days = hours / 24L
                when {
                    minutes < 1 -> "刚刚"
                    minutes < 60 -> "${minutes}分钟前"
                    hours < 24 -> "${hours}小时前"
                    days < 30 -> "${days}天前"
                    else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
                }
            }.getOrDefault(rawTime)
        }
    }
}

private inline fun <T> runSuspendCatching(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

private fun JsonObject.optString(key: String, defaultVal: String = ""): String {
    val el: JsonElement = this.get(key) ?: return defaultVal
    if (el.isJsonNull || !el.isJsonPrimitive) return defaultVal
    return runCatching { el.asString }.getOrDefault(defaultVal)
}

private fun JsonObject.optInt(key: String, defaultVal: Int = 0): Int {
    val el: JsonElement = this.get(key) ?: return defaultVal
    if (el.isJsonNull || !el.isJsonPrimitive) return defaultVal
    return runCatching { el.asInt }.getOrDefault(defaultVal)
}

private fun JsonObject.optBoolean(key: String, defaultVal: Boolean = false): Boolean {
    val el: JsonElement = this.get(key) ?: return defaultVal
    if (el.isJsonNull || !el.isJsonPrimitive) return defaultVal
    return runCatching { el.asBoolean }.getOrDefault(defaultVal)
}

private fun JsonObject.optObject(key: String): JsonObject? {
    val el: JsonElement = this.get(key) ?: return null
    return if (el.isJsonObject) el.asJsonObject else null
}

private fun JsonObject.optArray(key: String): JsonArray? {
    val el: JsonElement = this.get(key) ?: return null
    return if (el.isJsonArray) el.asJsonArray else null
}
