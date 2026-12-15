package com.virhuman.testsdk.community.data.remote

import com.google.gson.annotations.SerializedName

data class CreateCommentRequest(
    @SerializedName("postId") val postId: Int,
    @SerializedName("userId") val userId: Int,
    @SerializedName("content") val content: String
)

data class PageFetchResult(
    val fetchedCount: Int,
    val currentPage: Int,
    val hasMore: Boolean,
    val fromFallbackSeed: Boolean = false
)
