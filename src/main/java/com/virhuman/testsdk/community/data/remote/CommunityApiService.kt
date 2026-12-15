package com.virhuman.testsdk.community.data.remote

import com.google.gson.JsonObject
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 社区模块 Retrofit 接口声明：
 * 采用 Kotlin 协程挂起函数（suspend），由 OkHttp AuthInterceptor 自动注入 Bearer 鉴权头。
 */
interface CommunityApiService {

    @GET("post/page")
    suspend fun getPostsPage(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int
    ): JsonObject

    @GET("post/search")
    suspend fun searchPosts(
        @Query("keyword") keyword: String
    ): JsonObject

    @GET("collects/user/{userId}")
    suspend fun getUserCollects(
        @Path("userId") userId: Int
    ): JsonObject

    @GET("comments/post/{postId}")
    suspend fun getCommentsByPost(
        @Path("postId") postId: Int
    ): JsonObject

    @POST("comments")
    suspend fun createComment(
        @Body body: CreateCommentRequest
    ): Response<ResponseBody>

    @DELETE("comments/{commentId}")
    suspend fun deleteComment(
        @Path("commentId") commentId: Int
    ): Response<ResponseBody>

    @DELETE("posts/{postId}")
    suspend fun deletePost(
        @Path("postId") postId: Int
    ): Response<ResponseBody>
}
