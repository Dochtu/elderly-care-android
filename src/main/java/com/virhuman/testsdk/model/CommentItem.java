package com.virhuman.testsdk.model;

import java.util.Objects;

public class CommentItem {
    private final int id;
    private final String authorName;
    private final String authorAvatar;
    private final String content;
    private final String createTime;
    private final boolean owner;

    public CommentItem(int id, String authorName, String authorAvatar, String content, String createTime,
            boolean owner) {
        this.id = id;
        this.authorName = authorName;
        this.authorAvatar = authorAvatar;
        this.content = content;
        this.createTime = createTime;
        this.owner = owner;
    }

    public int getId() {
        return id;
    }

    public String getAuthorName() {
        return authorName;
    }

    public String getAuthorAvatar() {
        return authorAvatar;
    }

    public String getContent() {
        return content;
    }

    public String getCreateTime() {
        return createTime;
    }

    public boolean isOwner() {
        return owner;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CommentItem)) return false;
        CommentItem that = (CommentItem) o;
        return id == that.id
                && owner == that.owner
                && Objects.equals(authorName, that.authorName)
                && Objects.equals(authorAvatar, that.authorAvatar)
                && Objects.equals(content, that.content)
                && Objects.equals(createTime, that.createTime);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, authorName, authorAvatar, content, createTime, owner);
    }
}
