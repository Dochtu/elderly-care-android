package com.virhuman.testsdk.community.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 社区帖子本地缓存表（Room SSOT 单一数据源实体）。
 */
@Entity(tableName = "community_posts")
data class PostEntity(
    @PrimaryKey
    val id: Int,
    val authorId: Int,
    val authorName: String,
    val authorAvatar: String?,
    val fallbackAvatarRes: Int,
    val title: String,
    val content: String,
    val createTime: String,
    val friendlyTime: String,
    val postTags: String,
    val locationTags: String,
    val imagesCsv: String?,
    val audioUrl: String?,
    val likeCount: Int,
    val favCount: Int,
    val liked: Boolean,
    val favored: Boolean,
    val sortOrder: Int,
    val updatedAt: Long
)
