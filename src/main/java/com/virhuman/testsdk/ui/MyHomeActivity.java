package com.virhuman.testsdk.ui;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.virhuman.testsdk.R;

import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.MediaType;
import okhttp3.Call;
import okhttp3.Callback;
import org.json.JSONArray;
import org.json.JSONObject;

import android.widget.ImageView;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.widget.SeekBar;
import android.widget.ImageButton;
import android.widget.Button;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.virhuman.testsdk.net.UserApi;
import com.virhuman.testsdk.utils.AuthStore;
import android.widget.Toast;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.Intent;
import android.app.AlertDialog;
import android.widget.EditText;
import android.widget.Toast;
import java.io.IOException;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 社区内的个人主页（张大爷示例）
 */
public class MyHomeActivity extends AppCompatActivity {
    private int resolvedUserId = -1;
    private BroadcastReceiver userProfileUpdatedReceiver;
    private static final String TAG = "MyHomeActivity";
    private int displayedAuthorIdField = -1;
    // cached images for currently viewed author (used by full-screen viewer)
    private java.util.List<String> authorImages = new ArrayList<>();
    // cached liked posts from user profile API
    private java.util.List<org.json.JSONObject> cachedLikedPosts = new ArrayList<>();
    // Audio playback shared across cards: only one audio plays at a time
    private static MediaPlayer currentAudioPlayer = null;
    private static View currentAudioPlayingCard = null;
    private static boolean currentAudioIsPlaying = false;
    private Handler audioProgressHandler = null;
    private Runnable audioProgressRunnable = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_community_profile);

        // 优先使用当前登录账户的 userId 作为 authorId；若未登录则回退到 intent 指定或默认 1
        int authorIdFromAuth = 0;
        try {
            authorIdFromAuth = com.virhuman.testsdk.utils.AuthStore.getUserId(this);
        } catch (Throwable ignored) {
        }
        int authorId;
        if (authorIdFromAuth > 0) {
            // 已登录，显示当前用户的所有帖子
            authorId = authorIdFromAuth;
        } else {
            // 未登录则使用 intent 传入的 author_id（或默认 1）
            authorId = getIntent().getIntExtra("author_id", 1);
        }

        // 返回按钮
        findViewById(R.id.btn_back_profile).setOnClickListener(v -> finish());

        // 如果是当前用户自己的主页，显示编辑简介按钮；否则不显示编辑
        final int displayedAuthorId = authorId;
        android.view.View editBtn = findViewById(R.id.btn_edit_bio);
        if (editBtn != null) {
            // 默认隐藏编辑（如果不是当前登录用户），再根据登录信息决定显示
            try {
                int currentUserId = com.virhuman.testsdk.utils.AuthStore.getUserId(this);
                if (currentUserId > 0 && currentUserId == displayedAuthorId) {
                    editBtn.setVisibility(View.VISIBLE);
                } else {
                    editBtn.setVisibility(View.GONE);
                }
            } catch (Throwable ignored) {
                editBtn.setVisibility(View.GONE);
            }

            editBtn.setOnClickListener(v -> {
                final TextView tvBio = findViewById(R.id.profile_bio);
                String currentBio = tvBio != null ? tvBio.getText().toString() : "";

                // Build custom rounded dialog similar to comment dialog style
                try {
                    float density = getResources().getDisplayMetrics().density;
                    int padding = (int) (14 * density);

                    LinearLayout root = new LinearLayout(MyHomeActivity.this);
                    root.setOrientation(LinearLayout.VERTICAL);
                    root.setPadding(padding, padding, padding, padding);
                    root.setBackgroundResource(R.drawable.bg_dialog_rounded);

                    TextView title = new TextView(MyHomeActivity.this);
                    title.setText("编辑个人简介");
                    title.setTextSize(20);
                    title.setTypeface(null, android.graphics.Typeface.BOLD);
                    title.setTextColor(getResources().getColor(R.color.home_text_primary));
                    LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    titleLp.setMargins(0, 0, 0, (int) (8 * density));
                    root.addView(title, titleLp);

                    final EditText inputBio = new EditText(MyHomeActivity.this);
                    inputBio.setText(currentBio);
                    inputBio.setMinLines(1);
                    inputBio.setMaxLines(4);
                    inputBio.setMinHeight((int) (40 * density));
                    inputBio.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    inputBio.setBackgroundResource(R.drawable.bg_input);
                    // padding inside input
                    int padH = (int) (12 * density);
                    int padV = (int) (8 * density);
                    inputBio.setPadding(padH, padV, padH, padV);
                    inputBio.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    inputLp.setMargins(0, 0, 0, (int) (8 * density));
                    root.addView(inputBio, inputLp);

                    LinearLayout btnRow = new LinearLayout(MyHomeActivity.this);
                    btnRow.setOrientation(LinearLayout.HORIZONTAL);
                    btnRow.setGravity(android.view.Gravity.END);

                    Button btnCancel = new Button(MyHomeActivity.this);
                    btnCancel.setText("取消");
                    btnCancel.setAllCaps(false);
                    btnCancel.setBackgroundResource(android.R.color.transparent);
                    btnCancel.setTextColor(getResources().getColor(R.color.home_text_secondary));
                    btnCancel.setTextSize(12);
                    btnCancel.setPadding((int) (6 * density), (int) (4 * density), (int) (6 * density),
                            (int) (4 * density));
                    btnRow.addView(btnCancel);

                    Button btnSave = new Button(MyHomeActivity.this);
                    btnSave.setText("保存");
                    btnSave.setAllCaps(false);
                    btnSave.setBackgroundResource(R.drawable.bg_circle_primary);
                    btnSave.setTextColor(getResources().getColor(android.R.color.white));
                    // revert text size to previous and use a smaller rounded primary background
                    btnSave.setTextSize(14);
                    btnSave.setPadding((int) (8 * density), (int) (4 * density), (int) (8 * density),
                            (int) (4 * density));
                    btnSave.setBackgroundResource(R.drawable.bg_rounded_primary_small);
                    LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    saveLp.setMargins((int) (8 * density), 0, 0, 0);
                    btnRow.addView(btnSave, saveLp);

                    root.addView(btnRow);

                    final AlertDialog dialog = new AlertDialog.Builder(MyHomeActivity.this)
                            .setView(root)
                            .create();
                    if (dialog.getWindow() != null) {
                        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                    }
                    dialog.show();

                    btnCancel.setOnClickListener(v2 -> dialog.dismiss());
                    btnSave.setOnClickListener(v2 -> {
                        String newBio = inputBio.getText().toString().trim();
                        if (newBio.isEmpty()) {
                            Toast.makeText(MyHomeActivity.this, "请输入简介内容", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                        if (token == null || token.trim().isEmpty()) {
                            Toast.makeText(MyHomeActivity.this, "请先登录", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        // 构建 JSON
                        JSONObject body = new JSONObject();
                        try {
                            body.put("bio", newBio);
                        } catch (Exception ignored) {
                        }

                        RequestBody rb = RequestBody.create(MediaType.parse("application/json; charset=utf-8"),
                                body.toString());
                        int targetUserId = resolvedUserId > 0 ? resolvedUserId : displayedAuthorId;
                        Request req = new Request.Builder()
                                .url(com.virhuman.testsdk.net.ApiConfig.UPDATE_USER_INFO_URL + targetUserId + "/bio")
                                .put(rb)
                                .addHeader("Authorization", "Bearer " + token)
                                .build();

                        com.virhuman.testsdk.net.ApiClient.get().newCall(req).enqueue(new Callback() {
                            @Override
                            public void onFailure(Call call, IOException e) {
                                e.printStackTrace();
                                runOnUiThread(() -> Toast
                                        .makeText(MyHomeActivity.this, "更新失败: " + e.getMessage(), Toast.LENGTH_SHORT)
                                        .show());
                            }

                            @Override
                            public void onResponse(Call call, Response response) throws IOException {
                                final String respBody = response.body() != null ? response.body().string() : null;
                                if (response.isSuccessful()) {
                                    runOnUiThread(() -> {
                                        if (tvBio != null)
                                            tvBio.setText(newBio);
                                        Toast.makeText(MyHomeActivity.this, "个人简介已更新", Toast.LENGTH_SHORT).show();
                                    });
                                } else {
                                    runOnUiThread(() -> Toast
                                            .makeText(MyHomeActivity.this, "更新失败: " + respBody, Toast.LENGTH_LONG)
                                            .show());
                                }
                            }
                        });
                        dialog.dismiss();
                    });
                } catch (Exception e) {
                    e.printStackTrace();
                    Toast.makeText(MyHomeActivity.this, "无法打开编辑框: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }

        // Tabs
        final TextView tabDynamic = findViewById(R.id.tab_dynamic);
        final TextView tabAlbum = findViewById(R.id.tab_album);
        final TextView tabLikes = findViewById(R.id.tab_likes);
        final View tabIndicatorDynamic = findViewById(R.id.tab_indicator_dynamic);
        final View tabIndicatorAlbum = findViewById(R.id.tab_indicator_album);
        final View tabIndicatorLikes = findViewById(R.id.tab_indicator_likes);
        final LinearLayout contentDynamic = findViewById(R.id.content_dynamic);
        final LinearLayout contentAlbum = findViewById(R.id.content_album);
        final LinearLayout contentLikes = findViewById(R.id.content_likes);

        View.OnClickListener switcher = v -> {
            tabDynamic.setTextColor(getResources().getColor(R.color.home_text_secondary));
            tabAlbum.setTextColor(getResources().getColor(R.color.home_text_secondary));
            tabLikes.setTextColor(getResources().getColor(R.color.home_text_secondary));
            tabIndicatorDynamic.setBackgroundColor(getResources().getColor(android.R.color.transparent));
            tabIndicatorAlbum.setBackgroundColor(getResources().getColor(android.R.color.transparent));
            tabIndicatorLikes.setBackgroundColor(getResources().getColor(android.R.color.transparent));
            contentDynamic.setVisibility(View.GONE);
            contentAlbum.setVisibility(View.GONE);
            contentLikes.setVisibility(View.GONE);

            if (v.getId() == R.id.tab_dynamic) {
                tabDynamic.setTextColor(getResources().getColor(R.color.home_primary));
                tabIndicatorDynamic.setBackgroundColor(getResources().getColor(R.color.home_primary));
                contentDynamic.setVisibility(View.VISIBLE);
            } else if (v.getId() == R.id.tab_album) {
                tabAlbum.setTextColor(getResources().getColor(R.color.home_primary));
                tabIndicatorAlbum.setBackgroundColor(getResources().getColor(R.color.home_primary));
                contentAlbum.setVisibility(View.VISIBLE);
                try {
                    fetchAuthorImages(displayedAuthorId);
                } catch (Exception ignored) {
                }
            } else {
                tabLikes.setTextColor(getResources().getColor(R.color.home_primary));
                tabIndicatorLikes.setBackgroundColor(getResources().getColor(R.color.home_primary));
                contentLikes.setVisibility(View.VISIBLE);
                try {
                    if (!cachedLikedPosts.isEmpty()) {
                        renderLikedPostsFromCache();
                    } else {
                        fetchLikedPosts();
                    }
                } catch (Exception ignored) {
                }
            }
        };

        tabDynamic.setOnClickListener(switcher);
        tabAlbum.setOnClickListener(switcher);
        tabLikes.setOnClickListener(switcher);

        // 保存 displayed author id 到字段，方便后续在 onResume 刷新
        displayedAuthorIdField = authorId;
        // 保存 displayed author id 到字段，方便后续在 onResume 刷新
        displayedAuthorIdField = authorId;
        // 请求作者帖子和个人资料
        fetchUserProfileData(authorId);

        // 注册接收个人信息更新广播
        userProfileUpdatedReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context context, Intent intent) {
                // 当收到更新广播时，重新获取并应用用户信息
                fetchAndApplyUserInfo();
            }
        };
        try {
            registerReceiver(userProfileUpdatedReceiver, new IntentFilter("com.virhuman.USER_PROFILE_UPDATED"));
        } catch (Exception ignored) {
        }
        // 注册帖子创建广播，收到后刷新帖子（比如从发帖页返回）
        try {
            registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(android.content.Context context, Intent intent) {
                    if (displayedAuthorIdField > 0)
                        fetchUserProfileData(displayedAuthorIdField);
                }
            }, new IntentFilter("com.virhuman.POST_CREATED"));
        } catch (Exception ignored) {
        }

        // 首次加载当前用户信息
        fetchAndApplyUserInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 每次返回该页面时重新拉取帖子和用户信息，确保评论/头像/昵称是最新的
        try {
            if (displayedAuthorIdField > 0) {
                fetchUserProfileData(displayedAuthorIdField);
            }
        } catch (Exception ignored) {
        }
        fetchAndApplyUserInfo();
    }

    private void fetchAuthorPosts(int authorId) {
        final android.widget.LinearLayout container = findViewById(R.id.content_dynamic);
        new Thread(() -> {
            try {
                Request.Builder rb = new Request.Builder()
                        .url(com.virhuman.testsdk.net.ApiConfig.POSTS_URL + "/author/" + authorId)
                        .get();
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(this);
                if (token != null && !token.trim().isEmpty()) {
                    rb.addHeader("Authorization", "Bearer " + token);
                }
                Request req = rb.build();
                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                if (!resp.isSuccessful())
                    return;
                String body = resp.body() != null ? resp.body().string() : null;
                if (body == null)
                    return;
                JSONObject root = new JSONObject(body);
                JSONArray data = root.optJSONArray("data");
                final List<JSONObject> posts = new ArrayList<>();
                if (data != null) {
                    for (int i = 0; i < data.length(); i++) {
                        posts.add(data.getJSONObject(i));
                    }
                }
                runOnUiThread(() -> {
                    if (container == null)
                        return;
                    container.removeAllViews();
                    for (JSONObject p : posts) {
                        renderPostCard(p, container);
                    }
                });
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }).start();
    }

    /**
     * Render a post card into the provided container (used by dynamic list).
     */
    private void renderPostCards(android.widget.LinearLayout container, java.util.List<org.json.JSONObject> posts) {
        if (container == null || posts == null)
            return;
        for (org.json.JSONObject postObj : posts) {
            renderPostCard(postObj, container);
        }
    }

    private void renderPostCard(JSONObject postObj, android.widget.LinearLayout container) {
        if (postObj == null || container == null)
            return;
        try {
            android.widget.FrameLayout card = new android.widget.FrameLayout(MyHomeActivity.this);
            android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
            cardLp.setMargins((int) (12 * getResources().getDisplayMetrics().density),
                    (int) (8 * getResources().getDisplayMetrics().density),
                    (int) (12 * getResources().getDisplayMetrics().density), 0);
            card.setLayoutParams(cardLp);
            card.setBackgroundColor(getResources().getColor(android.R.color.transparent));

            android.widget.LinearLayout item = new android.widget.LinearLayout(MyHomeActivity.this);
            item.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            int pad = (int) (12 * getResources().getDisplayMetrics().density);
            item.setPadding(pad, pad, pad, pad);
            item.setBackgroundResource(R.drawable.bg_profile_card);
            item.setClickable(true);
            item.setFocusable(true);

            // avatar
            android.widget.ImageView avatar = new android.widget.ImageView(MyHomeActivity.this);
            int avSize = (int) (56 * getResources().getDisplayMetrics().density);
            android.widget.LinearLayout.LayoutParams avLp = new android.widget.LinearLayout.LayoutParams(avSize,
                    avSize);
            avLp.setMargins(0, 0, (int) (12 * getResources().getDisplayMetrics().density), 0);
            avatar.setLayoutParams(avLp);
            avatar.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            avatar.setImageResource(R.drawable.laoren1);
            try {
                JSONObject author = postObj.optJSONObject("author");
                if (author != null) {
                    String avat = author.optString("avatar", null);
                    if (avat != null && !avat.trim().isEmpty()) {
                        try {
                            Glide.with(MyHomeActivity.this).load(avat).circleCrop().into(avatar);
                        } catch (Exception e) {
                            loadImageAsync(avat, avatar);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            item.addView(avatar);

            // middle
            android.widget.LinearLayout middle = new android.widget.LinearLayout(MyHomeActivity.this);
            middle.setOrientation(android.widget.LinearLayout.VERTICAL);
            android.widget.LinearLayout.LayoutParams middleLp = new android.widget.LinearLayout.LayoutParams(0,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            middle.setLayoutParams(middleLp);

            android.widget.TextView tvTitle = new android.widget.TextView(MyHomeActivity.this);
            String authorName = "匿名用户";
            try {
                JSONObject a = postObj.optJSONObject("author");
                if (a != null)
                    authorName = a.optString("realname", a.optString("username", "匿名用户"));
            } catch (Exception ignored) {
            }
            tvTitle.setText(authorName);
            tvTitle.setTextSize(16);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            tvTitle.setTextColor(getResources().getColor(R.color.home_text_primary));
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            middle.addView(tvTitle);

            android.widget.TextView tvSnippet = new android.widget.TextView(MyHomeActivity.this);
            String contentText = postObj.optString("content", "");
            tvSnippet.setText(contentText);
            tvSnippet.setTextSize(14);
            tvSnippet.setTextColor(getResources().getColor(R.color.home_text_secondary));
            tvSnippet.setMaxLines(2);
            tvSnippet.setEllipsize(android.text.TextUtils.TruncateAt.END);
            middle.addView(tvSnippet);

            // thumbnails
            try {
                String imgs = postObj.optString("images", "");
                if (imgs != null && !imgs.trim().isEmpty() && !"null".equals(imgs)) {
                    String[] urls = imgs.split(",");
                    android.widget.LinearLayout thumbRow = new android.widget.LinearLayout(MyHomeActivity.this);
                    thumbRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                    int show = Math.min(3, urls.length);
                    float d = getResources().getDisplayMetrics().density;
                    for (int k = 0; k < show; k++) {
                        String uu = urls[k].trim();
                        if (uu.isEmpty())
                            continue;
                        android.widget.ImageView tiv = new android.widget.ImageView(MyHomeActivity.this);
                        int tp = (int) (60 * d);
                        android.widget.LinearLayout.LayoutParams tlp = new android.widget.LinearLayout.LayoutParams(tp,
                                tp);
                        tlp.setMargins(0, (int) (6 * d), (int) (6 * d), 0);
                        tiv.setLayoutParams(tlp);
                        tiv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                        try {
                            Glide.with(MyHomeActivity.this).load(uu).into(tiv);
                        } catch (Exception e) {
                            loadImageAsync(uu, tiv);
                        }
                        final int clickIndex = k;
                        final java.util.List<String> imgsList = new java.util.ArrayList<>();
                        for (String s : urls) {
                            if (s != null && !s.trim().isEmpty())
                                imgsList.add(normalizeImageUrl(s.trim()));
                        }
                        tiv.setOnClickListener(v -> {
                            try {
                                showImageViewer(imgsList, clickIndex);
                            } catch (Exception ignored) {
                            }
                        });
                        thumbRow.addView(tiv);
                    }
                    middle.addView(thumbRow);
                }
            } catch (Exception ignored) {
            }

            // audio under text
            try {
                String audioUrl = postObj.optString("audioUrl", null);
                if (audioUrl != null && !audioUrl.trim().isEmpty() && !"null".equals(audioUrl)) {
                    final String audioUrlFinal = normalizeImageUrl(audioUrl.trim());
                    android.widget.LinearLayout audioRow = new android.widget.LinearLayout(MyHomeActivity.this);
                    audioRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                    android.widget.LinearLayout.LayoutParams aLp2 = new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            (int) (56 * getResources().getDisplayMetrics().density));
                    aLp2.setMargins(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
                    audioRow.setLayoutParams(aLp2);
                    audioRow.setPadding((int) (8 * getResources().getDisplayMetrics().density),
                            (int) (10 * getResources().getDisplayMetrics().density),
                            (int) (8 * getResources().getDisplayMetrics().density),
                            (int) (10 * getResources().getDisplayMetrics().density));
                    audioRow.setBackgroundResource(R.drawable.bg_profile_card);
                    audioRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

                    ImageButton playBtn2 = new ImageButton(MyHomeActivity.this);
                    int btnSize2 = (int) (36 * getResources().getDisplayMetrics().density);
                    android.widget.LinearLayout.LayoutParams pbLp2 = new android.widget.LinearLayout.LayoutParams(
                            btnSize2, btnSize2);
                    pbLp2.setMargins(0, 0, (int) (8 * getResources().getDisplayMetrics().density), 0);
                    pbLp2.gravity = android.view.Gravity.CENTER_VERTICAL;
                    playBtn2.setLayoutParams(pbLp2);
                    playBtn2.setBackgroundResource(android.R.color.transparent);
                    playBtn2.setImageResource(R.drawable.ic_play);
                    playBtn2.setTag("audio_play_btn");

                    com.virhuman.testsdk.ui.WaveformView waveform2 = new com.virhuman.testsdk.ui.WaveformView(
                            MyHomeActivity.this);
                    float dd = getResources().getDisplayMetrics().density;
                    int waveformHeight2 = (int) (56 * dd);
                    android.widget.LinearLayout.LayoutParams wfLp2 = new android.widget.LinearLayout.LayoutParams(0,
                            waveformHeight2, 3f);
                    wfLp2.gravity = android.view.Gravity.CENTER_VERTICAL;
                    waveform2.setLayoutParams(wfLp2);
                    waveform2.setMax(0);
                    waveform2.setProgress(0);
                    waveform2.setSeedFromString(audioUrlFinal);
                    waveform2.setBarCount(48);

                    TextView tvDur2 = new TextView(MyHomeActivity.this);
                    tvDur2.setText("00:00");
                    tvDur2.setTextSize(12);
                    tvDur2.setTextColor(getResources().getColor(R.color.profile_text_subtle));
                    android.widget.LinearLayout.LayoutParams durLp2 = new android.widget.LinearLayout.LayoutParams(
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                    durLp2.setMargins((int) (6 * getResources().getDisplayMetrics().density), 0, 0, 0);
                    durLp2.gravity = android.view.Gravity.CENTER_VERTICAL;
                    tvDur2.setLayoutParams(durLp2);

                    audioRow.addView(playBtn2);
                    audioRow.addView(waveform2);
                    audioRow.addView(tvDur2);
                    middle.addView(audioRow);
                    // prefill duration asynchronously
                    populateAudioDuration(audioUrlFinal, tvDur2);

                    // playback logic minimal (reuse global variables)
                    playBtn2.setOnClickListener(v -> {
                        try {
                            if (currentAudioPlayingCard == card && currentAudioPlayer != null
                                    && currentAudioPlayer.isPlaying()) {
                                currentAudioPlayer.pause();
                                currentAudioIsPlaying = false;
                                playBtn2.setImageResource(R.drawable.ic_play);
                                return;
                            }
                            stopCurrentAudio();
                            currentAudioPlayer = new MediaPlayer();
                            currentAudioPlayingCard = card;
                            currentAudioIsPlaying = false;
                            currentAudioPlayer.setDataSource(audioUrlFinal);
                            ImageButton pbRef = playBtn2;
                            com.virhuman.testsdk.ui.WaveformView wfRef = waveform2;
                            TextView durRef = tvDur2;
                            currentAudioPlayer.setOnPreparedListener(mp -> {
                                try {
                                    mp.start();
                                    currentAudioIsPlaying = true;
                                    pbRef.setImageResource(R.drawable.ic_pause);
                                    int total = mp.getDuration();
                                    if (total > 0) {
                                        wfRef.setMax(total);
                                        int s = total / 1000;
                                        durRef.setText(String.format("%02d:%02d", s / 60, s % 60));
                                    }
                                    audioProgressHandler = new Handler(Looper.getMainLooper());
                                    audioProgressRunnable = new Runnable() {
                                        @Override
                                        public void run() {
                                            try {
                                                if (currentAudioPlayer != null && currentAudioPlayer.isPlaying()
                                                        && currentAudioPlayingCard == card) {
                                                    int cur = currentAudioPlayer.getCurrentPosition();
                                                    wfRef.setProgress(cur);
                                                    audioProgressHandler.postDelayed(this, 500);
                                                }
                                            } catch (Exception ignored) {
                                            }
                                        }
                                    };
                                    if (audioProgressHandler != null && audioProgressRunnable != null)
                                        audioProgressHandler.postDelayed(audioProgressRunnable, 500);
                                } catch (Exception ignored) {
                                }
                            });
                            currentAudioPlayer.setOnCompletionListener(mp -> {
                                try {
                                    mp.release();
                                } catch (Exception ignored) {
                                }
                                currentAudioPlayer = null;
                                currentAudioIsPlaying = false;
                                currentAudioPlayingCard = null;
                                pbRef.setImageResource(R.drawable.ic_play);
                                if (audioProgressHandler != null && audioProgressRunnable != null) {
                                    try {
                                        audioProgressHandler.removeCallbacks(audioProgressRunnable);
                                    } catch (Exception ignored) {
                                    }
                                }
                                wfRef.setProgress(0);
                            });
                            currentAudioPlayer.prepareAsync();
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    });
                    waveform2.setOnProgressChangeListener(progress -> {
                        try {
                            if (currentAudioPlayer != null && currentAudioPlayingCard == card) {
                                int duration = currentAudioPlayer.getDuration();
                                int seekTo = (int) (duration * progress);
                                try {
                                    currentAudioPlayer.seekTo(seekTo);
                                } catch (Exception ignored) {
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    });
                }
            } catch (Exception ignored) {
            }

            item.addView(middle);

            android.widget.LinearLayout rightCol = new android.widget.LinearLayout(MyHomeActivity.this);
            rightCol.setOrientation(android.widget.LinearLayout.VERTICAL);
            rightCol.setLayoutParams(
                    new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT));
            rightCol.setGravity(android.view.Gravity.TOP | android.view.Gravity.END);
            android.widget.TextView tvTime = new android.widget.TextView(MyHomeActivity.this);
            String createTime = postObj.optString("createTime", "");
            tvTime.setText(createTime.isEmpty() ? "" : createTime.replace('T', ' '));
            tvTime.setTextSize(12);
            tvTime.setTextColor(getResources().getColor(android.R.color.darker_gray));
            rightCol.addView(tvTime);

            item.addView(rightCol);

            final int fid = postObj.optInt("id", -1);
            item.setOnClickListener(v -> {
                if (fid > 0) {
                    try {
                        showCommentsDialog(fid);
                    } catch (Exception ignored) {
                    }
                }
            });

            card.addView(item);
            container.addView(card);
        } catch (Exception e) {
            android.util.Log.w(TAG, "renderPostCard exception", e);
        }
    }

    private void loadImageAsync(String url, android.widget.ImageView target) {
        new Thread(() -> {
            try {
                Request r = new Request.Builder().url(url).get().build();
                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(r).execute();
                if (resp.isSuccessful() && resp.body() != null) {
                    byte[] bytes = resp.body().bytes();
                    final android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0,
                            bytes.length);
                    runOnUiThread(() -> {
                        try {
                            target.setImageBitmap(bmp);
                        } catch (Throwable ignored) {
                        }
                    });
                }
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }).start();
    }

    // Normalize and ensure URL is absolute and ASCII-safe (copied from
    // FeaturesActivity)
    private String normalizeImageUrl(String raw) {
        if (raw == null)
            return "";
        String s = raw.trim();

        // 清理转义字符
        s = s.replace("\\/", "/");
        s = s.replace("\\\"", "\"");

        // 去除包围的引号
        if ((s.startsWith("\"") && s.endsWith("\"")) ||
                (s.startsWith("'") && s.endsWith("'")) && s.length() > 1) {
            s = s.substring(1, s.length() - 1);
        }

        s = s.trim();
        if (s.isEmpty())
            return s;

        // 如果已经是完整的URL，直接返回
        if (s.startsWith("http://") || s.startsWith("https://")) {
            return s;
        }

        // 处理相对路径
        try {
            String base = com.virhuman.testsdk.net.ApiConfig.BASE_URL;
            if (!s.startsWith("/")) {
                s = "/" + s;
            }

            // 确保base URL以/结尾，路径以/开头，避免双斜杠
            if (base.endsWith("/") && s.startsWith("/")) {
                s = base + s.substring(1);
            } else if (!base.endsWith("/") && !s.startsWith("/")) {
                s = base + "/" + s;
            } else {
                s = base + s;
            }

            // 验证URL格式
            java.net.URI uri = new java.net.URI(s);
            return uri.toASCIIString();
        } catch (Exception e) {
            android.util.Log.w(TAG, "Failed to normalize URL: " + raw + ", using fallback", e);
            try {
                // fallback: 简单的空格转义
                return s.replace(" ", "%20");
            } catch (Exception ignored) {
                return s;
            }
        }
    }

    /**
     * Fetch author's album images (requires token) and display in content_album.
     */
    private void fetchAuthorImages(int authorId) {
        final android.widget.LinearLayout albumContainer = findViewById(R.id.content_album);
        if (albumContainer == null)
            return;
        new Thread(() -> {
            try {
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                if (token == null || token.trim().isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "请先登录后查看相册", Toast.LENGTH_SHORT).show());
                    android.util.Log.w(TAG, "fetchAuthorImages aborted: missing token");
                    return;
                }
                Request.Builder rb = new Request.Builder()
                        .url(com.virhuman.testsdk.net.ApiConfig.POSTS_URL + "/author/" + authorId + "/images")
                        .get()
                        .addHeader("Authorization", "Bearer " + token);
                Request req = rb.build();
                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                if (!resp.isSuccessful()) {
                    android.util.Log.w(TAG, "fetchAuthorImages failed: code=" + resp.code());
                    return;
                }
                String body = resp.body() != null ? resp.body().string() : null;
                if (body == null)
                    return;
                final org.json.JSONObject root = new org.json.JSONObject(body);
                final org.json.JSONArray data = root.optJSONArray("data");
                runOnUiThread(() -> {
                    try {
                        albumContainer.removeAllViews();
                        if (data == null || data.length() == 0) {
                            android.widget.TextView tvEmpty = new android.widget.TextView(MyHomeActivity.this);
                            tvEmpty.setText("相册为空");
                            tvEmpty.setTextColor(getResources().getColor(R.color.home_text_secondary));
                            tvEmpty.setPadding(8, 8, 8, 8);
                            albumContainer.addView(tvEmpty);
                            return;
                        }
                        // create a simple grid: 3 columns
                        int cols = 3;
                        int idx = 0;
                        android.widget.LinearLayout row = null;
                        authorImages.clear();
                        for (int i = 0; i < data.length(); i++) {
                            String url = data.optString(i, null);
                            if (url == null || url.trim().isEmpty())
                                continue;
                            authorImages.add(url);
                            if (idx % cols == 0) {
                                row = new android.widget.LinearLayout(MyHomeActivity.this);
                                row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                                albumContainer.addView(row);
                            }
                            android.widget.ImageView iv = new android.widget.ImageView(MyHomeActivity.this);
                            float density = getResources().getDisplayMetrics().density;
                            int size = (int) (110 * density);
                            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                                    size, size);
                            lp.setMargins((int) (6 * density), (int) (6 * density), (int) (6 * density),
                                    (int) (6 * density));
                            iv.setLayoutParams(lp);
                            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                            final int clickIndex = authorImages.size() - 1;
                            // load with Glide for caching and reliability
                            try {
                                Glide.with(MyHomeActivity.this).load(url).into(iv);
                            } catch (Exception ignored) {
                                // fallback to async loader
                                loadImageAsync(url, iv);
                            }
                            // open viewer on click
                            iv.setOnClickListener(v -> {
                                try {
                                    showImageViewer(authorImages, clickIndex);
                                } catch (Exception ignored) {
                                }
                            });
                            if (row != null)
                                row.addView(iv);
                            idx++;
                        }
                    } catch (Exception e) {
                        android.util.Log.e(TAG, "fetchAuthorImages UI update failed", e);
                    }
                });
            } catch (Throwable t) {
                android.util.Log.e(TAG, "fetchAuthorImages exception", t);
            }
        }).start();
    }

    private void populateAudioDuration(String url, TextView tv) {
        if (url == null || tv == null)
            return;
        new Thread(() -> {
            try {
                android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                try {
                    // try network-friendly setDataSource
                    mmr.setDataSource(url, new java.util.HashMap<String, String>());
                } catch (Exception e) {
                    try {
                        mmr.setDataSource(url);
                    } catch (Exception ignored) {
                    }
                }
                String dur = null;
                try {
                    dur = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                } catch (Exception ignored) {
                }
                try {
                    mmr.release();
                } catch (Exception ignored) {
                }
                if (dur != null) {
                    try {
                        final int ms = Integer.parseInt(dur);
                        final int s = ms / 1000;
                        final String txt = String.format("%02d:%02d", s / 60, s % 60);
                        runOnUiThread(() -> {
                            try {
                                tv.setText(txt);
                            } catch (Exception ignored) {
                            }
                        });
                    } catch (NumberFormatException ignored) {
                    }
                }
            } catch (Throwable t) {
                // ignore
            }
        }).start();
    }

    /**
     * Show a full-screen image viewer dialog for the provided urls, starting at
     * index.
     */
    private void showImageViewer(java.util.List<String> urls, int startIndex) {
        if (urls == null || urls.isEmpty())
            return;
        final int size = urls.size();
        int start = Math.max(0, Math.min(startIndex, size - 1));

        android.app.Dialog dialog = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout container = new FrameLayout(this);
        container.setBackgroundColor(0xFF000000);

        ImageView imageView = new ImageView(this);
        imageView.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);

        ImageButton btnClose = new ImageButton(this);
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(
                (int) (48 * getResources().getDisplayMetrics().density),
                (int) (48 * getResources().getDisplayMetrics().density));
        closeLp.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
        closeLp.setMargins(0, (int) (18 * getResources().getDisplayMetrics().density),
                (int) (12 * getResources().getDisplayMetrics().density), 0);
        btnClose.setLayoutParams(closeLp);
        try {
            btnClose.setBackgroundResource(android.R.color.transparent);
        } catch (Exception ignored) {
        }
        btnClose.setImageResource(R.drawable.ic_close);

        ImageButton btnPrev = new ImageButton(this);
        ImageButton btnNext = new ImageButton(this);
        int navSize = (int) (56 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams navPrevLp = new FrameLayout.LayoutParams(navSize, navSize);
        navPrevLp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START;
        navPrevLp.setMargins((int) (8 * getResources().getDisplayMetrics().density), 0, 0, 0);
        btnPrev.setLayoutParams(navPrevLp);
        try {
            btnPrev.setBackgroundResource(android.R.color.transparent);
        } catch (Exception ignored) {
        }
        btnPrev.setImageResource(R.drawable.ic_skip_previous);

        FrameLayout.LayoutParams navNextLp = new FrameLayout.LayoutParams(navSize, navSize);
        navNextLp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END;
        navNextLp.setMargins(0, 0, (int) (8 * getResources().getDisplayMetrics().density), 0);
        btnNext.setLayoutParams(navNextLp);
        try {
            btnNext.setBackgroundResource(android.R.color.transparent);
        } catch (Exception ignored) {
        }
        btnNext.setImageResource(R.drawable.ic_skip_next);

        container.addView(imageView);
        container.addView(btnPrev);
        container.addView(btnNext);
        container.addView(btnClose);

        final int[] idx = new int[] { start };
        Runnable loadAt = () -> {
            try {
                String u = urls.get(idx[0]);
                Glide.with(MyHomeActivity.this).load(u).into(imageView);
            } catch (Exception ignored) {
            }
        };
        loadAt.run();

        btnPrev.setOnClickListener(v -> {
            idx[0] = (idx[0] - 1 + size) % size;
            loadAt.run();
        });
        btnNext.setOnClickListener(v -> {
            idx[0] = (idx[0] + 1) % size;
            loadAt.run();
        });
        btnClose.setOnClickListener(v -> dialog.dismiss());

        // Dismiss on background tap
        container.setOnClickListener(v -> dialog.dismiss());
        // Prevent clicks on image from dismissing (so user can tap to close by tapping
        // background)
        imageView.setOnClickListener(v -> {
        });

        dialog.setContentView(container);
        dialog.show();
    }

    private void fetchLikedPosts() {
        final android.widget.LinearLayout likesContainer = findViewById(R.id.content_likes);
        if (likesContainer == null)
            return;
        new Thread(() -> {
            try {
                android.content.SharedPreferences sp = getSharedPreferences("posts_prefs", Context.MODE_PRIVATE);
                Set<String> likedSet = sp.getStringSet("liked_posts", new java.util.HashSet<>());
                if (likedSet == null || likedSet.isEmpty()) {
                    runOnUiThread(() -> {
                        likesContainer.removeAllViews();
                        android.widget.TextView tvEmpty = new android.widget.TextView(MyHomeActivity.this);
                        tvEmpty.setText("暂无喜欢的帖子");
                        tvEmpty.setTextColor(getResources().getColor(R.color.home_text_secondary));
                        tvEmpty.setPadding(16, 16, 16, 16);
                        likesContainer.addView(tvEmpty);
                    });
                    return;
                }
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                final java.util.List<org.json.JSONObject> likedPosts = new java.util.ArrayList<>();
                for (String postIdStr : likedSet) {
                    try {
                        Request req = new Request.Builder()
                                .url(com.virhuman.testsdk.net.ApiConfig.POSTS_URL + "/" + postIdStr)
                                .get()
                                .build();
                        if (token != null && !token.trim().isEmpty()) {
                            req = req.newBuilder().addHeader("Authorization", "Bearer " + token).build();
                        }
                        Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                        if (resp.isSuccessful()) {
                            String body = resp.body() != null ? resp.body().string() : null;
                            if (body != null) {
                                org.json.JSONObject postObj = new org.json.JSONObject(body);
                                org.json.JSONObject data = postObj.optJSONObject("data");
                                if (data != null) {
                                    likedPosts.add(data);
                                }
                            }
                        }
                        try {
                            resp.close();
                        } catch (Exception ignored) {
                        }
                    } catch (Exception e) {
                        android.util.Log.w(TAG, "fetchLikedPosts: failed to fetch post " + postIdStr, e);
                    }
                }
                runOnUiThread(() -> {
                    try {
                        likesContainer.removeAllViews();
                        if (likedPosts.isEmpty()) {
                            android.widget.TextView tvEmpty = new android.widget.TextView(MyHomeActivity.this);
                            tvEmpty.setText("暂无喜欢的帖子");
                            tvEmpty.setTextColor(getResources().getColor(R.color.home_text_secondary));
                            tvEmpty.setPadding(16, 16, 16, 16);
                            likesContainer.addView(tvEmpty);
                            return;
                        }
                        renderPostCards(likesContainer, likedPosts);
                    } catch (Exception e) {
                        android.util.Log.e(TAG, "fetchLikedPosts UI update failed", e);
                    }
                });
            } catch (Exception e) {
                android.util.Log.e(TAG, "fetchLikedPosts exception", e);
            }
        }).start();
    }

    /**
     * Fetch collected post ids for a user and display them in the likes tab.
     */
    private void fetchUserCollectedPostIds(int userId) {
        final android.widget.LinearLayout likesContainer = findViewById(R.id.content_likes);
        if (likesContainer == null)
            return;
        new Thread(() -> {
            try {
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                if (token == null || token.trim().isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "请先登录后查看收藏", Toast.LENGTH_SHORT).show());
                    android.util.Log.w(TAG, "fetchUserCollectedPostIds aborted: missing token");
                    return;
                }
                Request req = new Request.Builder()
                        .url(String.format(com.virhuman.testsdk.net.ApiConfig.COLLECTS_BY_USER_URL, userId))
                        .get()
                        .addHeader("Authorization", "Bearer " + token)
                        .build();
                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                if (!resp.isSuccessful()) {
                    android.util.Log.w(TAG, "fetchUserCollectedPostIds failed: code=" + resp.code());
                    return;
                }
                String body = resp.body() != null ? resp.body().string() : null;
                if (body == null)
                    return;
                final org.json.JSONObject root = new org.json.JSONObject(body);
                final org.json.JSONArray data = root.optJSONArray("data");
                runOnUiThread(() -> {
                    try {
                        likesContainer.removeAllViews();
                        if (data == null || data.length() == 0) {
                            android.widget.TextView tvEmpty = new android.widget.TextView(MyHomeActivity.this);
                            tvEmpty.setText("暂无收藏的帖子");
                            tvEmpty.setTextColor(getResources().getColor(R.color.home_text_secondary));
                            tvEmpty.setPadding(8, 8, 8, 8);
                            likesContainer.addView(tvEmpty);
                            return;
                        }
                        // For each collected item, render post similarly to fetchAuthorPosts
                        for (int i = 0; i < data.length(); i++) {
                            org.json.JSONObject collectItem = data.optJSONObject(i);
                            if (collectItem == null)
                                continue;
                            org.json.JSONObject postObj = collectItem.optJSONObject("post");
                            int postId = collectItem.optInt("postId", -1);
                            if (postObj == null) {
                                // fallback: skip if no post object
                                continue;
                            }
                            // Build a card-like item optimized for readability (avatar + title + snippet +
                            // time)
                            android.widget.FrameLayout card = new android.widget.FrameLayout(MyHomeActivity.this);
                            android.widget.FrameLayout.LayoutParams cardLp = new android.widget.FrameLayout.LayoutParams(
                                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
                            cardLp.setMargins((int) (12 * getResources().getDisplayMetrics().density),
                                    (int) (8 * getResources().getDisplayMetrics().density),
                                    (int) (12 * getResources().getDisplayMetrics().density), 0);
                            card.setLayoutParams(cardLp);
                            card.setBackgroundColor(getResources().getColor(android.R.color.transparent));
                            // (audio row will be added directly into `middle` below the post
                            // text/thumbnails)

                            android.widget.LinearLayout item = new android.widget.LinearLayout(MyHomeActivity.this);
                            item.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                            int pad = (int) (12 * getResources().getDisplayMetrics().density);
                            item.setPadding(pad, pad, pad, pad);
                            item.setBackgroundResource(R.drawable.bg_profile_card); // card background resource exists
                                                                                    // in project
                            item.setClickable(true);
                            item.setFocusable(true);

                            // Avatar
                            android.widget.ImageView avatar = new android.widget.ImageView(MyHomeActivity.this);
                            int avSize = (int) (56 * getResources().getDisplayMetrics().density);
                            android.widget.LinearLayout.LayoutParams avLp = new android.widget.LinearLayout.LayoutParams(
                                    avSize, avSize);
                            avLp.setMargins(0, 0, (int) (12 * getResources().getDisplayMetrics().density), 0);
                            avatar.setLayoutParams(avLp);
                            avatar.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                            avatar.setImageResource(R.drawable.laoren1);
                            // try load author avatar
                            try {
                                org.json.JSONObject author = postObj.optJSONObject("author");
                                if (author != null) {
                                    String avat = author.optString("avatar", null);
                                    if (avat != null && !avat.trim().isEmpty()) {
                                        try {
                                            Glide.with(MyHomeActivity.this).load(avat).circleCrop().into(avatar);
                                        } catch (Exception e) {
                                            loadImageAsync(avat, avatar);
                                        }
                                    }
                                }
                            } catch (Exception ignored) {
                            }

                            item.addView(avatar);

                            // Middle content (title + snippet)
                            android.widget.LinearLayout middle = new android.widget.LinearLayout(MyHomeActivity.this);
                            middle.setOrientation(android.widget.LinearLayout.VERTICAL);
                            android.widget.LinearLayout.LayoutParams middleLp = new android.widget.LinearLayout.LayoutParams(
                                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                            middle.setLayoutParams(middleLp);

                            android.widget.TextView tvTitle = new android.widget.TextView(MyHomeActivity.this);
                            // Display the author's name (realname preferred, fallback to username)
                            String authorName = null;
                            try {
                                org.json.JSONObject author = postObj.optJSONObject("author");
                                if (author != null) {
                                    authorName = author.optString("realname", null);
                                    if (authorName == null || authorName.trim().isEmpty()) {
                                        authorName = author.optString("username", null);
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                            if (authorName == null || authorName.trim().isEmpty()) {
                                authorName = "匿名用户";
                            }
                            tvTitle.setText(authorName);
                            tvTitle.setTextSize(16);
                            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                            tvTitle.setTextColor(getResources().getColor(R.color.home_text_primary));
                            tvTitle.setMaxLines(1);
                            tvTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
                            middle.addView(tvTitle);

                            android.widget.TextView tvSnippet = new android.widget.TextView(MyHomeActivity.this);
                            String contentText = postObj.optString("content", "");
                            tvSnippet.setText(contentText);
                            tvSnippet.setTextSize(14);
                            tvSnippet.setTextColor(getResources().getColor(R.color.home_text_secondary));
                            tvSnippet.setMaxLines(2);
                            tvSnippet.setEllipsize(android.text.TextUtils.TruncateAt.END);
                            middle.addView(tvSnippet);

                            // If images exist, show a small thumbnail strip under snippet
                            try {
                                String imgs = postObj.optString("images", "");
                                if (imgs != null && !imgs.trim().isEmpty() && !"null".equals(imgs)) {
                                    String[] urls = imgs.split(",");
                                    android.widget.LinearLayout thumbRow = new android.widget.LinearLayout(
                                            MyHomeActivity.this);
                                    thumbRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                                    int show = Math.min(3, urls.length);
                                    float d = getResources().getDisplayMetrics().density;
                                    for (int k = 0; k < show; k++) {
                                        String uu = urls[k].trim();
                                        if (uu.isEmpty())
                                            continue;
                                        android.widget.ImageView tiv = new android.widget.ImageView(
                                                MyHomeActivity.this);
                                        int tp = (int) (60 * d);
                                        android.widget.LinearLayout.LayoutParams tlp = new android.widget.LinearLayout.LayoutParams(
                                                tp, tp);
                                        tlp.setMargins(0, (int) (6 * d), (int) (6 * d), 0);
                                        tiv.setLayoutParams(tlp);
                                        tiv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                                        try {
                                            Glide.with(MyHomeActivity.this).load(uu).into(tiv);
                                        } catch (Exception e) {
                                            loadImageAsync(uu, tiv);
                                        }
                                        final int clickIndex = k;
                                        final java.util.List<String> imgsList = new java.util.ArrayList<>();
                                        for (String s : urls) {
                                            if (s != null && !s.trim().isEmpty())
                                                imgsList.add(normalizeImageUrl(s.trim()));
                                        }
                                        tiv.setOnClickListener(v -> {
                                            try {
                                                showImageViewer(imgsList, clickIndex);
                                            } catch (Exception ignored) {
                                            }
                                        });
                                        thumbRow.addView(tiv);
                                    }
                                    middle.addView(thumbRow);
                                }
                            } catch (Exception ignored) {
                            }

                            // If audio exists, add an audio player row similar to FeaturesActivity
                            try {
                                String audioUrl = postObj.optString("audioUrl", null);
                                if (audioUrl != null && !audioUrl.trim().isEmpty() && !"null".equals(audioUrl)) {
                                    final String audioUrlFinal = normalizeImageUrl(audioUrl.trim());
                                    android.widget.LinearLayout audioRow = new android.widget.LinearLayout(
                                            MyHomeActivity.this);
                                    audioRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                                    android.widget.LinearLayout.LayoutParams aLp = new android.widget.LinearLayout.LayoutParams(
                                            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                                            (int) (56 * getResources().getDisplayMetrics().density));
                                    aLp.setMargins(0, (int) (6 * getResources().getDisplayMetrics().density), 0, 0);
                                    audioRow.setLayoutParams(aLp);
                                    audioRow.setPadding((int) (8 * getResources().getDisplayMetrics().density),
                                            (int) (10 * getResources().getDisplayMetrics().density),
                                            (int) (8 * getResources().getDisplayMetrics().density),
                                            (int) (10 * getResources().getDisplayMetrics().density));
                                    audioRow.setBackgroundResource(R.drawable.bg_profile_card);
                                    audioRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

                                    ImageButton playBtn = new ImageButton(MyHomeActivity.this);
                                    int btnSize = (int) (36 * getResources().getDisplayMetrics().density);
                                    android.widget.LinearLayout.LayoutParams pbLp = new android.widget.LinearLayout.LayoutParams(
                                            btnSize, btnSize);
                                    pbLp.setMargins(0, 0, (int) (8 * getResources().getDisplayMetrics().density), 0);
                                    pbLp.gravity = android.view.Gravity.CENTER_VERTICAL;
                                    playBtn.setLayoutParams(pbLp);
                                    playBtn.setBackgroundResource(android.R.color.transparent);
                                    playBtn.setImageResource(R.drawable.ic_play);
                                    playBtn.setTag("audio_play_btn");

                                    com.virhuman.testsdk.ui.WaveformView waveform = new com.virhuman.testsdk.ui.WaveformView(
                                            MyHomeActivity.this);
                                    // waveform: shorter vertically but wider horizontally; center vertically
                                    float d = getResources().getDisplayMetrics().density;
                                    int waveformHeight = (int) (56 * d);
                                    android.widget.LinearLayout.LayoutParams wfLp = new android.widget.LinearLayout.LayoutParams(
                                            0, waveformHeight, 3f);
                                    wfLp.gravity = android.view.Gravity.CENTER_VERTICAL;
                                    waveform.setLayoutParams(wfLp);
                                    waveform.setMax(0);
                                    waveform.setProgress(0);
                                    waveform.setSeedFromString(audioUrlFinal);
                                    // moderate bar count for the available width
                                    waveform.setBarCount(48);

                                    TextView tvDur = new TextView(MyHomeActivity.this);
                                    tvDur.setText("00:00");
                                    tvDur.setTextSize(12);
                                    tvDur.setTextColor(getResources().getColor(R.color.profile_text_subtle));
                                    android.widget.LinearLayout.LayoutParams durLp = new android.widget.LinearLayout.LayoutParams(
                                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
                                    durLp.setMargins((int) (6 * getResources().getDisplayMetrics().density), 0, 0, 0);
                                    durLp.gravity = android.view.Gravity.CENTER_VERTICAL;
                                    tvDur.setLayoutParams(durLp);

                                    audioRow.addView(playBtn);
                                    audioRow.addView(waveform);
                                    audioRow.addView(tvDur);
                                    // add audio row directly under the post text/thumbnails
                                    middle.addView(audioRow);
                                    // prefill duration asynchronously
                                    populateAudioDuration(audioUrlFinal, tvDur);

                                    // Playback logic
                                    playBtn.setOnClickListener(v -> {
                                        try {
                                            // If this card is already playing, toggle pause/resume
                                            if (currentAudioPlayingCard == card && currentAudioPlayer != null
                                                    && currentAudioPlayer.isPlaying()) {
                                                currentAudioPlayer.pause();
                                                currentAudioIsPlaying = false;
                                                playBtn.setImageResource(R.drawable.ic_play);
                                                return;
                                            }
                                            // Stop any existing audio
                                            stopCurrentAudio();

                                            // Start new player
                                            currentAudioPlayer = new MediaPlayer();
                                            currentAudioPlayingCard = card;
                                            currentAudioIsPlaying = false;
                                            currentAudioPlayer.setDataSource(audioUrlFinal);
                                            currentAudioPlayer.setOnPreparedListener(mp -> {
                                                try {
                                                    mp.start();
                                                    currentAudioIsPlaying = true;
                                                    playBtn.setImageResource(R.drawable.ic_pause);
                                                    int total = mp.getDuration();
                                                    if (total > 0) {
                                                        waveform.setMax(total);
                                                        int s = total / 1000;
                                                        tvDur.setText(String.format("%02d:%02d", s / 60, s % 60));
                                                    }
                                                    // progress updater
                                                    audioProgressHandler = new Handler(Looper.getMainLooper());
                                                    audioProgressRunnable = new Runnable() {
                                                        @Override
                                                        public void run() {
                                                            try {
                                                                if (currentAudioPlayer != null
                                                                        && currentAudioPlayer.isPlaying()
                                                                        && currentAudioPlayingCard == card) {
                                                                    int cur = currentAudioPlayer.getCurrentPosition();
                                                                    waveform.setProgress(cur);
                                                                    audioProgressHandler.postDelayed(this, 500);
                                                                }
                                                            } catch (Exception ignored) {
                                                            }
                                                        }
                                                    };
                                                    if (audioProgressHandler != null && audioProgressRunnable != null)
                                                        audioProgressHandler.postDelayed(audioProgressRunnable, 500);
                                                } catch (Exception ignored) {
                                                }
                                            });
                                            currentAudioPlayer.setOnCompletionListener(mp -> {
                                                try {
                                                    mp.release();
                                                } catch (Exception ignored) {
                                                }
                                                currentAudioPlayer = null;
                                                currentAudioIsPlaying = false;
                                                currentAudioPlayingCard = null;
                                                playBtn.setImageResource(R.drawable.ic_play);
                                                if (audioProgressHandler != null && audioProgressRunnable != null) {
                                                    try {
                                                        audioProgressHandler.removeCallbacks(audioProgressRunnable);
                                                    } catch (Exception ignored) {
                                                    }
                                                }
                                                waveform.setProgress(0);
                                            });
                                            currentAudioPlayer.prepareAsync();
                                        } catch (Exception e) {
                                            e.printStackTrace();
                                            Toast.makeText(MyHomeActivity.this, "音频播放失败", Toast.LENGTH_SHORT).show();
                                        }
                                    });

                                    // Waveform drag/seek listener
                                    waveform.setOnProgressChangeListener(progress -> {
                                        try {
                                            if (currentAudioPlayer != null && currentAudioPlayingCard == card) {
                                                int duration = currentAudioPlayer.getDuration();
                                                int seekTo = (int) (duration * progress);
                                                try {
                                                    currentAudioPlayer.seekTo(seekTo);
                                                } catch (Exception ignored) {
                                                }
                                            }
                                        } catch (Exception ignored) {
                                        }
                                    });
                                }
                            } catch (Exception ignored) {
                            }

                            item.addView(middle);

                            // Right column: time
                            android.widget.LinearLayout rightCol = new android.widget.LinearLayout(MyHomeActivity.this);
                            rightCol.setOrientation(android.widget.LinearLayout.VERTICAL);
                            rightCol.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT));
                            rightCol.setGravity(android.view.Gravity.TOP | android.view.Gravity.END);
                            android.widget.TextView tvTime = new android.widget.TextView(MyHomeActivity.this);
                            String createTime = postObj.optString("createTime", "");
                            tvTime.setText(createTime.isEmpty() ? "" : createTime.replace('T', ' '));
                            tvTime.setTextSize(12);
                            tvTime.setTextColor(getResources().getColor(android.R.color.darker_gray));
                            rightCol.addView(tvTime);

                            item.addView(rightCol);

                            // click opens comments/details
                            final int fid = postId > 0 ? postId : postObj.optInt("id", -1);
                            item.setOnClickListener(v -> {
                                if (fid > 0) {
                                    try {
                                        showCommentsDialog(fid);
                                    } catch (Exception ignored) {
                                    }
                                }
                            });

                            card.addView(item);
                            // audioRow was already added into `middle` if present
                            likesContainer.addView(card);
                        }
                    } catch (Exception e) {
                        android.util.Log.e(TAG, "fetchUserCollectedPostIds UI update failed", e);
                    }
                });
            } catch (Throwable t) {
                android.util.Log.e(TAG, "fetchUserCollectedPostIds exception", t);
            }
        }).start();
    }

    private void fetchCommentsForPost(int postId, android.widget.LinearLayout commentsContainer) {
        if (commentsContainer == null)
            return;
        new Thread(() -> {
            try {
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                if (token == null || token.trim().isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "请先登录后查看评论", Toast.LENGTH_SHORT).show());
                    Log.w(TAG, "fetchCommentsForPost aborted: missing token");
                    return;
                }
                Request.Builder rb = new Request.Builder()
                        .url(String.format(com.virhuman.testsdk.net.ApiConfig.COMMENTS_BY_POST_URL, postId))
                        .get()
                        .addHeader("Authorization", "Bearer " + token);
                Request req = rb.build();
                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                if (!resp.isSuccessful()) {
                    Log.w(TAG, "fetchCommentsForPost failed: code=" + resp.code());
                    String errBody = resp.body() != null ? resp.body().string() : null;
                    Log.w(TAG, "fetchCommentsForPost respBody: " + errBody);
                    return;
                }
                String body = resp.body() != null ? resp.body().string() : null;
                Log.d(TAG, "fetchCommentsForPost resp: " + body);
                if (body == null)
                    return;
                final org.json.JSONObject root = new org.json.JSONObject(body);
                final org.json.JSONArray data = root.optJSONArray("data");
                runOnUiThread(() -> {
                    try {
                        commentsContainer.removeAllViews();
                        if (data == null || data.length() == 0) {
                            // optional: show empty placeholder
                            return;
                        }
                        for (int i = 0; i < data.length(); i++) {
                            org.json.JSONObject c = data.optJSONObject(i);
                            if (c == null)
                                continue;
                            org.json.JSONObject user = c.optJSONObject("user");
                            String username = user != null ? user.optString("username", "匿名") : "匿名";
                            String avatarUrl = user != null ? user.optString("avatar", null) : null;
                            String content = c.optString("content", "");
                            String createTime = c.optString("createTime", "");

                            android.widget.LinearLayout row = new android.widget.LinearLayout(MyHomeActivity.this);
                            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                            row.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
                            int pad = (int) (8 * getResources().getDisplayMetrics().density);
                            row.setPadding(pad, pad, pad, pad);

                            android.widget.ImageView ivAvatar = new android.widget.ImageView(MyHomeActivity.this);
                            int avSize = (int) (36 * getResources().getDisplayMetrics().density);
                            android.widget.LinearLayout.LayoutParams avLp = new android.widget.LinearLayout.LayoutParams(
                                    avSize, avSize);
                            avLp.setMargins(0, 0, (int) (8 * getResources().getDisplayMetrics().density), 0);
                            ivAvatar.setLayoutParams(avLp);
                            ivAvatar.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                            if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
                                try {
                                    Glide.with(MyHomeActivity.this).load(avatarUrl).apply(new RequestOptions()
                                            .circleCrop().placeholder(R.drawable.laoren1).error(R.drawable.laoren1))
                                            .into(ivAvatar);
                                } catch (Exception ignored) {
                                    ivAvatar.setImageResource(R.drawable.laoren1);
                                }
                            } else {
                                ivAvatar.setImageResource(R.drawable.laoren1);
                            }

                            android.widget.LinearLayout textCol = new android.widget.LinearLayout(MyHomeActivity.this);
                            textCol.setOrientation(android.widget.LinearLayout.VERTICAL);
                            textCol.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                            android.widget.TextView tvHeader = new android.widget.TextView(MyHomeActivity.this);
                            tvHeader.setText(
                                    username + " · " + (createTime.isEmpty() ? "" : createTime.replace('T', ' ')));
                            tvHeader.setTextSize(12);
                            tvHeader.setTextColor(getResources().getColor(android.R.color.darker_gray));

                            android.widget.TextView tvContent = new android.widget.TextView(MyHomeActivity.this);
                            tvContent.setText(content);
                            tvContent.setTextSize(14);
                            tvContent.setTextColor(getResources().getColor(android.R.color.black));
                            tvContent.setPadding(0, (int) (4 * getResources().getDisplayMetrics().density), 0, 0);

                            textCol.addView(tvHeader);
                            textCol.addView(tvContent);

                            row.addView(ivAvatar);
                            row.addView(textCol);
                            commentsContainer.addView(row);
                        }
                    } catch (Exception ignored) {
                    }
                });
            } catch (Throwable t) {
                Log.e(TAG, "fetchCommentsForPost exception", t);
            }
        }).start();
    }

    private void postComment(int postId, String content, android.widget.LinearLayout commentsContainer,
            Runnable onSuccess) {
        if (content == null || content.trim().isEmpty())
            return;
        new Thread(() -> {
            try {
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(MyHomeActivity.this);
                if (token == null || token.trim().isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "请先登录后评论", Toast.LENGTH_SHORT).show());
                    return;
                }
                int userId = com.virhuman.testsdk.utils.AuthStore.getUserId(MyHomeActivity.this);
                if (userId <= 0) {
                    runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "请先登录后评论", Toast.LENGTH_SHORT).show());
                    return;
                }
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("postId", postId);
                body.put("userId", userId);
                body.put("content", content);

                RequestBody rb = RequestBody.create(MediaType.parse("application/json; charset=utf-8"),
                        body.toString());
                Request.Builder rbb = new Request.Builder()
                        .url(com.virhuman.testsdk.net.ApiConfig.COMMENTS_URL)
                        .post(rb);
                // token is already validated above, add header
                rbb.addHeader("Authorization", "Bearer " + token);
                Request req = rbb.build();
                com.virhuman.testsdk.net.ApiClient.get().newCall(req).enqueue(new Callback() {
                    @Override
                    public void onFailure(Call call, IOException e) {
                        Log.e(TAG, "postComment failed", e);
                        runOnUiThread(() -> Toast
                                .makeText(MyHomeActivity.this, "评论失败: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                    }

                    @Override
                    public void onResponse(Call call, Response response) throws IOException {
                        final String resp = response.body() != null ? response.body().string() : null;
                        Log.d(TAG, "postComment resp code=" + response.code() + " body=" + resp);
                        if (response.isSuccessful()) {
                            try {
                                final org.json.JSONObject root = resp != null ? new org.json.JSONObject(resp) : null;
                                final org.json.JSONObject dataObj = root != null ? root.optJSONObject("data") : null;
                                runOnUiThread(() -> {
                                    Toast.makeText(MyHomeActivity.this, "评论已发布", Toast.LENGTH_SHORT).show();
                                    if (dataObj != null) {
                                        // append returned comment directly to container
                                        appendCommentJSONObject(dataObj, commentsContainer);
                                    } else {
                                        // fallback to full refresh
                                        fetchCommentsForPost(postId, commentsContainer);
                                    }
                                    if (onSuccess != null)
                                        onSuccess.run();
                                });
                            } catch (Exception e) {
                                Log.e(TAG, "postComment parse exception", e);
                                runOnUiThread(() -> {
                                    // fallback refresh
                                    fetchCommentsForPost(postId, commentsContainer);
                                    if (onSuccess != null)
                                        onSuccess.run();
                                });
                            }
                        } else {
                            runOnUiThread(() -> Toast.makeText(MyHomeActivity.this, "发布失败: " + resp, Toast.LENGTH_LONG)
                                    .show());
                        }
                    }
                });
            } catch (Throwable t) {
                Log.e(TAG, "postComment exception", t);
            }
        }).start();
    }

    /**
     * Append a single comment JSON object to commentsContainer.
     * Expected shape: { id, postId, userId, user: { username, avatar }, content,
     * status, createTime }
     */
    private void appendCommentJSONObject(org.json.JSONObject c, android.widget.LinearLayout commentsContainer) {
        if (c == null || commentsContainer == null)
            return;
        try {
            org.json.JSONObject user = c.optJSONObject("user");
            String username = user != null ? user.optString("username", "匿名") : "匿名";
            String avatar = user != null ? user.optString("avatar", null) : null;
            String content = c.optString("content", "");
            int status = c.optInt("status", 1);
            String createTime = c.optString("createTime", "");

            android.widget.LinearLayout row = new android.widget.LinearLayout(MyHomeActivity.this);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setLayoutParams(
                    new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));
            int pad = (int) (6 * getResources().getDisplayMetrics().density);
            row.setPadding(pad, pad, pad, pad);

            // avatar
            android.widget.ImageView iv = new android.widget.ImageView(MyHomeActivity.this);
            int avSize = (int) (36 * getResources().getDisplayMetrics().density);
            android.widget.LinearLayout.LayoutParams ivLp = new android.widget.LinearLayout.LayoutParams(avSize,
                    avSize);
            ivLp.setMargins(0, 0, (int) (8 * getResources().getDisplayMetrics().density), 0);
            iv.setLayoutParams(ivLp);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            if (avatar != null && !avatar.trim().isEmpty()) {
                try {
                    Glide.with(this).load(avatar).apply(
                            new RequestOptions().circleCrop().placeholder(R.drawable.laoren1).error(R.drawable.laoren1))
                            .into(iv);
                } catch (Exception ignored) {
                    iv.setImageResource(R.drawable.laoren1);
                }
            } else {
                iv.setImageResource(R.drawable.laoren1);
            }

            android.widget.LinearLayout right = new android.widget.LinearLayout(MyHomeActivity.this);
            right.setOrientation(android.widget.LinearLayout.VERTICAL);
            right.setLayoutParams(
                    new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

            android.widget.TextView tvHeader = new android.widget.TextView(MyHomeActivity.this);
            tvHeader.setText(username + (createTime.isEmpty() ? "" : (" · " + createTime.replace('T', ' '))));
            tvHeader.setTextSize(12);
            tvHeader.setTextColor(getResources().getColor(android.R.color.darker_gray));

            android.widget.TextView tvContent = new android.widget.TextView(MyHomeActivity.this);
            tvContent.setText(content);
            tvContent.setTextSize(14);
            tvContent.setTextColor(getResources().getColor(android.R.color.black));
            tvContent.setPadding(0, (int) (4 * getResources().getDisplayMetrics().density), 0, 0);

            // status handling: if not approved, gray text or add label
            if (status == 0) {
                tvContent.setAlpha(0.6f);
                tvHeader.setAlpha(0.6f);
            }

            right.addView(tvHeader);
            right.addView(tvContent);

            row.addView(iv);
            row.addView(right);

            // append to container
            commentsContainer.addView(row, 0); // add at top
        } catch (Exception e) {
            Log.w(TAG, "appendCommentJSONObject failed", e);
        }
    }

    private void fetchAndApplyUserInfo() {
        try {
            String token = AuthStore.getToken(this);
            if (token == null || token.trim().isEmpty())
                return;

            UserApi.getUserInfo(this, new UserApi.UserInfoCallback() {
                @Override
                public void onSuccess(UserApi.UserInfoResponse response) {
                    if (response == null || response.data == null)
                        return;
                    resolvedUserId = response.data.id;
                    final String bio = response.data.realname;
                    final String username = response.data.username;
                    final String avatarUrl = response.data.avatar;
                    runOnUiThread(() -> {
                        try {
                            TextView tvName = findViewById(R.id.profile_name);
                            TextView tvBio = findViewById(R.id.profile_bio);
                            ImageView ivAvatar = findViewById(R.id.profile_avatar);
                            if (username != null && !username.trim().isEmpty() && tvName != null) {
                                tvName.setText(username);
                            }
                            if (bio != null && !bio.trim().isEmpty() && tvBio != null) {
                                tvBio.setText(bio);
                            }
                            if (avatarUrl != null && !avatarUrl.trim().isEmpty() && ivAvatar != null) {
                                try {
                                    Glide.with(MyHomeActivity.this)
                                            .load(avatarUrl)
                                            .apply(new RequestOptions().circleCrop().placeholder(R.drawable.laoren1)
                                                    .error(R.drawable.laoren1))
                                            .into(ivAvatar);
                                } catch (Exception ignored) {
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    });
                }

                @Override
                public void onFailure(String errorMessage, Throwable t) {
                    // ignore
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private void fetchUserProfileData(int userId) {
        String token = AuthStore.getToken(this);
        if (token == null || token.trim().isEmpty()) {
            fetchAuthorPosts(userId);
            return;
        }

        com.virhuman.testsdk.net.UserApi.getUserProfile(this, userId,
                new com.virhuman.testsdk.net.UserApi.UserInfoCallback() {
                    @Override
                    public void onSuccess(com.virhuman.testsdk.net.UserApi.UserInfoResponse response) {
                        if (response == null || response.data == null) {
                            fetchAuthorPosts(userId);
                            return;
                        }
                        resolvedUserId = response.data.id;
                        applyUserProfile(response.data);
                        fetchPostsFromProfile(response.data);
                    }

                    @Override
                    public void onFailure(String errorMessage, Throwable t) {
                        Log.w(TAG, "fetchUserProfileData failed: " + errorMessage);
                        fetchAuthorPosts(userId);
                    }
                });
    }

    private void applyUserProfile(com.virhuman.testsdk.net.UserApi.UserInfoResponse.UserData data) {
        if (data == null)
            return;
        final String bio = data.realname;
        final String username = data.username;
        final String avatarUrl = data.avatar;
        runOnUiThread(() -> {
            try {
                TextView tvName = findViewById(R.id.profile_name);
                TextView tvBio = findViewById(R.id.profile_bio);
                ImageView ivAvatar = findViewById(R.id.profile_avatar);
                if (username != null && !username.trim().isEmpty() && tvName != null) {
                    tvName.setText(username);
                }
                if (bio != null && !bio.trim().isEmpty() && tvBio != null) {
                    tvBio.setText(bio);
                }
                if (avatarUrl != null && !avatarUrl.trim().isEmpty() && ivAvatar != null) {
                    try {
                        Glide.with(MyHomeActivity.this)
                                .load(avatarUrl)
                                .apply(new RequestOptions().circleCrop().placeholder(R.drawable.laoren1)
                                        .error(R.drawable.laoren1))
                                .into(ivAvatar);
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void fetchPostsFromProfile(com.virhuman.testsdk.net.UserApi.UserInfoResponse.UserData data) {
        if (data == null)
            return;

        String jsonStr = new com.google.gson.Gson().toJson(data);
        try {
            JSONObject dataObj = new JSONObject(jsonStr);

            JSONArray postsArray = dataObj.optJSONArray("posts");
            if (postsArray != null) {
                final List<JSONObject> posts = new ArrayList<>();
                for (int i = 0; i < postsArray.length(); i++) {
                    posts.add(postsArray.getJSONObject(i));
                }
                runOnUiThread(() -> {
                    android.widget.LinearLayout container = findViewById(R.id.content_dynamic);
                    if (container == null)
                        return;
                    container.removeAllViews();
                    for (JSONObject p : posts) {
                        renderPostCard(p, container);
                    }
                });
            }

            JSONArray likesArray = dataObj.optJSONArray("likes");
            if (likesArray != null) {
                cachedLikedPosts.clear();
                for (int i = 0; i < likesArray.length(); i++) {
                    JSONObject likeObj = likesArray.getJSONObject(i);
                    JSONObject postObj = likeObj.optJSONObject("post");
                    if (postObj != null) {
                        cachedLikedPosts.add(postObj);
                    } else {
                        cachedLikedPosts.add(likeObj);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "fetchPostsFromProfile failed", e);
            fetchAuthorPosts(resolvedUserId > 0 ? resolvedUserId : displayedAuthorIdField);
        }
    }

    private void renderLikedPostsFromCache() {
        runOnUiThread(() -> {
            android.widget.LinearLayout likesContainer = findViewById(R.id.content_likes);
            if (likesContainer == null)
                return;
            likesContainer.removeAllViews();
            if (cachedLikedPosts.isEmpty()) {
                android.widget.TextView tvEmpty = new android.widget.TextView(MyHomeActivity.this);
                tvEmpty.setText("暂无喜欢的帖子");
                tvEmpty.setTextColor(getResources().getColor(R.color.home_text_secondary));
                tvEmpty.setPadding(16, 16, 16, 16);
                likesContainer.addView(tvEmpty);
                return;
            }
            renderPostCards(likesContainer, cachedLikedPosts);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopCurrentAudio();
        try {
            if (userProfileUpdatedReceiver != null)
                unregisterReceiver(userProfileUpdatedReceiver);
        } catch (Exception ignored) {
        }
    }

    private void stopCurrentAudio() {
        try {
            if (currentAudioPlayer != null) {
                try {
                    if (currentAudioPlayer.isPlaying())
                        currentAudioPlayer.stop();
                } catch (Exception ignored) {
                }
                try {
                    currentAudioPlayer.release();
                } catch (Exception ignored) {
                }
                currentAudioPlayer = null;
            }
            if (currentAudioPlayingCard != null) {
                View btn = currentAudioPlayingCard.findViewWithTag("audio_play_btn");
                if (btn instanceof ImageButton) {
                    try {
                        ((ImageButton) btn).setImageResource(R.drawable.ic_play);
                    } catch (Exception ignored) {
                    }
                }
                currentAudioPlayingCard = null;
            }
            currentAudioIsPlaying = false;
            if (audioProgressHandler != null && audioProgressRunnable != null) {
                try {
                    audioProgressHandler.removeCallbacks(audioProgressRunnable);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void showCommentsDialog(int postId) {
        try {
            Log.d(TAG, "showCommentsDialog invoked for postId=" + postId);
            View dialogView = getLayoutInflater().inflate(R.layout.dialog_comments, null);
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setView(dialogView)
                    .create();
            // find views
            android.widget.LinearLayout commentsContainer = dialogView.findViewById(R.id.dialog_comments_container);
            android.widget.EditText etInput = dialogView.findViewById(R.id.et_comment_input);
            android.widget.Button btnSend = dialogView.findViewById(R.id.btn_send_comment);
            android.widget.TextView btnClose = dialogView.findViewById(R.id.btn_close_comments);

            btnClose.setOnClickListener(v -> dialog.dismiss());

            // load comments
            fetchCommentsForPost(postId, commentsContainer);

            btnSend.setOnClickListener(v -> {
                String text = etInput.getText() != null ? etInput.getText().toString().trim() : "";
                if (text.isEmpty()) {
                    Toast.makeText(MyHomeActivity.this, "请输入评论内容", Toast.LENGTH_SHORT).show();
                    return;
                }
                // disable while sending
                btnSend.setEnabled(false);
                postComment(postId, text, commentsContainer, () -> {
                    runOnUiThread(() -> {
                        etInput.setText("");
                        btnSend.setEnabled(true);
                    });
                });
            });

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "showCommentsDialog failed", e);
            Toast.makeText(this, "无法打开评论区: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
