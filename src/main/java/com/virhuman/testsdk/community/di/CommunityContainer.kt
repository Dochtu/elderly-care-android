package com.virhuman.testsdk.community.di

import android.content.Context
import com.virhuman.testsdk.community.data.CommunityRepository
import com.virhuman.testsdk.community.data.CommunitySessionProvider
import com.virhuman.testsdk.community.data.local.CareDatabase
import com.virhuman.testsdk.community.data.remote.CommunityApiService
import com.virhuman.testsdk.community.ui.CommunityViewModelFactory
import com.virhuman.testsdk.net.ApiClient
import com.virhuman.testsdk.utils.AuthStore

/**
 * 基于 ApplicationContext 的会话提供者实现，避免持有 Activity 引用。
 */
class AndroidCommunitySessionProvider(
    context: Context
) : CommunitySessionProvider {

    private val appContext: Context = context.applicationContext

    override fun getToken(): String? = AuthStore.getToken(appContext)

    override fun getUserId(): Int = AuthStore.getUserId(appContext)

    override fun getUsername(): String = AuthStore.getUsername(appContext).orEmpty()

    override fun getAvatarUrl(): String = AuthStore.getAvatar(appContext)

    override fun getLikedPostIds(): Set<Int> {
        val sp = appContext.getSharedPreferences(PREFS_POSTS, Context.MODE_PRIVATE)
        val raw = sp.getStringSet(KEY_LIKED_POSTS, emptySet()).orEmpty()
        return raw.mapNotNull { it.toIntOrNull() }.toSet()
    }

    override fun setPostLiked(postId: Int, liked: Boolean) {
        val sp = appContext.getSharedPreferences(PREFS_POSTS, Context.MODE_PRIVATE)
        val updated = HashSet(sp.getStringSet(KEY_LIKED_POSTS, emptySet()).orEmpty())
        if (liked) {
            updated.add(postId.toString())
        } else {
            updated.remove(postId.toString())
        }
        sp.edit().putStringSet(KEY_LIKED_POSTS, updated).apply()
    }

    companion object {
        private const val PREFS_POSTS = "posts_prefs"
        private const val KEY_LIKED_POSTS = "liked_posts"
    }
}

/**
 * 社区模块轻量级构造函数依赖注入容器。
 */
object CommunityContainer {

    @Volatile
    private var repositoryInstance: CommunityRepository? = null

    fun provideRepository(context: Context): CommunityRepository {
        return repositoryInstance ?: synchronized(this) {
            repositoryInstance ?: CommunityRepository(
                apiService = ApiClient.createService(CommunityApiService::class.java),
                postDao = CareDatabase.getInstance(context).postDao(),
                sessionProvider = AndroidCommunitySessionProvider(context)
            ).also { repositoryInstance = it }
        }
    }

    fun provideViewModelFactory(context: Context): CommunityViewModelFactory {
        val appContext = context.applicationContext
        val sessionProvider = AndroidCommunitySessionProvider(appContext)
        return CommunityViewModelFactory(
            repository = provideRepository(appContext),
            currentUserIdProvider = { sessionProvider.getUserId() }
        )
    }
}
