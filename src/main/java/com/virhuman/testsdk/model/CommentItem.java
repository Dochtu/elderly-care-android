package com.virhuman.testsdk.model;

public class CommentItem {
    private int id;
    private String authorName;
    private String authorAvatar;
    private String content;
    private String createTime;
    private boolean owner;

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
}