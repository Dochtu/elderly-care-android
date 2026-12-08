package com.virhuman.testsdk.model;

import android.os.Build;

import com.virhuman.testsdk.model.CommentItem;

import java.util.ArrayList;
import java.util.List;

public class PostItem {
    private int id;
    private int authorId;
    private String authorName;
    private String authorAvatar;
    private String content;
    private List<String> images; // 图片URL列表
    private String audioUrl; // 音频URL
    private String audioDuration; // 音频时长
    private String createTime;
    private String postTags; // 话题标签
    private String locationTags; // 位置标签
    private int likeCount;
    private int commentCount;
    private int favoriteCount;
    private boolean isLiked;
    private boolean isFavorited;
    private List<CommentItem> comments; // 评论列表（本地缓存）

    public PostItem() {
        this.comments = new ArrayList<>();
    }

    // 辅助字段，用于UI布局判断
    public boolean hasImages() {
        return images != null && !images.isEmpty();
    }

    public boolean hasAudio() {
        return audioUrl != null && !audioUrl.trim().isEmpty();
    }

    public boolean hasOnlyTextAndAudio() {
        return !hasImages() && hasAudio() && content != null && !content.trim().isEmpty();
    }

    public boolean hasOnlyText() {
        return !hasImages() && !hasAudio() && content != null && !content.trim().isEmpty();
    }

    // Getters and Setters
    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getAuthorId() {
        return authorId;
    }

    public void setAuthorId(int authorId) {
        this.authorId = authorId;
    }

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public String getAuthorAvatar() {
        return authorAvatar;
    }

    public void setAuthorAvatar(String authorAvatar) {
        this.authorAvatar = authorAvatar;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public List<String> getImages() {
        return images;
    }

    public void setImages(List<String> images) {
        this.images = images;
    }

    public String getAudioUrl() {
        return audioUrl;
    }

    public void setAudioUrl(String audioUrl) {
        this.audioUrl = audioUrl;
    }

    public String getAudioDuration() {
        return audioDuration;
    }

    public void setAudioDuration(String audioDuration) {
        this.audioDuration = audioDuration;
    }

    public String getCreateTime() {
        return createTime;
    }

    public void setCreateTime(String createTime) {
        this.createTime = createTime;
    }

    public String getPostTags() {
        return postTags;
    }

    public void setPostTags(String postTags) {
        this.postTags = postTags;
    }

    public String getLocationTags() {
        return locationTags;
    }

    public void setLocationTags(String locationTags) {
        this.locationTags = locationTags;
    }

    public int getLikeCount() {
        return likeCount;
    }

    public void setLikeCount(int likeCount) {
        this.likeCount = likeCount;
    }

    public int getCommentCount() {
        if (comments != null) {
            return comments.size();
        }
        return commentCount;
    }

    public void setCommentCount(int commentCount) {
        this.commentCount = commentCount;
    }

    public int getFavoriteCount() {
        return favoriteCount;
    }

    public void setFavoriteCount(int favoriteCount) {
        this.favoriteCount = favoriteCount;
    }

    public boolean isLiked() {
        return isLiked;
    }

    public void setLiked(boolean liked) {
        isLiked = liked;
    }

    public boolean isFavorited() {
        return isFavorited;
    }

    public void setFavorited(boolean favorited) {
        isFavorited = favorited;
    }

    public List<CommentItem> getComments() {
        return comments;
    }

    public void setComments(List<CommentItem> comments) {
        this.comments = comments;
    }

    public void addComment(CommentItem comment) {
        if (comments == null) {
            comments = new ArrayList<>();
        }
        comments.add(0, comment);
        this.commentCount = comments.size();
    }

    public boolean removeComment(int commentId) {
        if (comments == null) return false;
        boolean removed = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            removed = comments.removeIf(c -> c.getId() == commentId);
        }
        if (removed) {
            this.commentCount = comments.size();
        }
        return removed;
    }
}





