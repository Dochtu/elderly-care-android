package com.virhuman.testsdk.community.di

import android.content.Context
import com.virhuman.testsdk.community.data.CommunitySessionProvider
import com.virhuman.testsdk.community.data.local.CareDatabase
import com.virhuman.testsdk.community.data.local.PostDao
import com.virhuman.testsdk.community.data.remote.CommunityApiService
import com.virhuman.testsdk.net.ApiClient
import com.virhuman.testsdk.utils.AuthStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/**
 * 基于 ApplicationContext 的会话提供者实现，避免持有 Activity 引用。
 */
@Singleton
class AndroidCommunitySessionProvider @Inject constructor(
    @ApplicationContext context: Context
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
 * 社区模块 Hilt 依赖注入模块：
 * 复用 ApiClient 统一 OkHttp/Retrofit 实例，集中提供 Room DAO、会话与调度器绑定。
 */
@Module
@InstallIn(SingletonComponent::class)
object CommunityModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = ApiClient.get()

    @Provides
    @Singleton
    fun provideRetrofit(): Retrofit = ApiClient.getRetrofit()

    @Provides
    @Singleton
    fun provideCommunityApiService(retrofit: Retrofit): CommunityApiService =
        retrofit.create(CommunityApiService::class.java)

    @Provides
    @Singleton
    fun provideCareDatabase(@ApplicationContext context: Context): CareDatabase =
        CareDatabase.getInstance(context)

    @Provides
    fun providePostDao(database: CareDatabase): PostDao = database.postDao()

    @Provides
    @Singleton
    fun provideCommunitySessionProvider(
        impl: AndroidCommunitySessionProvider
    ): CommunitySessionProvider = impl

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
