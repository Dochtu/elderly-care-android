package com.virhuman.testsdk.community.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 社区帖子 Room DAO：
 * 以 Flow 持续订阅本地缓存作为单一可信数据源（SSOT），支撑社区页离线秒开。
 */
@Dao
interface PostDao {

    @Query("SELECT * FROM community_posts ORDER BY sortOrder ASC, id DESC")
    fun observeAllPosts(): Flow<List<PostEntity>>

    @Query("SELECT COUNT(*) FROM community_posts")
    suspend fun count(): Int

    @Query("SELECT * FROM community_posts WHERE id = :postId LIMIT 1")
    suspend fun findById(postId: Int): PostEntity?

    @Query(
        """
        SELECT * FROM community_posts
        WHERE content LIKE '%' || :keyword || '%'
           OR title LIKE '%' || :keyword || '%'
           OR postTags LIKE '%' || :keyword || '%'
           OR authorName LIKE '%' || :keyword || '%'
        ORDER BY sortOrder ASC, id DESC
        """
    )
    suspend fun searchCachedPosts(keyword: String): List<PostEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPosts(posts: List<PostEntity>)

    @Query("DELETE FROM community_posts")
    suspend fun clearAll()

    @Query("DELETE FROM community_posts WHERE id = :postId")
    suspend fun deleteById(postId: Int)

    @Query("UPDATE community_posts SET liked = :liked, likeCount = :likeCount WHERE id = :postId")
    suspend fun updateLikeState(postId: Int, liked: Boolean, likeCount: Int)

    @Query("UPDATE community_posts SET favored = :favored, favCount = :favCount WHERE id = :postId")
    suspend fun updateFavState(postId: Int, favored: Boolean, favCount: Int)

    @Transaction
    suspend fun replaceFirstPage(posts: List<PostEntity>) {
        clearAll()
        if (posts.isNotEmpty()) {
            upsertPosts(posts)
        }
    }
}
