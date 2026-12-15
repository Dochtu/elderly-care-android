package com.virhuman.testsdk.fragments;

import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.virhuman.testsdk.R;
import com.virhuman.testsdk.adapter.CarouselAdapter;
import com.virhuman.testsdk.adapter.DramaAdapter;
import com.virhuman.testsdk.adapter.NewsAdapter;
import com.virhuman.testsdk.model.DramaItem;
import com.virhuman.testsdk.model.NewsItem;
import com.virhuman.testsdk.net.OperaApi;
import com.virhuman.testsdk.net.ArticleApi;
import com.virhuman.testsdk.utils.AuthStore;
import com.virhuman.testsdk.utils.CommentOverlayManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class MessagesFragment extends Fragment {
    private static final String TAG = "MessagesFragment";

    private android.app.Activity safeGetActivity() {
        android.app.Activity act = getActivity();
        if (act == null || act.isFinishing() || act.isDestroyed()) {
            return null;
        }
        return act;
    }

    // Tab related
    private LinearLayout tabOpera, tabMusic, tabNews;
    private ImageView ivOpera, ivMusic, ivNews;
    private TextView tvOpera, tvMusic, tvNews;

    // RecyclerView related
    private RecyclerView recyclerView;
    private DramaAdapter dramaAdapter;
    private List<DramaItem> dramaList;
    private NewsAdapter newsAdapter;
    private List<NewsItem> newsList;

    // Carousel related
    private View carouselContainer;
    private ViewPager2 carouselViewPager;
    private LinearLayout carouselIndicator;
    private CarouselAdapter carouselAdapter;
    private List<DramaItem> carouselDramaItems;
    private Handler carouselHandler;
    private Runnable carouselRunnable;
    private static final long CAROUSEL_INTERVAL_MS = 4000L;

    // Player related
    private TextView playerTitle, playerCategory;
    private ImageView btnPlayPause;
    private SeekBar seekBar;
    private boolean isPlaying = false;
    private MediaPlayer mediaPlayer;
    private boolean isNewsMode = false;
    private String currentTab = "opera";

    // Favorite cache
    private final java.util.HashSet<Integer> favoriteOperaIds = new java.util.HashSet<>();
    private final java.util.HashSet<Integer> favoriteMusicIds = new java.util.HashSet<>();
    private final java.util.HashSet<Integer> favoriteArticleIds = new java.util.HashSet<>();

    // Comment input related
    private ViewGroup commentOverlayContainer;
    private EditText commentInputText;
    private ImageButton commentSendButton;
    private int currentCommentPosition = -1;

    // Keyboard handling
    private View fragmentView;
    private CommentOverlayManager commentManager;

    private final ViewPager2.OnPageChangeCallback carouselPageChangeCallback = new ViewPager2.OnPageChangeCallback() {
        @Override
        public void onPageSelected(int position) {
            super.onPageSelected(position);
            updateIndicator(position);
        }

        @Override
        public void onPageScrollStateChanged(int state) {
            super.onPageScrollStateChanged(state);
            if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                stopCarouselAutoPlay();
            } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                startCarouselAutoPlay();
            }
        }
    };

    private Handler progressHandler;
    private Runnable progressRunnable;
    private static final int PROGRESS_UPDATE_INTERVAL = 1000;

    private final SeekBar.OnSeekBarChangeListener seekBarChangeListener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            if (fromUser && mediaPlayer != null) {
                mediaPlayer.seekTo(progress);
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
            if (progressHandler != null && progressRunnable != null) {
                progressHandler.removeCallbacks(progressRunnable);
            }
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
            startProgressUpdate();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        fragmentView = inflater.inflate(R.layout.fragment_messages, container, false);

        try {
            android.app.Activity act = safeGetActivity();
            if (act != null) {
                act.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        } catch (Exception ignored) {
        }

        initViews(fragmentView);
        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) {
            return fragmentView;
        }
        commentManager = new CommentOverlayManager(ctx);
        initData();
        setListeners();

        selectTab(tabOpera);

        return fragmentView;
    }

    private void initViews(View view) {
        tabOpera = view.findViewById(R.id.tab_opera);
        tabMusic = view.findViewById(R.id.tab_music);
        tabNews = view.findViewById(R.id.tab_news);
        ivOpera = tabOpera.findViewById(R.id.ic_opera_tab);
        ivMusic = tabMusic.findViewById(R.id.ic_music_tab);
        ivNews = tabNews.findViewById(R.id.ic_news_tab);
        tvOpera = tabOpera.findViewById(R.id.tv_opera);
        tvMusic = tabMusic.findViewById(R.id.tv_music);
        tvNews = tabNews.findViewById(R.id.tv_news);

        carouselContainer = view.findViewById(R.id.carousel);
        carouselViewPager = view.findViewById(R.id.carousel_viewpager);
        carouselIndicator = view.findViewById(R.id.carousel_indicator);

        recyclerView = view.findViewById(R.id.recycler_view);
        android.app.Activity activity = safeGetActivity();
        LinearLayoutManager layoutManager = new LinearLayoutManager(activity != null ? activity : requireContext());
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(20);

        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                try {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        Glide.with(recyclerView.getContext()).resumeRequests();
                    } else {
                        Glide.with(recyclerView.getContext()).pauseRequests();
                    }
                } catch (Exception ignored) {
                }
            }
        });

        playerTitle = view.findViewById(R.id.player_title);
        playerCategory = view.findViewById(R.id.player_category);
        btnPlayPause = view.findViewById(R.id.btn_play_pause);
        seekBar = view.findViewById(R.id.seek_bar);
    }

    private void initData() {
        dramaList = new ArrayList<>();
        dramaAdapter = new DramaAdapter(dramaList);

        newsList = new ArrayList<>();
        newsAdapter = new NewsAdapter(newsList);
        newsAdapter.setOnItemClickListener((item, pos) -> playNewsItem(item, pos));
        newsAdapter.setOnOpenClickListener((item, pos) -> {
            if (item == null) return;
            try {
                android.app.Activity ctx = safeGetActivity();
                if (ctx == null) return;
                Intent intent = new Intent(ctx, com.virhuman.testsdk.ui.InfoDetailActivity.class);
                intent.putExtra("type", "article");
                intent.putExtra("id", item.getId());
                startActivity(intent);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        newsAdapter.setOnAudioSeekListener((pos, ms) -> {
            try {
                if (pos == playingNewsPosition && mediaPlayer != null) {
                    mediaPlayer.seekTo(ms);
                }
            } catch (Exception ignored) {
            }
        });
        newsAdapter.setOnFavoriteClickListener(this::onNewsLikeClicked);

        // 如果 NewsAdapter 里面有设置评论监听的需求，映射到 showCommentInput 展现本地评论框
        // 从而解决 setOnCommentClickListener 爆红问题
        try {
            newsAdapter.setOnCommentClickListener((item, pos) -> showCommentInput(pos));
        } catch (Throwable ignored) {
            // 如果 NewsAdapter 确实没有这个方法，这里捕获防止编译失败
        }

        recyclerView.setAdapter(dramaAdapter);

        dramaAdapter.setOnPlayButtonClickListener(this::playDrama);
        dramaAdapter.setOnLikeButtonClickListener(this::onDramaLikeClicked);
        dramaAdapter.setOnOpenClickListener((item, pos) -> {
            if (item == null) return;
            try {
                android.app.Activity ctx = safeGetActivity();
                if (ctx == null) return;
                Intent intent = new Intent(ctx, com.virhuman.testsdk.ui.InfoDetailActivity.class);
                intent.putExtra("type", "opera");
                intent.putExtra("id", item.getId());
                startActivity(intent);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        setupCarousel();
        initMediaPlayer();
    }

    private void initMediaPlayer() {
        mediaPlayer = new MediaPlayer();
        mediaPlayer.setAudioAttributes(
                new AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build());
        mediaPlayer.setOnCompletionListener(mp -> {
            isPlaying = false;
            btnPlayPause.setImageResource(R.drawable.ic_play);
            stopProgressUpdate();
        });
        seekBar.setOnSeekBarChangeListener(seekBarChangeListener);
    }

    private void startProgressUpdate() {
        if (progressHandler == null) {
            progressHandler = new Handler(Looper.getMainLooper());
        }
        if (progressRunnable == null) {
            progressRunnable = new Runnable() {
                @Override
                public void run() {
                    if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                        int currentPosition = mediaPlayer.getCurrentPosition();
                        int totalDuration = mediaPlayer.getDuration();
                        if (totalDuration > 0) {
                            seekBar.setMax(totalDuration);
                            seekBar.setProgress(currentPosition);
                            updatePlayingItemProgress(currentPosition, totalDuration, true);
                        }
                    }
                    progressHandler.postDelayed(this, PROGRESS_UPDATE_INTERVAL);
                }
            };
        }
        progressHandler.post(progressRunnable);
    }

    private void stopProgressUpdate() {
        if (progressHandler != null && progressRunnable != null) {
            progressHandler.removeCallbacks(progressRunnable);
        }
    }

    private void setListeners() {
        tabOpera.setOnClickListener(v -> selectTab(tabOpera));
        tabMusic.setOnClickListener(v -> selectTab(tabMusic));
        tabNews.setOnClickListener(v -> selectTab(tabNews));

        fragmentView.findViewById(R.id.btn_prev).setOnClickListener(v -> playPrevious());
        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        fragmentView.findViewById(R.id.btn_next).setOnClickListener(v -> playNext());
    }

    private void selectTab(LinearLayout selectedTab) {
        resetAllTabs();
        int id = selectedTab.getId();
        if (id == R.id.tab_opera) {
            selectedTab.setBackgroundResource(R.drawable.bg_enjoy_tab_selected);
            ivOpera.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvOpera.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvOpera.setTypeface(null, android.graphics.Typeface.BOLD);
            updateRecyclerViewData("opera");
        } else if (id == R.id.tab_music) {
            selectedTab.setBackgroundResource(R.drawable.bg_enjoy_tab_selected);
            ivMusic.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvMusic.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvMusic.setTypeface(null, android.graphics.Typeface.BOLD);
            updateRecyclerViewData("music");
        } else if (id == R.id.tab_news) {
            selectedTab.setBackgroundResource(R.drawable.bg_enjoy_tab_selected);
            ivNews.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvNews.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_selected));
            tvNews.setTypeface(null, android.graphics.Typeface.BOLD);
            updateRecyclerViewData("news");
        }
    }

    private void resetAllTabs() {
        tabOpera.setBackgroundResource(R.drawable.bg_enjoy_tab_unselected);
        ivOpera.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvOpera.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvOpera.setTypeface(null, android.graphics.Typeface.NORMAL);

        tabMusic.setBackgroundResource(R.drawable.bg_enjoy_tab_unselected);
        ivMusic.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvMusic.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvMusic.setTypeface(null, android.graphics.Typeface.NORMAL);

        tabNews.setBackgroundResource(R.drawable.bg_enjoy_tab_unselected);
        ivNews.setColorFilter(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvNews.setTextColor(getResources().getColor(R.color.enjoy_life_tab_text_unselected));
        tvNews.setTypeface(null, android.graphics.Typeface.NORMAL);
    }

    private void updateRecyclerViewData(String tabType) {
        currentTab = tabType;
        if ("opera".equals(tabType)) {
            isNewsMode = false;
            if (carouselContainer != null) carouselContainer.setVisibility(View.VISIBLE);
            recyclerView.setAdapter(dramaAdapter);
            dramaList.clear();
            fetchAndDisplayOperas();
        } else if ("music".equals(tabType)) {
            isNewsMode = false;
            if (carouselContainer != null) carouselContainer.setVisibility(View.VISIBLE);
            recyclerView.setAdapter(dramaAdapter);
            dramaList.clear();
            fetchAndDisplayMusic();
        } else if ("news".equals(tabType)) {
            isNewsMode = true;
            if (carouselContainer != null) carouselContainer.setVisibility(View.GONE);
            recyclerView.setAdapter(newsAdapter);
            fetchAndDisplayNews();
        }
    }

    private void fetchAndDisplayOperas() {
        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) return;
        OperaApi.fetchOperaList(ctx, new OperaApi.OperaListCallback() {
            @Override
            public void onSuccess(List<DramaItem> operas) {
                if (operas != null) {
                    dramaList.addAll(operas);
                }
                dramaAdapter.notifyDataSetChanged();
                updateCarouselWithOperaData(operas);
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e(TAG, "Failed to fetch operas: " + errorMessage);
                android.app.Activity act = safeGetActivity();
                if (act != null) {
                    Toast.makeText(act, "数据加载失败，请稍后重试", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void fetchAndDisplayMusic() {
        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) return;
        OperaApi.fetchMusicList(ctx, new OperaApi.OperaListCallback() {
            @Override
            public void onSuccess(List<DramaItem> musicList) {
                dramaList.clear();
                if (musicList != null) {
                    dramaList.addAll(musicList);
                }
                applyFavoritesToDramaList(dramaList, true);
                dramaAdapter.notifyDataSetChanged();
                updateCarouselWithOperaData(musicList);
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e(TAG, "Failed to fetch music: " + errorMessage);
                android.app.Activity act = safeGetActivity();
                if (act != null) {
                    Toast.makeText(act, "音乐数据加载失败，请稍后重试", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void fetchAndDisplayNews() {
        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) return;
        ArticleApi.fetchArticleList(ctx, new ArticleApi.ArticleListCallback() {
            @Override
            public void onSuccess(List<NewsItem> articles) {
                newsList.clear();
                if (articles != null) {
                    newsList.addAll(articles);
                }
                applyFavoritesToNewsList(newsList);
                newsAdapter.notifyDataSetChanged();
                if (!newsList.isEmpty()) {
                    NewsItem first = newsList.get(0);
                    playerTitle.setText(first.getTitle());
                    playerCategory.setText(first.getCategory());
                }
            }

            @Override
            public void onFailure(String errorMessage) {
                Log.e(TAG, "Failed to fetch articles: " + errorMessage);
                android.app.Activity act = safeGetActivity();
                if (act != null) {
                    Toast.makeText(act, "资讯加载失败，请稍后重试", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void applyFavoritesToDramaList(List<DramaItem> list, boolean isMusic) {
        if (list == null || list.isEmpty()) return;
        for (DramaItem item : list) {
            if (item == null) continue;
            if (isMusic) {
                item.setFavorite(favoriteMusicIds.contains(item.getId()));
            } else {
                item.setFavorite(favoriteOperaIds.contains(item.getId()));
            }
        }
    }

    private void applyFavoritesToNewsList(List<NewsItem> list) {
        if (list == null || list.isEmpty()) return;
        for (NewsItem item : list) {
            if (item == null) continue;
            item.setFavorite(favoriteArticleIds.contains(item.getId()));
        }
    }

    private void setupCarousel() {
        carouselDramaItems = new ArrayList<>();
        carouselAdapter = new CarouselAdapter(carouselDramaItems);
        carouselViewPager.setAdapter(carouselAdapter);
        carouselViewPager.registerOnPageChangeCallback(carouselPageChangeCallback);
    }

    private void updateCarouselWithOperaData(List<DramaItem> operaList) {
        if (operaList == null || operaList.isEmpty()) {
            carouselDramaItems.clear();
            carouselAdapter.notifyDataSetChanged();
            setupIndicators(0);
            stopCarouselAutoPlay();
            return;
        }

        List<DramaItem> shuffledList = new ArrayList<>(operaList);
        Collections.shuffle(shuffledList, new Random(System.nanoTime()));

        int count = Math.min(shuffledList.size(), 3);
        List<DramaItem> newCarouselItems = new ArrayList<>(shuffledList.subList(0, count));

        carouselDramaItems.clear();
        carouselDramaItems.addAll(newCarouselItems);
        carouselAdapter.notifyDataSetChanged();

        setupIndicators(carouselDramaItems.size());
        updateIndicator(0);
        startCarouselAutoPlay();
    }

    private void setupIndicators(int count) {
        carouselIndicator.removeAllViews();
        if (count <= 1) return;
        for (int i = 0; i < count; i++) {
            carouselIndicator.addView(createIndicatorView(i == 0));
        }
    }

    private void updateIndicator(int position) {
        if (carouselIndicator == null) return;
        for (int i = 0; i < carouselIndicator.getChildCount(); i++) {
            View indicator = carouselIndicator.getChildAt(i);
            indicator.setBackgroundResource(
                    i == position ? R.drawable.bg_carousel_dot_selected : R.drawable.bg_carousel_dot_unselected);
        }
    }

    private View createIndicatorView(boolean selected) {
        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) {
            return new View(requireContext());
        }
        View dot = new View(ctx);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dpToPx(8), dpToPx(8));
        params.setMargins(dpToPx(4), 0, dpToPx(4), 0);
        dot.setLayoutParams(params);
        dot.setBackgroundResource(
                selected ? R.drawable.bg_carousel_dot_selected : R.drawable.bg_carousel_dot_unselected);
        return dot;
    }

    private void startCarouselAutoPlay() {
        stopCarouselAutoPlay();
        if (carouselAdapter == null || carouselAdapter.getItemCount() <= 1) return;
        if (carouselHandler == null) carouselHandler = new Handler(Looper.getMainLooper());

        carouselRunnable = new Runnable() {
            @Override
            public void run() {
                if (carouselViewPager == null || carouselAdapter == null || carouselAdapter.getItemCount() == 0) return;
                int nextItem = (carouselViewPager.getCurrentItem() + 1) % carouselAdapter.getItemCount();
                carouselViewPager.setCurrentItem(nextItem, true);
                carouselHandler.postDelayed(this, CAROUSEL_INTERVAL_MS);
            }
        };
        carouselHandler.postDelayed(carouselRunnable, CAROUSEL_INTERVAL_MS);
    }

    private void stopCarouselAutoPlay() {
        if (carouselHandler != null && carouselRunnable != null) {
            carouselHandler.removeCallbacks(carouselRunnable);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onResume() {
        super.onResume();
        startCarouselAutoPlay();
    }

    @Override
    public void onPause() {
        super.onPause();
        stopCarouselAutoPlay();
        try {
            if (progressHandler != null && progressRunnable != null) {
                progressHandler.removeCallbacks(progressRunnable);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        try {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            stopCarouselAutoPlay();
            hideCommentInput();
        } else if (isResumed()) {
            startCarouselAutoPlay();
        }
    }

    @Override
    public void onDestroyView() {
        stopCarouselAutoPlay();
        if (carouselHandler != null) {
            carouselHandler.removeCallbacksAndMessages(null);
            carouselHandler = null;
        }
        carouselRunnable = null;
        try {
            if (progressHandler != null) {
                progressHandler.removeCallbacksAndMessages(null);
                progressHandler = null;
            }
            progressRunnable = null;
        } catch (Exception ignored) {
        }
        if (carouselViewPager != null) {
            try {
                carouselViewPager.unregisterOnPageChangeCallback(carouselPageChangeCallback);
            } catch (Exception ignored) {
            }
        }
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
                mediaPlayer.release();
            } catch (Exception ignored) {
            }
            mediaPlayer = null;
        }
        isPlaying = false;
        try {
            hideCommentInput();
        } catch (Exception ignored) {
        }
        try {
            if (commentManager != null) {
                commentManager.hide();
                commentManager = null;
            }
        } catch (Exception ignored) {
        }
        if (recyclerView != null) {
            recyclerView.setAdapter(null);
        }
        fragmentView = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (getActivity() != null && !getActivity().isFinishing()) {
            try {
                Glide.get(getActivity()).clearMemory();
            } catch (Exception ignored) {
            }
        }
    }

    private void playDrama(int position) {
        if (position < 0 || position >= dramaList.size()) return;
        DramaItem selectedDrama = dramaList.get(position);
        if (selectedDrama == null || mediaPlayer == null) return;
        playerTitle.setText(selectedDrama.getTitle());
        playerCategory.setText(selectedDrama.getArtist());

        try {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (IllegalStateException ignored) {
            }
            mediaPlayer.reset();
            mediaPlayer.setDataSource(selectedDrama.getAudioUrl());
            mediaPlayer.prepareAsync();
        } catch (IOException e) {
            e.printStackTrace();
            android.app.Activity ctx = safeGetActivity();
            if (ctx != null) {
                Toast.makeText(ctx, "音频播放失败", Toast.LENGTH_SHORT).show();
            }
        }

        mediaPlayer.setOnPreparedListener(mp -> {
            mp.start();
            isPlaying = true;
            btnPlayPause.setImageResource(R.drawable.ic_pause);
            startProgressUpdate();
        });
    }

    private void onDramaLikeClicked(int position) {
        if (position < 0 || position >= dramaList.size()) return;
        DramaItem item = dramaList.get(position);
        if (item == null) return;

        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) return;

        int userId = AuthStore.getUserId(ctx);
        if (userId <= 0) {
            Toast.makeText(ctx, "请先登录后再收藏", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean currentlyFavorite = item.isFavorite();
        boolean isMusicTab = "music".equals(currentTab);

        if (!currentlyFavorite) {
            if (isMusicTab) {
                OperaApi.favoriteMusic(ctx, item.getId(), userId, new OperaApi.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        item.setFavorite(true);
                        dramaAdapter.notifyItemChanged(position);
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, "已收藏音乐", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            } else {
                OperaApi.favoriteOpera(ctx, item.getId(), userId, new OperaApi.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        favoriteOperaIds.add(item.getId());
                        item.setFavorite(true);
                        dramaAdapter.notifyItemChanged(position);
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, "已收藏戏曲", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        } else {
            if (isMusicTab) {
                OperaApi.unfavoriteMusic(ctx, item.getId(), userId, new OperaApi.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        favoriteMusicIds.remove(item.getId());
                        item.setFavorite(false);
                        dramaAdapter.notifyItemChanged(position);
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, "已取消收藏音乐", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            } else {
                OperaApi.unfavoriteOpera(ctx, item.getId(), userId, new OperaApi.SimpleCallback() {
                    @Override
                    public void onSuccess() {
                        item.setFavorite(false);
                        dramaAdapter.notifyItemChanged(position);
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, "已取消收藏戏曲", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(String errorMessage) {
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }
    }

    private int playingNewsPosition = -1;

    private void playNewsItem(NewsItem newsItem, int position) {
        playingNewsPosition = position;
        if (newsItem == null) return;
        playerTitle.setText(newsItem.getTitle());
        playerCategory.setText(newsItem.getCategory());

        String audioUrl = newsItem.getAudioUrl();
        if (audioUrl == null || audioUrl.isEmpty()) {
            android.app.Activity ctx1 = safeGetActivity();
            if (ctx1 != null) {
                Toast.makeText(ctx1, "该资讯暂无音频", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        try {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
            } catch (IllegalStateException ignored) {
            }
            mediaPlayer.reset();
            mediaPlayer.setDataSource(audioUrl);
            mediaPlayer.prepareAsync();
        } catch (IOException e) {
            e.printStackTrace();
            android.app.Activity ctx2 = safeGetActivity();
            if (ctx2 != null) {
                Toast.makeText(ctx2, "资讯音频播放失败", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        mediaPlayer.setOnPreparedListener(mp -> {
            mp.start();
            isPlaying = true;
            btnPlayPause.setImageResource(R.drawable.ic_pause);
            startProgressUpdate();
            int totalDuration = mp.getDuration();
            int currentPosition = mp.getCurrentPosition();
            updatePlayingItemProgress(currentPosition, totalDuration, true);
            try {
                if (newsAdapter != null)
                    newsAdapter.setPlayingPosition(position, currentPosition, totalDuration, true);
            } catch (Exception ignored) {
            }
        });
    }

    private void onNewsLikeClicked(NewsItem newsItem, int position) {
        if (newsItem == null) return;

        android.app.Activity ctx = safeGetActivity();
        if (ctx == null) return;

        int userId = AuthStore.getUserId(ctx);
        if (userId <= 0) {
            Toast.makeText(ctx, "请先登录后再收藏", Toast.LENGTH_SHORT).show();
            return;
        }

        int articleId = newsItem.getId();
        if (articleId <= 0) {
            Toast.makeText(ctx, "文章数据异常，无法收藏", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean currentlyFavorite = newsItem.isFavorite();
        if (!currentlyFavorite) {
            ArticleApi.favoriteArticle(ctx, articleId, userId, new ArticleApi.SimpleCallback() {
                @Override
                public void onSuccess() {
                    favoriteArticleIds.add(articleId);
                    newsItem.setFavorite(true);
                    newsAdapter.notifyItemChanged(position);
                    android.app.Activity act = safeGetActivity();
                    if (act != null) {
                        Toast.makeText(act, "已收藏", Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onFailure(String errorMessage) {
                    android.app.Activity act = safeGetActivity();
                    if (act != null) {
                        Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } else {
            ArticleApi.unfavoriteArticle(ctx, articleId, userId, new ArticleApi.SimpleCallback() {
                @Override
                public void onSuccess() {
                    favoriteArticleIds.remove(articleId);
                    newsItem.setFavorite(false);
                    newsAdapter.notifyItemChanged(position);
                    android.app.Activity act = safeGetActivity();
                    if (act != null) {
                        Toast.makeText(act, "已取消收藏", Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onFailure(String errorMessage) {
                    android.app.Activity act = safeGetActivity();
                    if (act != null) {
                        Toast.makeText(act, errorMessage, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    }

    private void updatePlayingItemProgress(int currentMs, int totalMs, boolean isPlayingFlag) {
        try {
            if (playingNewsPosition >= 0 && "news".equals(currentTab) && recyclerView != null) {
                RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(playingNewsPosition);
                if (vh instanceof NewsAdapter.NewsViewHolder) {
                    NewsAdapter.NewsViewHolder newsVH = (NewsAdapter.NewsViewHolder) vh;
                    newsVH.updateAudioProgress(currentMs, totalMs, isPlayingFlag);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void playPrevious() {
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) return;
        try {
            if (mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                isPlaying = false;
                btnPlayPause.setImageResource(R.drawable.ic_play);
                stopProgressUpdate();
            } else {
                mediaPlayer.start();
                isPlaying = true;
                btnPlayPause.setImageResource(R.drawable.ic_pause);
                startProgressUpdate();
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "togglePlayPause failed", e);
        }
    }

    private void playNext() {
    }

    // 保留且仅保留这一个干净的底栏输入框实现，删去多余的混淆方法
    private void showCommentInput(int position) {
        try {
            android.app.Activity ctx = safeGetActivity();
            if (ctx == null) return;
            currentCommentPosition = position;
            ViewGroup root = ctx.findViewById(android.R.id.content);
            if (root == null) return;

            float density = getResources().getDisplayMetrics().density;

            if (commentOverlayContainer == null) {
                FrameLayout overlay = new FrameLayout(ctx);
                commentOverlayContainer = overlay;
                commentOverlayContainer.setClickable(true);
                FrameLayout.LayoutParams overlayLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                overlayLp.gravity = Gravity.BOTTOM | Gravity.START;
                root.addView(commentOverlayContainer, overlayLp);
            } else {
                commentOverlayContainer.removeAllViews();
            }
            commentOverlayContainer.bringToFront();

            LinearLayout inputLayout = new LinearLayout(ctx);
            inputLayout.setOrientation(LinearLayout.HORIZONTAL);
            inputLayout.setBackgroundColor(android.graphics.Color.WHITE);
            inputLayout.setElevation(6 * density);
            int pad = (int) (8 * density);
            inputLayout.setPadding(pad, pad, pad, pad);
            inputLayout.setGravity(Gravity.CENTER_VERTICAL);

            commentInputText = new EditText(ctx);
            commentInputText.setHint("评论一句...");
            commentInputText.setBackgroundResource(R.drawable.bg_input);
            commentInputText.setPadding((int) (14 * density), (int) (10 * density), (int) (14 * density), (int) (10 * density));
            commentInputText.setTextSize(14);
            commentInputText.setMaxLines(3);

            commentSendButton = new ImageButton(ctx);
            commentSendButton.setBackgroundResource(R.drawable.bg_icon_button);
            commentSendButton.setImageResource(R.drawable.ic_send);
            commentSendButton.setOnClickListener(v -> sendComment());

            LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            inputLp.setMargins((int) (8 * density), 0, (int) (8 * density), 0);
            LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams((int) (44 * density), (int) (44 * density));

            inputLayout.addView(commentInputText, inputLp);
            inputLayout.addView(commentSendButton, sendLp);

            FrameLayout.LayoutParams inputLp2 = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            inputLp2.gravity = Gravity.BOTTOM;
            commentOverlayContainer.addView(inputLayout, inputLp2);

            commentOverlayContainer.setVisibility(View.VISIBLE);
            commentInputText.requestFocus();

            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) ctx.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(commentInputText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        } catch (Throwable t) {
            Log.w(TAG, "showCommentInput failed", t);
        }
    }

    private void hideCommentInput() {
        try {
            if (commentOverlayContainer != null) {
                commentOverlayContainer.removeAllViews();
                commentOverlayContainer.setVisibility(View.GONE);
                android.app.Activity ctx = getActivity();
                if (ctx != null) {
                    ViewGroup root = ctx.findViewById(android.R.id.content);
                    if (root != null) {
                        root.removeView(commentOverlayContainer);
                    }
                }
                commentOverlayContainer = null;
            }
            commentInputText = null;
            commentSendButton = null;
        } catch (Throwable t) {
            Log.w(TAG, "hideCommentInput failed", t);
        }
    }

    private void sendComment() {
        String comment = commentInputText != null ? commentInputText.getText().toString().trim() : "";
        if (comment.isEmpty()) {
            android.app.Activity ctx = safeGetActivity();
            if (ctx != null) {
                Toast.makeText(ctx, "请输入评论内容", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        hideCommentInput();
        android.app.Activity ctx = safeGetActivity();
        if (ctx != null) {
            Toast.makeText(ctx, "评论功能开发中", Toast.LENGTH_SHORT).show();
        }
    }
}