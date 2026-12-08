package com.virhuman.testsdk.adapter;

import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.virhuman.testsdk.R;
import com.virhuman.testsdk.model.NewsItem;

import java.util.List;

public class NewsAdapter extends RecyclerView.Adapter<NewsAdapter.NewsViewHolder> {

    private final List<NewsItem> newsList;
    private OnItemClickListener onItemClickListener;
    private OnFavoriteClickListener onFavoriteClickListener;
    private OnAudioSeekListener onAudioSeekListener;
    private OnOpenClickListener onOpenClickListener;

    // playing state cached in adapter to allow onBind to restore UI
    private int playingPosition = -1;
    private int playingCurrentMs = 0;
    private int playingTotalMs = 0;
    private boolean playingIsPlaying = false;

    public NewsAdapter(List<NewsItem> newsList) {
        this.newsList = newsList;
    }

    @NonNull
    @Override
    public NewsViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_news, parent, false);
        return new NewsViewHolder(view);
    }

    // 1. 在 NewsAdapter 类内部定义一个评论点击回调接口
    public interface OnCommentClickListener {
        void onCommentClick(NewsItem item, int position);
    }

    // 2. 在 NewsAdapter 类中定义一个成员变量
    private OnCommentClickListener onCommentClickListener;

    // 3. 暴露设置监听器的方法
    public void setOnCommentClickListener(OnCommentClickListener listener) {
        this.onCommentClickListener = listener;
    }

    @Override
    @SuppressWarnings("RecyclerView")
    public void onBindViewHolder(@NonNull NewsViewHolder holder, int position) {
        if (position < 0 || position >= newsList.size())
            return;

        NewsItem item = newsList.get(position);

        // 绑定新闻基础文本数据
        holder.tvTitle.setText(item.getTitle());
        holder.tvSummary.setText(item.getSummary());
        holder.tvCategory.setText(item.getCategory());
        holder.tvTime.setText(item.getPublishTime());

        // ==========================================
        // 🌟 核心：在此绑定作者/评论昵称与头像并进行日志排查
        // ==========================================

        // 1. 绑定昵称（如果方法名不同，请根据 NewsItem 里的实际名称修改，如 item.getAuthorName()）
        if (holder.tvAuthorName != null) {
            holder.tvAuthorName.setText(item.getAuthorName());
        }

        // 2. 使用带有错误监听监听器的 Glide 加载头像
        if (holder.ivAvatar != null) {
            String avatarUrl = item.getAuthorAvatar(); // 获取头像URL

            Log.d("AvatarDebug", "位置 " + position + " 开始加载头像，URL = " + avatarUrl);

            Glide.with(holder.itemView.getContext())
                    .load(avatarUrl)
                    .placeholder(R.drawable.bg_drama_cover) // 默认占位图
                    .error(R.drawable.bg_drama_cover)       // 失败占位图
                    .centerCrop()
                    .listener(new RequestListener<Drawable>() {
                        @Override
                        public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Drawable> target, boolean isFirstResource) {
                            // 🔍 一旦头像加载失败，此处会在 Logcat 中输出红色的具体死因
                            Log.e("AvatarError", "位置 " + position + " 头像加载失败！当前地址: " + avatarUrl, e);
                            return false; // 返回 false 让 Glide 能够正常把 error 占位图渲染出来
                        }

                        @Override
                        public boolean onResourceReady(Drawable resource, Object model, Target<Drawable> target, DataSource dataSource, boolean isFirstResource) {
                            return false;
                        }
                    })
                    .into(holder.ivAvatar);
        }
        // ==========================================

        // 加载封面图片，如果没有图片则使用彩色方块背景
        String coverUrl = item.getCoverUrl();
        if (coverUrl != null && !coverUrl.trim().isEmpty()) {
            Glide.with(holder.itemView.getContext())
                    .load(coverUrl)
                    .placeholder(R.drawable.bg_drama_cover)
                    .error(R.drawable.bg_drama_cover)
                    .centerCrop()
                    .into(holder.ivNewsCover);
        } else {
            holder.ivNewsCover.setImageResource(item.getBgColorResId());
        }

        // 根据收藏状态切换红心图标
        if (item.isFavorite()) {
            holder.btnLike.setImageResource(R.drawable.ic_heart);
        } else {
            holder.btnLike.setImageResource(R.drawable.ic_heart_outline);
        }

        // 触发设置好的评论按钮点击事件
        View btnComment = holder.itemView.findViewById(R.id.btn_comment); // 假设你的评论按钮 ID 叫这个
        if (btnComment != null) {
            btnComment.setOnClickListener(v -> {
                if (onCommentClickListener != null) {
                    onCommentClickListener.onCommentClick(item, position);
                }
            });
        }

        // Card click opens detail by default
        holder.itemView.setOnClickListener(v -> {
            if (onOpenClickListener != null) {
                int adapterPos = holder.getAdapterPosition();
                onOpenClickListener.onOpen(item, adapterPos);
                return;
            }
            if (onItemClickListener != null) {
                int adapterPos = holder.getAdapterPosition();
                onItemClickListener.onItemClick(item, adapterPos);
            }
        });

        // if play button exists in layout, forward click to item click (play)
        ImageButton playBtn = holder.itemView.findViewById(R.id.btn_audio_play);
        if (playBtn != null) {
            playBtn.setOnClickListener(v -> {
                if (onItemClickListener != null) {
                    int adapterPos = holder.getAdapterPosition();
                    onItemClickListener.onItemClick(item, adapterPos);
                }
            });
        }

        holder.btnLike.setOnClickListener(v -> {
            if (onFavoriteClickListener != null) {
                int adapterPos = holder.getAdapterPosition();
                if (adapterPos != RecyclerView.NO_POSITION) {
                    onFavoriteClickListener.onFavoriteClick(item, adapterPos);
                }
            }
        });

        // Audio UI bind: show audio bar only if item has audioUrl
        String audioUrl = item.getAudioUrl();
        if (holder.layoutAudioBar != null) {
            if (audioUrl != null && !audioUrl.trim().isEmpty()) {
                holder.layoutAudioBar.setVisibility(View.VISIBLE);
                try {
                    holder.seekAudio.setMax(0);
                    holder.seekAudio.setProgress(0);
                    holder.tvAudioDuration.setText("--:--");
                } catch (Exception ignored) {
                }

                if (holder.seekAudio != null) {
                    holder.seekAudio.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                            if (fromUser && onAudioSeekListener != null) {
                                int adapterPos = holder.getAdapterPosition();
                                if (adapterPos != RecyclerView.NO_POSITION) {
                                    onAudioSeekListener.onAudioSeek(adapterPos, progress);
                                }
                            }
                        }

                        @Override
                        public void onStartTrackingTouch(android.widget.SeekBar seekBar) {}

                        @Override
                        public void onStopTrackingTouch(android.widget.SeekBar seekBar) {}
                    });
                }

                if (holder.tvAudioDuration != null) {
                    holder.tvAudioDuration.setText("--:--");
                }
            } else {
                holder.layoutAudioBar.setVisibility(View.GONE);
            }
        }

        // restore playing UI if this item is currently playing
        if (position == playingPosition && holder.layoutAudioBar != null
                && holder.layoutAudioBar.getVisibility() == View.VISIBLE) {
            try {
                holder.updateAudioProgress(playingCurrentMs, playingTotalMs, playingIsPlaying);
            } catch (Exception ignored) {
            }
        } else {
            try {
                if (holder.layoutAudioBar != null && holder.layoutAudioBar.getVisibility() == View.VISIBLE
                        && holder.btnAudioPlay != null) {
                    holder.btnAudioPlay.setImageResource(R.drawable.ic_play);
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public int getItemCount() {
        return newsList == null ? 0 : newsList.size();
    }

    public static class NewsViewHolder extends RecyclerView.ViewHolder {
        ImageView ivNewsCover;
        TextView tvTitle;
        TextView tvSummary;
        TextView tvCategory;
        TextView tvTime;
        ImageButton btnLike;
        ImageButton btnAudioPlay;
        android.widget.SeekBar seekAudio;
        TextView tvAudioDuration;
        android.view.View layoutAudioBar;

        // 🌟 声明头像和作者名称组件
        ImageView ivAvatar;
        TextView tvAuthorName;

        NewsViewHolder(@NonNull View itemView) {
            super(itemView);
            ivNewsCover = itemView.findViewById(R.id.iv_news_cover);
            tvTitle = itemView.findViewById(R.id.tv_news_title);
            tvSummary = itemView.findViewById(R.id.tv_news_summary);
            tvCategory = itemView.findViewById(R.id.tv_news_category);
            tvTime = itemView.findViewById(R.id.tv_news_time);
            btnLike = itemView.findViewById(R.id.btn_news_like);
            btnAudioPlay = itemView.findViewById(R.id.btn_audio_play);
            seekAudio = itemView.findViewById(R.id.seek_audio);
            tvAudioDuration = itemView.findViewById(R.id.tv_audio_duration);
            layoutAudioBar = itemView.findViewById(R.id.layout_audio_bar);

            // 🌟 通过 findViewById 映射布局里的具体控件
            // 如果你的 item_news.xml 里的 ID 叫别的名字，请把下面的 R.id.xxx 替换成对应的 ID
            ivAvatar = itemView.findViewById(R.id.iv_avatar);
            tvAuthorName = itemView.findViewById(R.id.tv_author_name);
        }

        public void updateAudioProgress(int currentMs, int totalMs, boolean isPlaying) {
            try {
                if (seekAudio != null && totalMs > 0) {
                    seekAudio.setMax(totalMs);
                    seekAudio.setProgress(currentMs);
                }
                if (tvAudioDuration != null) {
                    int s = currentMs / 1000;
                    String durText = String.format("%02d:%02d", s / 60, s % 60);
                    tvAudioDuration.setText(durText);
                }
                if (btnAudioPlay != null) {
                    btnAudioPlay.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
                }
            } catch (Exception ignored) {
            }
        }
    }

    public interface OnItemClickListener {
        void onItemClick(NewsItem item, int position);
    }

    public interface OnOpenClickListener {
        void onOpen(NewsItem item, int position);
    }

    public interface OnFavoriteClickListener {
        void onFavoriteClick(NewsItem item, int position);
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.onItemClickListener = listener;
    }

    public void setOnFavoriteClickListener(OnFavoriteClickListener listener) {
        this.onFavoriteClickListener = listener;
    }

    public void setOnOpenClickListener(OnOpenClickListener listener) {
        this.onOpenClickListener = listener;
    }

    public interface OnAudioSeekListener {
        void onAudioSeek(int position, int ms);
    }

    public void setOnAudioSeekListener(OnAudioSeekListener listener) {
        this.onAudioSeekListener = listener;
    }

    public void setPlayingPosition(int newPlayingPosition, int currentMs, int totalMs, boolean isPlaying) {
        int old = this.playingPosition;
        this.playingPosition = newPlayingPosition;
        this.playingCurrentMs = currentMs;
        this.playingTotalMs = totalMs;
        this.playingIsPlaying = isPlaying;
        try {
            if (old != -1) notifyItemChanged(old);
        } catch (Exception ignored) {}
        try {
            if (newPlayingPosition != -1) notifyItemChanged(newPlayingPosition);
        } catch (Exception ignored) {}
    }
}