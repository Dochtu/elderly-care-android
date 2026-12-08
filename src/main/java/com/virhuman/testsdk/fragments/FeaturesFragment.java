package com.virhuman.testsdk.fragments;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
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
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.widget.SearchView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.model.CommentItem;
import com.virhuman.testsdk.utils.CommentOverlayManager;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.List;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

public class FeaturesFragment extends Fragment {
    private static final String TAG = "FeaturesFragment";
    private volatile boolean isFragmentActive = false;

    private static final java.util.Map<Integer, java.util.List<CommentItem>> savedComments = new java.util.HashMap<>();
    private boolean hasLoadedOnce = false;

    private ImageView ivNotifications;
    private ImageView ivCommunityHome;
    private TextView btnAddPost;
    private RecyclerView rvPosts;
    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipeRefresh;
    private androidx.appcompat.widget.SearchView searchView;
    private View tagContainer;

    private PostsAdapter postsAdapter;
    private ViewGroup commentOverlayContainer;
    private EditText commentInputText;
    private ImageButton commentSendButton;
    private View rootViewChild;
    private boolean keyboardVisible = false;
    private ViewTreeObserver.OnGlobalLayoutListener keyboardListener;
    private ViewGroup commentRootForTouch;
    private CommentOverlayManager commentManager;
    private String currentUserAvatar = null;

    private static android.media.MediaPlayer currentAudioPlayer;
    private static ImageButton currentAudioButton;
    private static boolean currentAudioPlaying = false;
    private int currentPlayingPostId = -1;

    private static void stopCurrentAudio() {
        if (currentAudioPlayer != null) {
            try {
                if (currentAudioPlayer.isPlaying()) {
                    currentAudioPlayer.stop();
                }
                currentAudioPlayer.release();
            } catch (Exception ignored) {
            }
            currentAudioPlayer = null;
        }
        if (currentAudioButton != null) {
            try {
                currentAudioButton.setImageResource(R.drawable.ic_play);
            } catch (Exception ignored) {
            }
        }
        currentAudioPlaying = false;
        currentAudioButton = null;
    }

    private android.app.Activity safeGetActivity() {
        if (!isAdded() || getActivity() == null) {
            return null;
        }
        return getActivity();
    }

    private void safeRunOnUiThread(Runnable action) {
        android.app.Activity activity = safeGetActivity();
        if (activity != null && !activity.isFinishing()) {
            activity.runOnUiThread(action);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_features, container, false);
        isFragmentActive = true;

        try {
            requireActivity().getWindow()
                    .setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } catch (Exception ignored) {
        }

        initViews(view);
        commentManager = new CommentOverlayManager(requireActivity());
        setupRecycler();
        setListeners();
        fetchPostsFromServer();

        return view;
    }

    private void initViews(View view) {
        ivNotifications = view.findViewById(R.id.iv_notifications);
        ivCommunityHome = view.findViewById(R.id.iv_community_home);
        btnAddPost = view.findViewById(R.id.btn_add_post);
        rvPosts = view.findViewById(R.id.rv_posts);
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        searchView = view.findViewById(R.id.search_view);
        tagContainer = view.findViewById(R.id.tag_container);
    }

    private void setupRecycler() {
        rvPosts.setLayoutManager(new LinearLayoutManager(requireActivity()));
        List<Post> samples = new ArrayList<>();
        postsAdapter = new PostsAdapter(samples);
        rvPosts.setAdapter(postsAdapter);
    }

    private void fetchPostsFromServer() {
        android.app.Activity activity = safeGetActivity();
        if (activity == null)
            return;
        String token = com.virhuman.testsdk.utils.AuthStore.getToken(activity);
        if (token == null || token.trim().isEmpty()) {
            safeRunOnUiThread(() -> {
                List<Post> samples = createSamplePosts();
                postsAdapter.items.clear();
                postsAdapter.items.addAll(samples);
                postsAdapter.notifyDataSetChanged();
            });
            return;
        }

        final int pageSize = 20;
        new Thread(() -> {
            Response resp = null;
            Response colResp = null;
            try {
                int page = 1;
                int totalPages = 1;
                List<Post> aggregated = new ArrayList<>();

                String baseUrl = com.virhuman.testsdk.net.ApiConfig.POSTS_URL;
                Log.d(TAG, "POSTS_URL base: " + baseUrl);

                do {
                    String url = baseUrl + "/page?page=" + page + "&pageSize=" + pageSize;
                    Log.d(TAG, "Fetching posts from: " + url);
                    Request req = new Request.Builder()
                            .url(url)
                            .header("Authorization", "Bearer " + token)
                            .get()
                            .build();
                    resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                    if (!resp.isSuccessful()) {
                        Log.w(TAG, "fetchPostsFromServer page " + page + " failed code=" + resp.code());
                        break;
                    }
                    String body = resp.body() != null ? resp.body().string() : null;
                    Log.d(TAG, "Response body: " + body);
                    if (body == null)
                        break;

                    JSONObject root = new JSONObject(body);

                    boolean success = root.optBoolean("success", true);
                    if (!success) {
                        Log.w(TAG, "API response success=false");
                        break;
                    }

                    JSONObject dataObj = root.optJSONObject("data");
                    boolean hasData = false;
                    if (dataObj != null) {
                        JSONArray arr = dataObj.optJSONArray("records");
                        if (arr != null) {
                            Log.d(TAG, "Parsing data.records, count: " + arr.length());
                            hasData = parsePostsFromArray(arr, aggregated);
                        } else {
                            JSONArray arrData = dataObj.optJSONArray("data");
                            if (arrData != null) {
                                Log.d(TAG, "Parsing data.data, count: " + arrData.length());
                                hasData = parsePostsFromArray(arrData, aggregated);
                            } else {
                                Log.d(TAG, "Neither records nor data array found in data object");
                            }
                        }
                        page = dataObj.optInt("page", page);
                        int total = dataObj.optInt("total", 0);
                        int size = dataObj.optInt("size", pageSize);
                        totalPages = (int) Math.ceil((double) total / size);
                    } else {
                        JSONArray arr2 = root.optJSONArray("data");
                        if (arr2 != null) {
                            Log.d(TAG, "Parsing root.data array, count: " + arr2.length());
                            hasData = parsePostsFromArray(arr2, aggregated);
                        } else {
                            Log.d(TAG, "No data object or array found in response");
                        }
                        break;
                    }
                    page++;
                } while (page <= totalPages);

                try {
                    android.app.Activity localActivity = safeGetActivity();
                    if (localActivity == null)
                        return;
                    String tokenLocal = com.virhuman.testsdk.utils.AuthStore.getToken(localActivity);
                    int currentUserId = com.virhuman.testsdk.utils.AuthStore.getUserId(localActivity);
                    if (tokenLocal != null && !tokenLocal.trim().isEmpty() && currentUserId > 0) {
                        java.util.Set<Integer> collected = new java.util.HashSet<>();
                        try {
                            Request colReq = new Request.Builder()
                                    .url(String.format(com.virhuman.testsdk.net.ApiConfig.COLLECTS_BY_USER_URL,
                                            currentUserId))
                                    .addHeader("Authorization", "Bearer " + tokenLocal)
                                    .get()
                                    .build();
                            colResp = com.virhuman.testsdk.net.ApiClient.get().newCall(colReq).execute();
                            if (colResp.isSuccessful()) {
                                String colBody = colResp.body() != null ? colResp.body().string() : null;
                                if (colBody != null) {
                                    JSONObject crow = new JSONObject(colBody);
                                    JSONArray cdata = crow.optJSONArray("data");
                                    if (cdata != null) {
                                        for (int j = 0; j < cdata.length(); j++) {
                                            JSONObject cobj = cdata.optJSONObject(j);
                                            if (cobj == null)
                                                continue;
                                            int pid = cobj.optInt("postId", -1);
                                            if (pid <= 0) {
                                                JSONObject postObj = cobj.optJSONObject("post");
                                                if (postObj != null)
                                                    pid = postObj.optInt("id", -1);
                                            }
                                            if (pid > 0)
                                                collected.add(pid);
                                        }
                                    }
                                }
                            } else {
                                Log.w(TAG, "fetch collected list failed code=" + colResp.code());
                            }
                        } catch (Throwable ignored) {
                            Log.w(TAG, "fetch collected exception", ignored);
                        }
                        for (Post pp : aggregated) {
                            if (collected.contains(pp.id)) {
                                pp.favored = true;
                            }
                        }
                        try {
                            android.app.Activity spActivity = safeGetActivity();
                            if (spActivity == null)
                                return;
                            android.content.SharedPreferences sp = spActivity.getSharedPreferences("posts_prefs",
                                    Context.MODE_PRIVATE);
                            Set<String> likedSet = sp.getStringSet("liked_posts", new java.util.HashSet<String>());
                            if (likedSet != null && !likedSet.isEmpty()) {
                                for (Post pp : aggregated) {
                                    if (pp != null && likedSet.contains(String.valueOf(pp.id))) {
                                        pp.liked = true;
                                        if (pp.likeCount <= 0)
                                            pp.likeCount = 1;
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }

                // 从服务器加载每个帖子的评论
                try {
                    android.app.Activity localActivity2 = safeGetActivity();
                    if (localActivity2 != null) {
                        String tokenForComments = com.virhuman.testsdk.utils.AuthStore.getToken(localActivity2);
                        int uidForComments = com.virhuman.testsdk.utils.AuthStore.getUserId(localActivity2);
                        if (tokenForComments != null && !tokenForComments.trim().isEmpty()) {
                            for (Post post : aggregated) {
                                if (post.id <= 0)
                                    continue;
                                try {
                                    Request commentReq = new Request.Builder()
                                            .url(String.format(com.virhuman.testsdk.net.ApiConfig.COMMENTS_BY_POST_URL,
                                                    post.id))
                                            .header("Authorization", "Bearer " + tokenForComments)
                                            .get()
                                            .build();
                                    Response commentResp = com.virhuman.testsdk.net.ApiClient.get().newCall(commentReq)
                                            .execute();
                                    if (commentResp.isSuccessful()) {
                                        String commentBody = commentResp.body() != null
                                                ? commentResp.body().string()
                                                : null;
                                        if (commentBody != null) {
                                            JSONObject commentRoot = new JSONObject(commentBody);
                                            JSONArray commentData = commentRoot.optJSONArray("data");
                                            if (commentData != null) {
                                                for (int ci = 0; ci < commentData.length(); ci++) {
                                                    JSONObject co = commentData.optJSONObject(ci);
                                                    if (co == null)
                                                        continue;
                                                    JSONObject cu = co.optJSONObject("user");
                                                    String cUsername = cu != null
                                                            ? cu.optString("username", "用户")
                                                            : "用户";
                                                    String cAvatar = cu != null ? cu.optString("avatar", null)
                                                            : null;
                                                    String cContent = co.optString("content", "");
                                                    String cTime = co.optString("createTime", "");
                                                    int cId = co.optInt("id", 0);
                                                    int cUserId = co.optInt("userId", 0);
                                                    boolean cOwner = (cUserId == uidForComments);
                                                    CommentItem commentItem = new CommentItem(cId, cUsername,
                                                            cAvatar != null ? cAvatar : "", cContent, cTime,
                                                            cOwner);
                                                    post.comments.add(commentItem);
                                                }
                                            }
                                        }
                                    }
                                    try {
                                        commentResp.close();
                                    } catch (Exception ignored) {
                                    }
                                } catch (Exception e) {
                                    Log.w(TAG, "fetchComments for post " + post.id + " failed", e);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }

                if (!savedComments.isEmpty()) {
                    for (Post post : aggregated) {
                        java.util.List<CommentItem> saved = savedComments.get(post.id);
                        if (saved != null) {
                            post.comments.clear();
                            post.comments.addAll(saved);
                        }
                    }
                }

                Log.d(TAG, "Parsed posts count: " + aggregated.size());
                final List<Post> finalPosts = aggregated;
                safeRunOnUiThread(() -> {
                    postsAdapter.items.clear();
                    postsAdapter.items.addAll(finalPosts);
                    postsAdapter.notifyDataSetChanged();
                    if (swipeRefresh != null && swipeRefresh.isRefreshing())
                        swipeRefresh.setRefreshing(false);
                    if (finalPosts.isEmpty()) {
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            Toast.makeText(act, "暂无帖子数据", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
                fetchCurrentUserAvatar();
            } catch (Throwable t) {
                t.printStackTrace();
                safeRunOnUiThread(() -> {
                    List<Post> samples = createSamplePosts();
                    postsAdapter.items.clear();
                    postsAdapter.items.addAll(samples);
                    postsAdapter.notifyDataSetChanged();
                    if (swipeRefresh != null && swipeRefresh.isRefreshing())
                        swipeRefresh.setRefreshing(false);
                });
            } finally {
                try {
                    if (resp != null)
                        resp.close();
                } catch (Exception ignored) {
                }
                try {
                    if (colResp != null)
                        colResp.close();
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private boolean parsePostsFromArray(JSONArray arr, List<Post> aggregated) {
        if (arr == null || arr.length() == 0) {
            return false;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.optJSONObject(i);
            if (p == null)
                continue;
            JSONObject author = p.optJSONObject("author");
            String name = author != null
                    ? author.optString("realname", author.optString("username", "用户"))
                    : "用户";
            String content = p.optString("content", "");
            String createTime = p.optString("createTime", "");
            String friendlyTime = formatPostTime(createTime);
            int authorId = p.optInt("authorId", 0);
            int avatarRes = R.drawable.laoren1;
            if (authorId % 4 == 1)
                avatarRes = R.drawable.laoren1;
            else if (authorId % 4 == 2)
                avatarRes = R.drawable.laoren2;
            else if (authorId % 4 == 3)
                avatarRes = R.drawable.laoren3;
            else
                avatarRes = R.drawable.background1;

            Post post = new Post(name, friendlyTime, content, avatarRes);
            if (author != null) {
                post.authorAvatar = author.optString("avatar", null);
                post.authorId = author.optInt("id", author.optInt("userId", 0));
            }
            post.id = p.optInt("id", 0);
            post.title = p.optString("title", "");
            post.postTags = p.optString("postTags", "");
            post.locationTags = p.optString("locationTags", "");
            post.images = p.optString("images", null);
            String audioUrlStr = p.optString("audioUrl", null);
            post.audioUrl = (audioUrlStr != null && !"null".equals(audioUrlStr)
                    && !audioUrlStr.trim().isEmpty()) ? audioUrlStr : null;
            post.favCount = p.optInt("favCount", post.favCount);
            post.likeCount = p.optInt("likeCount", post.likeCount);
            aggregated.add(post);
        }
        return true;
    }

    private List<Post> createSamplePosts() {
        List<Post> list = new ArrayList<>();
        list.add(new Post("张大爷", "10分钟前", "今天公园里的花开得真好，心情舒畅！拍了几张大家看看。", R.drawable.laoren1));
        list.add(new Post("李奶奶", "30分钟前", "小雨真是太贴心了，今天提醒我吃药，还给我讲了个笑话！", R.drawable.laoren2));
        list.add(new Post("王叔叔", "1小时前", "新学了一段京剧《空城计》，大伙儿给指点指点！", R.drawable.laoren3));
        list.add(new Post("赵阿姨", "2小时前", "孙子教我跳的广场舞，这首曲子真带劲！", R.drawable.background1));
        return list;
    }

    private void searchPosts(final String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            fetchPostsFromServer();
            return;
        }
        new Thread(() -> {
            Response resp = null;
            try {
                String encoded = java.net.URLEncoder.encode(keyword, "UTF-8");
                String url = com.virhuman.testsdk.net.ApiConfig.POST_SEARCH_URL + "?keyword=" + encoded;
                Request.Builder rb = new Request.Builder().url(url).get();
                try {
                    android.app.Activity tokenActivity = safeGetActivity();
                    if (tokenActivity != null) {
                        String tokenLocal = com.virhuman.testsdk.utils.AuthStore.getToken(tokenActivity);
                        if (tokenLocal != null && !tokenLocal.trim().isEmpty()) {
                            rb.addHeader("Authorization", "Bearer " + tokenLocal);
                        }
                    }
                } catch (Exception ignored) {
                }
                Request req = rb.build();
                resp = com.virhuman.testsdk.net.ApiClient.get().newCall(req).execute();
                String body = resp.body() != null ? resp.body().string() : null;
                if (!resp.isSuccessful()) {
                    Log.w(TAG, "searchPosts failed code=" + resp.code() + ", body=" + body);
                    final int code = resp.code();
                    safeRunOnUiThread(
                            () -> {
                                android.app.Activity act = safeGetActivity();
                                if (act != null)
                                    Toast.makeText(act, "搜索失败: code=" + code, Toast.LENGTH_SHORT).show();
                            });
                    return;
                }
                if (body == null) {
                    safeRunOnUiThread(() -> {
                        android.app.Activity act = safeGetActivity();
                        if (act != null)
                            Toast.makeText(act, "未找到结果", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }
                JSONObject root = new JSONObject(body);
                Log.d(TAG, "Search response body: " + body);

                boolean success = root.optBoolean("success", true);
                if (!success) {
                    Log.w(TAG, "Search API response success=false");
                    safeRunOnUiThread(() -> {
                        android.app.Activity act = safeGetActivity();
                        if (act != null)
                            Toast.makeText(act, "搜索失败", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }

                List<Post> results = new ArrayList<>();
                JSONObject dataObj = root.optJSONObject("data");
                if (dataObj != null) {
                    JSONArray arr = dataObj.optJSONArray("records");
                    if (arr != null) {
                        Log.d(TAG, "Search parsing data.records, count: " + arr.length());
                        parsePostsFromArray(arr, results);
                    } else {
                        JSONArray arrData = dataObj.optJSONArray("data");
                        if (arrData != null) {
                            Log.d(TAG, "Search parsing data.data, count: " + arrData.length());
                            parsePostsFromArray(arrData, results);
                        }
                    }
                } else {
                    JSONArray arr = root.optJSONArray("data");
                    if (arr != null) {
                        Log.d(TAG, "Search parsing root.data array, count: " + arr.length());
                        parsePostsFromArray(arr, results);
                    }
                }
                try {
                    android.app.Activity spActivity = safeGetActivity();
                    if (spActivity == null)
                        return;
                    android.content.SharedPreferences sp = spActivity.getSharedPreferences("posts_prefs",
                            Context.MODE_PRIVATE);
                    Set<String> likedSet = sp.getStringSet("liked_posts", new java.util.HashSet<String>());
                    if (likedSet != null && !likedSet.isEmpty()) {
                        for (Post pp : results) {
                            if (pp != null && likedSet.contains(String.valueOf(pp.id))) {
                                pp.liked = true;
                                if (pp.likeCount <= 0)
                                    pp.likeCount = 1;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }

                final List<Post> finalResults = results;
                safeRunOnUiThread(() -> {
                    postsAdapter.items.clear();
                    postsAdapter.items.addAll(finalResults);
                    postsAdapter.notifyDataSetChanged();
                    if (swipeRefresh != null && swipeRefresh.isRefreshing())
                        swipeRefresh.setRefreshing(false);
                });
            } catch (Exception e) {
                Log.w(TAG, "searchPosts exception", e);
                safeRunOnUiThread(() -> {
                    android.app.Activity act = safeGetActivity();
                    if (act != null)
                        Toast.makeText(act, "搜索出错", Toast.LENGTH_SHORT).show();
                });
            } finally {
                try {
                    if (resp != null)
                        resp.close();
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private void setListeners() {
        ivNotifications.setOnClickListener(v -> {
            android.app.Activity act = safeGetActivity();
            if (act == null)
                return;
            Intent intent = new Intent(act, com.virhuman.testsdk.ui.NotificationsActivity.class);
            startActivity(intent);
        });

        ivCommunityHome.setOnClickListener(v -> {
            android.app.Activity act = safeGetActivity();
            if (act == null)
                return;
            int userId = com.virhuman.testsdk.utils.AuthStore.getUserId(act);
            if (userId <= 0) {
                Toast.makeText(act, "请先登录", Toast.LENGTH_SHORT).show();
                return;
            }
            com.virhuman.testsdk.net.UserApi.getUserProfile(act, userId,
                    new com.virhuman.testsdk.net.UserApi.UserInfoCallback() {
                        @Override
                        public void onSuccess(com.virhuman.testsdk.net.UserApi.UserInfoResponse response) {
                            safeRunOnUiThread(() -> {
                                android.app.Activity localAct = safeGetActivity();
                                if (localAct == null)
                                    return;
                                Intent intent = new Intent(localAct, com.virhuman.testsdk.ui.MyHomeActivity.class);
                                if (response != null && response.data != null) {
                                    intent.putExtra("author_id", response.data.id);
                                    intent.putExtra("username", response.data.username);
                                    intent.putExtra("realname", response.data.realname);
                                    intent.putExtra("avatar", response.data.avatar);
                                }
                                startActivity(intent);
                            });
                        }

                        @Override
                        public void onFailure(String errorMessage, Throwable t) {
                            safeRunOnUiThread(() -> {
                                android.app.Activity localAct = safeGetActivity();
                                if (localAct == null)
                                    return;
                                Log.w(TAG, "获取用户个人信息失败: " + errorMessage);
                                Intent intent = new Intent(localAct, com.virhuman.testsdk.ui.MyHomeActivity.class);
                                intent.putExtra("author_id", userId);
                                startActivity(intent);
                            });
                        }
                    });
        });

        btnAddPost.setOnClickListener(v -> {
            android.app.Activity act = safeGetActivity();
            if (act == null)
                return;
            Intent intent = new Intent(act, com.virhuman.testsdk.ui.CreatePostActivity.class);
            startActivity(intent);
        });

        if (swipeRefresh != null) {
            swipeRefresh.setOnRefreshListener(() -> fetchPostsFromServer());
        }

        try {
            if (searchView != null) {
                searchView.setIconified(true);
                searchView.setFocusable(true);
                searchView.setFocusableInTouchMode(true);
                searchView.setOnTouchListener((v, ev) -> {
                    if (ev.getAction() == MotionEvent.ACTION_UP) {
                        try {
                            searchView.setIconified(false);
                        } catch (Exception ignored) {
                        }
                        View inner = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
                        if (inner != null) {
                            inner.requestFocus();
                        } else {
                            searchView.requestFocus();
                        }
                        android.app.Activity touchAct = safeGetActivity();
                        if (touchAct != null) {
                            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) touchAct
                                    .getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(inner != null ? inner : searchView,
                                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                            }
                        }
                    }
                    return false;
                });

                View inner = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
                if (inner != null) {
                    inner.setFocusable(true);
                    inner.setFocusableInTouchMode(true);
                    // 搜索框获得焦点时隐藏底部导航栏，失去焦点时恢复显示
                    inner.setOnFocusChangeListener((v, hasFocus) -> {
                        android.app.Activity focusAct = safeGetActivity();
                        if (focusAct instanceof com.virhuman.testsdk.ui.MainContainerActivity) {
                            if (hasFocus) {
                                ((com.virhuman.testsdk.ui.MainContainerActivity) focusAct).hideBottomNavigation();
                            } else {
                                ((com.virhuman.testsdk.ui.MainContainerActivity) focusAct).showBottomNavigation();
                            }
                        }
                    });
                    inner.setOnTouchListener((vv, ev) -> {
                        if (ev.getAction() == MotionEvent.ACTION_UP) {
                            try {
                                searchView.setIconified(false);
                            } catch (Exception ignored) {
                            }
                            vv.requestFocus();
                            android.app.Activity touchAct = safeGetActivity();
                            if (touchAct == null)
                                return false;
                            android.view.inputmethod.InputMethodManager imm2 = (android.view.inputmethod.InputMethodManager) touchAct
                                    .getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm2 != null)
                                imm2.showSoftInput(vv, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        }
                        return false;
                    });
                    inner.setOnClickListener(vv -> {
                        try {
                            searchView.setIconified(false);
                        } catch (Exception ignored) {
                        }
                        vv.requestFocus();
                        android.app.Activity clickAct = safeGetActivity();
                        if (clickAct != null) {
                            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) clickAct
                                    .getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(vv, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                            }
                        }
                    });
                }
            }

            View searchArea = getView() != null ? getView().findViewById(R.id.search_area) : null;
            if (searchArea != null) {
                searchArea.setClickable(true);
                searchArea.setFocusable(true);
                searchArea.setOnClickListener(v -> {
                    if (searchView != null) {
                        try {
                            searchView.setIconified(false);
                        } catch (Exception ignored) {
                        }
                        View inner2 = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
                        if (inner2 != null) {
                            inner2.requestFocus();
                        } else {
                            searchView.requestFocus();
                        }
                        android.app.Activity act = safeGetActivity();
                        if (act != null) {
                            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act
                                    .getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(inner2 != null ? inner2 : searchView,
                                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                            }
                        }
                    }
                });
            }

            android.app.Activity searchAct = safeGetActivity();
            if (searchAct == null)
                return;
            ViewGroup root = (ViewGroup) searchAct.getWindow().getDecorView();
            if (root != null) {
                root.setOnTouchListener((v, ev) -> {
                    if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                        int x = (int) ev.getRawX();
                        int y = (int) ev.getRawY();
                        boolean inSearch = false;
                        boolean inTag = false;
                        if (searchView != null) {
                            int[] loc = new int[2];
                            searchView.getLocationOnScreen(loc);
                            Rect r = new Rect(loc[0], loc[1], loc[0] + searchView.getWidth(),
                                    loc[1] + searchView.getHeight());
                            inSearch = r.contains(x, y);
                        }
                        if (tagContainer != null) {
                            int[] loc2 = new int[2];
                            tagContainer.getLocationOnScreen(loc2);
                            Rect r2 = new Rect(loc2[0], loc2[1], loc2[0] + tagContainer.getWidth(),
                                    loc2[1] + tagContainer.getHeight());
                            inTag = r2.contains(x, y);
                        }
                        if (!inSearch && !inTag) {
                            android.app.Activity downAct = safeGetActivity();
                            if (downAct != null) {
                                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) downAct
                                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                                if (imm != null) {
                                    imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
                                }
                                View current = downAct.getCurrentFocus();
                                if (current != null)
                                    current.clearFocus();
                            }
                        }
                    }
                    return false;
                });
                try {
                    android.widget.TextView innerEditor = (android.widget.TextView) searchView
                            .findViewById(androidx.appcompat.R.id.search_src_text);
                    if (innerEditor != null) {
                        innerEditor.setOnEditorActionListener((v, actionId, event) -> {
                            String q = v != null ? v.getText().toString().trim() : null;
                            if (q != null && !q.isEmpty()) {
                                searchPosts(q);
                            } else {
                                fetchPostsFromServer();
                            }
                            return false;
                        });
                    }
                    searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                        @Override
                        public boolean onQueryTextSubmit(String query) {
                            if (query != null && !query.trim().isEmpty()) {
                                searchPosts(query.trim());
                            } else {
                                fetchPostsFromServer();
                            }
                            android.app.Activity submitAct = safeGetActivity();
                            if (submitAct != null) {
                                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) submitAct
                                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                                if (imm != null) {
                                    imm.hideSoftInputFromWindow(searchView.getWindowToken(), 0);
                                }
                                // 收起键盘后清除搜索框焦点，恢复底部导航栏
                                searchView.clearFocus();
                            }
                            return true;
                        }

                        @Override
                        public boolean onQueryTextChange(String newText) {
                            return false;
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private String formatCommentTime(String time) {
        if (time == null || time.isEmpty())
            return "刚刚";
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault());
            Date date = sdf.parse(time);
            if (date == null)
                return "刚刚";
            long diff = System.currentTimeMillis() - date.getTime();
            long minutes = diff / (60 * 1000);
            if (minutes < 1)
                return "刚刚";
            if (minutes < 60)
                return minutes + "分钟前";
            long hours = minutes / 60;
            if (hours < 24)
                return hours + "小时前";
            return (hours / 24) + "天前";
        } catch (Exception e) {
            return "刚刚";
        }
    }

    private String formatPostTime(String createTime) {
        if (createTime == null || createTime.isEmpty())
            return "未知时间";
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault());
            Date date = sdf.parse(createTime);
            if (date == null)
                return createTime;
            long now = System.currentTimeMillis();
            long diff = now - date.getTime();
            long minutes = diff / (60 * 1000);
            if (minutes < 1)
                return "刚刚";
            if (minutes < 60)
                return minutes + "分钟前";
            long hours = minutes / 60;
            if (hours < 24)
                return hours + "小时前";
            long days = hours / 24;
            if (days < 30)
                return days + "天前";
            SimpleDateFormat output = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            return output.format(date);
        } catch (ParseException e) {
            return createTime;
        }
    }

    private void showCommentInput(Post post) {
        android.app.Activity act = safeGetActivity();
        if (act == null)
            return;

        android.widget.LinearLayout layout = new android.widget.LinearLayout(act);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding((int) (24 * act.getResources().getDisplayMetrics().density),
                (int) (16 * act.getResources().getDisplayMetrics().density),
                (int) (24 * act.getResources().getDisplayMetrics().density),
                0);

        EditText editText = new EditText(act);
        editText.setHint("输入评论内容...");
        editText.setMaxLines(4);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editText.setMinHeight((int) (80 * act.getResources().getDisplayMetrics().density));
        layout.addView(editText);

        AlertDialog dialog = new AlertDialog.Builder(act)
                .setTitle("发表评论")
                .setView(layout)
                .setPositiveButton("发送", null)
                .setNegativeButton("取消", null)
                .create();

        dialog.setOnShowListener(dialogInterface -> {
            android.widget.Button buttonPositive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            buttonPositive.setOnClickListener(v -> {
                String content = editText.getText().toString().trim();
                if (content.isEmpty()) {
                    Toast.makeText(act, "请输入评论内容", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                submitComment(post, content);
            });
        });

        dialog.show();
    }

    private void submitComment(Post post, String content) {
        new Thread(() -> {
            try {
                android.app.Activity act = safeGetActivity();
                if (act == null)
                    return;

                int userId = com.virhuman.testsdk.utils.AuthStore.getUserId(act);
                if (userId <= 0) {
                    safeRunOnUiThread(() -> Toast.makeText(getContext(), "请先登录后评论", Toast.LENGTH_SHORT).show());
                    return;
                }

                String token = com.virhuman.testsdk.utils.AuthStore.getToken(act);
                okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();
                JSONObject json = new JSONObject();
                json.put("postId", post.id);
                json.put("userId", userId);
                json.put("content", content);

                okhttp3.MediaType mediaType = okhttp3.MediaType.parse("application/json; charset=utf-8");
                okhttp3.RequestBody body = okhttp3.RequestBody.create(mediaType, json.toString());

                okhttp3.Request.Builder rbb = new okhttp3.Request.Builder()
                        .url(com.virhuman.testsdk.net.ApiConfig.COMMENTS_URL)
                        .post(body);
                if (token != null && !token.isEmpty()) {
                    rbb.addHeader("Authorization", "Bearer " + token);
                }

                okhttp3.Request request = rbb.build();

                try (okhttp3.Response response = client.newCall(request).execute()) {
                    if (response.isSuccessful()) {
                        safeRunOnUiThread(() -> {
                            String userAvatar = currentUserAvatar;
                            if (userAvatar == null || userAvatar.trim().isEmpty()) {
                                userAvatar = com.virhuman.testsdk.utils.AuthStore.getAvatar(act);
                            }
                            String userName = com.virhuman.testsdk.utils.AuthStore.getUsername(act);
                            String displayName = (userName != null && !userName.isEmpty()) ? userName : "我";
                            CommentItem newComment = new CommentItem(
                                    0,
                                    displayName,
                                    userAvatar != null ? userAvatar : "",
                                    content,
                                    String.valueOf(System.currentTimeMillis()),
                                    true);

                            post.addComment(newComment);

                            if (postsAdapter != null) {
                                int position = findPostPosition(post);
                                if (position >= 0) {
                                    postsAdapter.notifyItemChanged(position);
                                } else {
                                    postsAdapter.notifyDataSetChanged();
                                }
                            }

                            Toast.makeText(getContext(), "评论发表成功", Toast.LENGTH_SHORT).show();
                        });
                    } else {
                        safeRunOnUiThread(() -> Toast.makeText(getContext(), "评论发表失败，请重试", Toast.LENGTH_LONG).show());
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "提交评论失败", e);
                safeRunOnUiThread(() -> Toast.makeText(getContext(), "评论发表失败，请重试", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void deleteCommentFromServer(int postId, int commentId) {
        new Thread(() -> {
            try {
                android.app.Activity act = safeGetActivity();
                if (act == null)
                    return;
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(act);
                String url = String.format(com.virhuman.testsdk.net.ApiConfig.COMMENT_DELETE_URL, commentId);
                okhttp3.Request.Builder rb = new okhttp3.Request.Builder().url(url).delete();
                if (token != null && !token.isEmpty()) {
                    rb.addHeader("Authorization", "Bearer " + token);
                }
                okhttp3.Response response = com.virhuman.testsdk.net.ApiClient.get().newCall(rb.build()).execute();
                if (response.isSuccessful()) {
                    Log.d(TAG, "评论删除成功: postId=" + postId + ", commentId=" + commentId);
                } else {
                    Log.w(TAG, "评论删除失败: code=" + response.code() + ", postId=" + postId + ", commentId=" + commentId);
                    safeRunOnUiThread(() -> {
                        android.app.Activity a = safeGetActivity();
                        if (a != null)
                            Toast.makeText(a, "评论删除失败，请重试", Toast.LENGTH_SHORT).show();
                    });
                }
                try {
                    response.close();
                } catch (Exception ignored) {
                }
            } catch (Exception e) {
                Log.e(TAG, "删除评论异常: postId=" + postId + ", commentId=" + commentId, e);
            }
        }).start();
    }

    private int findPostPosition(Post targetPost) {
        if (postsAdapter == null || targetPost == null)
            return -1;
        for (int i = 0; i < postsAdapter.items.size(); i++) {
            if (postsAdapter.items.get(i) != null && postsAdapter.items.get(i).id == targetPost.id) {
                return i;
            }
        }
        return -1;
    }

    private void fetchCurrentUserAvatar() {
        android.app.Activity act = safeGetActivity();
        if (act == null)
            return;
        String token = com.virhuman.testsdk.utils.AuthStore.getToken(act);
        if (token == null || token.trim().isEmpty())
            return;

        com.virhuman.testsdk.net.UserApi.getUserInfo(act,
                new com.virhuman.testsdk.net.UserApi.UserInfoCallback() {
                    @Override
                    public void onSuccess(com.virhuman.testsdk.net.UserApi.UserInfoResponse response) {
                        if (response != null && response.data != null && response.data.avatar != null
                                && !response.data.avatar.trim().isEmpty()) {
                            currentUserAvatar = response.data.avatar;
                        }
                    }

                    @Override
                    public void onFailure(String errorMessage, Throwable t) {
                        Log.w(TAG, "fetchCurrentUserAvatar failed: " + errorMessage);
                    }
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        Log.d(TAG, "onResume: refreshing posts, hasLoadedOnce=" + hasLoadedOnce);
        fetchPostsFromServer();
        hasLoadedOnce = true;
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            fetchPostsFromServer();
        }
    }

    @Override
    public void onStop() {
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        isFragmentActive = false;

        try {
            if (postsAdapter != null) {
                savedComments.clear();
                for (Post post : postsAdapter.items) {
                    if (post != null && post.id > 0 && post.comments != null && !post.comments.isEmpty()) {
                        savedComments.put(post.id, new java.util.ArrayList<>(post.comments));
                    }
                }
            }
        } catch (Exception ignored) {
        }

        super.onDestroyView();
        try {
            if (swipeRefresh != null) {
                swipeRefresh.setRefreshing(false);
                swipeRefresh.clearAnimation();
            }
        } catch (Exception ignored) {
        }
        try {
            stopCurrentAudio();
        } catch (Exception ignored) {
        }
        try {
            if (commentManager != null) {
                commentManager.hide();
            }
        } catch (Exception ignored) {
        }
    }

    private static class Post {
        String    userName;
        String time;
        String text;
        int avatarRes;
        String authorAvatar;
        int authorId;
        int id;
        String audioUrl;
        String title;
        String postTags;
        String locationTags;
        String images;
        int likeCount = 0;
        int favCount = 0;
        boolean liked = false;
        boolean favored = false;
        java.util.List<CommentItem> comments = new java.util.ArrayList<>();

        Post(String userName, String time, String text, int avatarRes) {
            this.userName = userName;
            this.time = time;
            this.text = text;
            this.avatarRes = avatarRes;
            this.authorAvatar = null;
            this.authorId = 0;
            this.title = "";
            this.postTags = "";
            this.locationTags = "";
            this.images = "";
            this.audioUrl = null;
        }

        void addComment(CommentItem comment) {
            if (comment != null) {
                comments.add(comment);
            }
        }
    }

    private class PostsAdapter extends RecyclerView.Adapter<PostsAdapter.PostVH> {
        private final List<Post> items;

        PostsAdapter(List<Post> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public PostVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_post, parent, false);
            return new PostVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull PostVH holder, int position) {
            holder.bind(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class PostVH extends RecyclerView.ViewHolder {
            ImageView ivAvatar;
            TextView tvName;
            TextView tvTime;
            TextView tvText;
            TextView tvMore;
            TextView tvTags;
            TextView tvLocation;
            LinearLayout imgContainer;
            ImageView ivLike;
            TextView tvLikeCount;
            LinearLayout likeBtnLayout;
            ImageView ivFav;
            TextView tvFavCount;
            LinearLayout favBtnLayout;
            ImageView ivComment;
            LinearLayout commentBtnLayout;
            LinearLayout commentsContainer;
            ImageButton ivAudioPlay;
            com.virhuman.testsdk.ui.WaveformView waveformAudioPost;
            TextView tvAudioDurationPost;
            android.media.MediaPlayer audioPlayer;
            boolean audioPlaying = false;

            PostVH(@NonNull View itemView) {
                super(itemView);
                ivAvatar = itemView.findViewById(R.id.iv_post_avatar);
                tvName = itemView.findViewById(R.id.tv_post_name);
                tvTime = itemView.findViewById(R.id.tv_post_time);
                tvText = itemView.findViewById(R.id.tv_post_text);
                tvMore = itemView.findViewById(R.id.tv_post_more);
                tvTags = itemView.findViewById(R.id.tv_post_tags);
                tvLocation = itemView.findViewById(R.id.tv_post_location);
                imgContainer = itemView.findViewById(R.id.img_container);
                ivLike = itemView.findViewById(R.id.iv_like);
                tvLikeCount = itemView.findViewById(R.id.tv_like_count);
                likeBtnLayout = itemView.findViewById(R.id.like_btn);
                ivFav = itemView.findViewById(R.id.iv_fav);
                tvFavCount = itemView.findViewById(R.id.tv_fav_count);
                favBtnLayout = itemView.findViewById(R.id.fav_btn_layout);
                if (tvFavCount != null)
                    tvFavCount.setVisibility(View.GONE);
                ivComment = itemView.findViewById(R.id.iv_comment);
                commentBtnLayout = itemView.findViewById(R.id.comment_btn_layout);
                commentsContainer = itemView.findViewById(R.id.comments_container);
                ivAudioPlay = itemView.findViewById(R.id.iv_audio_play);
                waveformAudioPost = itemView.findViewById(R.id.waveform_audio_post);
                tvAudioDurationPost = itemView.findViewById(R.id.tv_audio_duration_post);
                if (waveformAudioPost != null) {
                    waveformAudioPost.setMax(0);
                    waveformAudioPost.setProgress(0);
                }
                if (tvAudioDurationPost != null) {
                    tvAudioDurationPost.setText("00:00");
                }
            }

            void bind(Post post) {
                if (post == null)
                    return;
                try {
                    if (post.authorAvatar != null && !post.authorAvatar.trim().isEmpty()) {
                        com.bumptech.glide.Glide.with(itemView.getContext())
                                .load(post.authorAvatar)
                                .placeholder(post.avatarRes)
                                .error(post.avatarRes)
                                .circleCrop()
                                .into(ivAvatar);
                    } else {
                        ivAvatar.setImageResource(post.avatarRes);
                    }
                } catch (Exception ignored) {
                    try {
                        ivAvatar.setImageResource(post.avatarRes);
                    } catch (Exception e) {
                    }
                }
                try {
                    ViewGroup.LayoutParams avlp = ivAvatar.getLayoutParams();
                    if (avlp != null) {
                        int size = (int) (48 * itemView.getResources().getDisplayMetrics().density);
                        avlp.width = size;
                        avlp.height = size;
                        ivAvatar.setLayoutParams(avlp);
                    }
                } catch (Exception ignored) {
                }
                if (tvName != null)
                    tvName.setText(post.userName != null ? post.userName : "用户");
                if (tvName != null)
                    tvName.setTextSize(16);
                if (tvTime != null)
                    tvTime.setText(post.time != null ? post.time : "");
                if (tvTime != null)
                    tvTime.setTextSize(12);
                if (tvText != null)
                    tvText.setTextSize(16);
                if (tvText != null)
                    tvText.setLineSpacing((int) (6 * itemView.getResources().getDisplayMetrics().density), 1.05f);
                String fullText = post.text != null ? post.text : "";
                if (tvTags != null) {
                    if (post.postTags != null && !post.postTags.isEmpty()) {
                        tvTags.setVisibility(View.VISIBLE);
                        tvTags.setText("标签: " + post.postTags);
                    } else {
                        tvTags.setVisibility(View.GONE);
                    }
                }
                if (tvLocation != null) {
                    if (post.locationTags != null && !post.locationTags.isEmpty()) {
                        tvLocation.setVisibility(View.VISIBLE);
                        tvLocation.setText("位置: " + post.locationTags);
                    } else {
                        tvLocation.setVisibility(View.GONE);
                    }
                }
                if (fullText.length() > 150) {
                    String previewText = fullText.substring(0, 150) + "...";
                    if (tvText != null) {
                        tvText.setText(previewText);
                        tvText.setMaxLines(4);
                    }
                    if (tvMore != null) {
                        tvMore.setVisibility(View.VISIBLE);
                        tvMore.setText("更多");
                        tvMore.setOnClickListener(v -> {
                            if ("收起".equals(tvMore.getText().toString())) {
                                tvText.setText(previewText);
                                tvText.setMaxLines(4);
                                tvMore.setText("更多");
                            } else {
                                tvText.setText(fullText);
                                tvText.setMaxLines(Integer.MAX_VALUE);
                                tvMore.setText("收起");
                            }
                        });
                    }
                } else {
                    if (tvText != null) {
                        tvText.setText(fullText);
                        tvText.setMaxLines(Integer.MAX_VALUE);
                    }
                    if (tvMore != null) {
                        tvMore.setVisibility(View.GONE);
                        tvMore.setOnClickListener(null);
                    }
                }
                try {
                    View existingDiv = itemView.findViewWithTag("post_divider");
                    if (existingDiv != null) {
                        if (itemView instanceof ViewGroup)
                            ((ViewGroup) itemView).removeView(existingDiv);
                    }
                    View divider = new View(itemView.getContext());
                    divider.setTag("post_divider");
                    float density = itemView.getResources().getDisplayMetrics().density;
                    int h = Math.max(1, (int) (1 * density));
                    ViewGroup.LayoutParams params = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
                    divider.setLayoutParams(params);
                    divider.setBackgroundColor(Color.parseColor("#EEEEEE"));
                    if (itemView instanceof ViewGroup) {
                        ((ViewGroup) itemView).addView(divider);
                    }
                } catch (Exception ignored) {
                }
                if (imgContainer != null)
                    imgContainer.removeAllViews();
                if (imgContainer != null)
                    imgContainer.setVisibility(View.GONE);
                if (post.images != null && !post.images.trim().isEmpty() && !"null".equals(post.images.trim())) {
                    String[] urls = post.images.split(",");
                    List<String> urlList = new ArrayList<>();
                    for (String url : urls) {
                        String u = url != null ? url.trim() : "";
                        if (u.isEmpty())
                            continue;
                        try {
                            u = u.replace("\\/", "/");
                            if (u.startsWith("\"") && u.endsWith("\"") && u.length() > 1) {
                                u = u.substring(1, u.length() - 1);
                            }
                            u = u.trim();
                        } catch (Exception ignored) {
                        }
                        if (u.isEmpty())
                            continue;
                        urlList.add(u);
                    }
                    List<String> normList = new ArrayList<>();
                    for (String rawU : urlList) {
                        String u = rawU != null ? rawU.trim() : "";
                        if (u.isEmpty())
                            continue;
                        try {
                            if (!u.startsWith("http")) {
                                if (!u.startsWith("/"))
                                    u = "/" + u;
                                u = com.virhuman.testsdk.net.ApiConfig.BASE_URL + u;
                            }
                        } catch (Exception ignored) {
                        }
                        normList.add(u);
                    }
                    if (normList.size() > 0) {
                        imgContainer.setVisibility(View.VISIBLE);
                        final List<String> viewerList = normList;
                        int imgCount = normList.size();
                        float density = itemView.getResources().getDisplayMetrics().density;
                        if (imgCount == 1) {
                            String firstUrl = normList.get(0);
                            androidx.cardview.widget.CardView cardView = new androidx.cardview.widget.CardView(
                                    itemView.getContext());
                            cardView.setRadius(8 * density);
                            cardView.setCardElevation(0);
                            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, (int) (180 * density));
                            cardLp.setMargins(0, 0, 0, (int) (12 * density));
                            cardView.setLayoutParams(cardLp);

                            ImageView banner = new ImageView(itemView.getContext());
                            banner.setLayoutParams(new androidx.cardview.widget.CardView.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                            banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            cardView.addView(banner);
                            imgContainer.addView(cardView);

                            int placeholder = R.drawable.laoren1;
                            try {
                                com.bumptech.glide.Glide.with(itemView.getContext())
                                        .load(firstUrl)
                                        .placeholder(placeholder)
                                        .error(placeholder)
                                        .centerCrop()
                                        .timeout(10000)
                                        .transform(new com.bumptech.glide.load.resource.bitmap.RoundedCorners(
                                                (int) (12 * density)))
                                        .into(banner);
                            } catch (Exception e) {
                                loadImageAsync(firstUrl, banner);
                            }
                            cardView.setOnClickListener(v -> {
                                try {
                                    showImageViewer(viewerList, 0);
                                } catch (Exception ignored) {
                                }
                            });
                        } else {
                            LinearLayout gridContainer = new LinearLayout(itemView.getContext());
                            gridContainer.setOrientation(LinearLayout.VERTICAL);
                            gridContainer.setLayoutParams(new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                            gridContainer.setPadding(0, (int) (4 * density), 0, (int) (4 * density));

                            int columns = 3;
                            int spacing = (int) (4 * density);
                            int imageSize = (int) (100 * density);

                            LinearLayout currentRow = null;
                            for (int i = 0; i < imgCount; i++) {
                                final int idx = i;
                                String u = normList.get(i);

                                if (i % columns == 0) {
                                    currentRow = new LinearLayout(itemView.getContext());
                                    currentRow.setOrientation(LinearLayout.HORIZONTAL);
                                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT);
                                    rowLp.bottomMargin = spacing;
                                    currentRow.setLayoutParams(rowLp);
                                    gridContainer.addView(currentRow);
                                }

                                androidx.cardview.widget.CardView cardView = new androidx.cardview.widget.CardView(
                                        itemView.getContext());
                                cardView.setRadius(6 * density);
                                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(imageSize,
                                        imageSize);
                                cardLp.setMargins(i % columns == 0 ? 0 : spacing, 0, 0, 0);
                                cardView.setLayoutParams(cardLp);

                                ImageView iv = new ImageView(itemView.getContext());
                                iv.setLayoutParams(new androidx.cardview.widget.CardView.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT));
                                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                iv.setBackgroundColor(0xFFF0F0F0);
                                cardView.addView(iv);

                                try {
                                    com.bumptech.glide.Glide.with(itemView.getContext())
                                            .load(u)
                                            .placeholder(R.drawable.laoren1)
                                            .error(R.drawable.laoren1)
                                            .centerCrop()
                                            .into(iv);
                                } catch (Exception e) {
                                    loadImageAsync(u, iv);
                                }

                                cardView.setOnClickListener(v -> {
                                    try {
                                        showImageViewer(viewerList, idx);
                                    } catch (Exception ignored) {
                                    }
                                });
                                currentRow.addView(cardView);
                            }
                            imgContainer.addView(gridContainer);
                        }
                    }
                }
                if (post.audioUrl != null && !post.audioUrl.isEmpty()) {
                    if (ivAudioPlay != null) {
                        ivAudioPlay.setVisibility(View.VISIBLE);
                        ivAudioPlay.setImageResource(
                                currentPlayingPostId == post.id && currentAudioPlaying ? R.drawable.ic_pause
                                        : R.drawable.ic_play);
                        ivAudioPlay.setOnClickListener(v -> {
                            if (currentAudioPlaying && currentPlayingPostId == post.id) {
                                stopCurrentAudio();
                            } else {
                                stopCurrentAudio();
                                currentAudioButton = ivAudioPlay;
                                currentPlayingPostId = post.id;
                                playAudio(post.audioUrl);
                            }
                        });
                        populateAudioDuration(post.audioUrl, tvAudioDurationPost);
                    }
                    if (waveformAudioPost != null) {
                        waveformAudioPost.setVisibility(View.VISIBLE);
                        waveformAudioPost.setMax(100);
                        waveformAudioPost.setProgress(0);
                    }
                } else {
                    if (ivAudioPlay != null)
                        ivAudioPlay.setVisibility(View.GONE);
                    if (waveformAudioPost != null)
                        waveformAudioPost.setVisibility(View.GONE);
                    if (tvAudioDurationPost != null)
                        tvAudioDurationPost.setVisibility(View.GONE);
                }
                if (ivLike != null)
                    ivLike.setImageResource(post.liked ? R.drawable.ic_heart_red : R.drawable.ic_heart_black);
                if (tvLikeCount != null)
                    tvLikeCount.setText(String.valueOf(post.likeCount));
                if (likeBtnLayout != null)
                    likeBtnLayout.setOnClickListener(v -> toggleLike(post));
                if (ivFav != null)
                    ivFav.setImageResource(post.favored ? R.drawable.ic_star_yellow : R.drawable.ic_star_black);
                if (favBtnLayout != null)
                    favBtnLayout.setOnClickListener(v -> toggleFav(post));
                if (commentBtnLayout != null) {
                    commentBtnLayout.setOnClickListener(v -> showCommentInput(post));
                }
                renderComments(post);

                itemView.setOnLongClickListener(v -> {
                    try {
                        android.app.Activity a = safeGetActivity();
                        if (a == null)
                            return false;
                        int currentUid = com.virhuman.testsdk.utils.AuthStore.getUserId(a);
                        if (currentUid != post.authorId)
                            return false;
                        new android.app.AlertDialog.Builder(a)
                                .setTitle("删除帖子")
                                .setMessage("确定要删除这条帖子吗？删除后无法恢复。")
                                .setPositiveButton("删除", (dialog, which) -> deletePost(post))
                                .setNegativeButton("取消", null)
                                .show();
                    } catch (Exception ignored) {
                    }
                    return true;
                });
            }

            private void deletePost(Post post) {
                new Thread(() -> {
                    try {
                        android.app.Activity a = safeGetActivity();
                        if (a == null)
                            return;
                        String token = com.virhuman.testsdk.utils.AuthStore.getToken(a);
                        Request request = new Request.Builder()
                                .url(String.format(com.virhuman.testsdk.net.ApiConfig.POST_DELETE_URL, post.id))
                                .header("Authorization", "Bearer " + token)
                                .delete()
                                .build();
                        Response response = com.virhuman.testsdk.net.ApiClient.get().newCall(request).execute();
                        if (response.isSuccessful()) {
                            safeRunOnUiThread(() -> {
                                postsAdapter.items.remove(post);
                                postsAdapter.notifyDataSetChanged();
                                Toast.makeText(a, "帖子已删除", Toast.LENGTH_SHORT).show();
                            });
                        } else {
                            safeRunOnUiThread(() -> {
                                Toast.makeText(a, "删除失败，请重试", Toast.LENGTH_SHORT).show();
                            });
                        }
                        try {
                            response.close();
                        } catch (Exception ignored) {
                        }
                    } catch (Exception e) {
                        safeRunOnUiThread(() -> {
                            try {
                                android.app.Activity a = safeGetActivity();
                                if (a != null)
                                    Toast.makeText(a, "删除失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            } catch (Exception ignored) {
                            }
                        });
                    }
                }).start();
            }

            private void renderComments(Post post) {
                if (commentsContainer == null)
                    return;
                commentsContainer.removeAllViews();
                List<CommentItem> commentList = post.comments;
                if (commentList == null || commentList.isEmpty()) {
                    commentsContainer.setVisibility(View.GONE);
                    return;
                }
                commentsContainer.setVisibility(View.VISIBLE);
                float d = postVH_density();
                for (int ci = 0; ci < commentList.size(); ci++) {
                    CommentItem c = commentList.get(ci);
                    LinearLayout cl = new LinearLayout(itemView.getContext());
                    cl.setOrientation(LinearLayout.HORIZONTAL);
                    cl.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START);
                    cl.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
                    cl.setBackgroundColor(0xFFF5F5F5);

                    ImageView av = new ImageView(itemView.getContext());
                    int avSize = (int) (32 * d);
                    av.setLayoutParams(new LinearLayout.LayoutParams(avSize, avSize));
                    av.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    String commentAvatar = c.getAuthorAvatar();
                    if (commentAvatar != null && !commentAvatar.trim().isEmpty()) {
                        com.bumptech.glide.Glide.with(itemView.getContext())
                                .load(commentAvatar)
                                .placeholder(R.drawable.ic_avatar_placeholder)
                                .error(R.drawable.ic_avatar_placeholder)
                                .circleCrop()
                                .into(av);
                    } else {
                        av.setImageResource(R.drawable.ic_avatar_placeholder);
                    }
                    cl.addView(av);

                    LinearLayout il = new LinearLayout(itemView.getContext());
                    il.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    ilp.setMarginStart((int) (12 * d));
                    il.setLayoutParams(ilp);

                    TextView nv = new TextView(itemView.getContext());
                    nv.setText(c.getAuthorName());
                    nv.setTextSize(14);
                    nv.setTextColor(0xFF333333);
                    nv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    nv.setMaxLines(1);
                    nv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    il.addView(nv);

                    TextView cv = new TextView(itemView.getContext());
                    cv.setText(c.getContent());
                    cv.setTextSize(14);
                    cv.setTextColor(0xFF333333);
                    cv.setMaxLines(3);
                    cv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cv.setPadding(0, (int) (4 * d), 0, 0);
                    il.addView(cv);

                    TextView tvTime = new TextView(itemView.getContext());
                    tvTime.setText(formatCommentTime(c.getCreateTime()));
                    tvTime.setTextSize(12);
                    tvTime.setTextColor(0xFF999999);
                    tvTime.setPadding(0, (int) (4 * d), 0, 0);
                    il.addView(tvTime);

                    cl.addView(il);

                    if (c.isOwner()) {
                        final CommentItem fc = c;
                        cl.setOnLongClickListener(vv -> {
                            new AlertDialog.Builder(itemView.getContext())
                                    .setTitle("确定要删除这条评论吗？")
                                    .setMessage("删除后无法恢复")
                                    .setPositiveButton("删除", (di, w) -> {
                                        post.comments.remove(fc);
                                        renderComments(post);
                                        deleteCommentFromServer(post.id, fc.getId());
                                    })
                                    .setNegativeButton("取消", null)
                                    .show();
                            return true;
                        });
                    }

                    commentsContainer.addView(cl);
                    if (ci < commentList.size() - 1) {
                        View divider = new View(itemView.getContext());
                        divider.setBackgroundColor(0xFFEEEEEE);
                        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, (int) (1 * d));
                        dlp.setMarginStart((int) (56 * d));
                        divider.setLayoutParams(dlp);
                        commentsContainer.addView(divider);
                    }
                }
            }

            private float postVH_density() {
                return itemView.getContext().getResources().getDisplayMetrics().density;
            }

            private void playAudio(String url) {
                stopCurrentAudio();
                currentAudioPlayer = new android.media.MediaPlayer();
                try {
                    currentAudioPlayer.setDataSource(url);
                    currentAudioPlayer.prepareAsync();
                    currentAudioPlayer.setOnPreparedListener(mp -> {
                        mp.start();
                        currentAudioPlaying = true;
                        if (currentAudioButton != null) {
                            try {
                                currentAudioButton.setImageResource(R.drawable.ic_pause);
                            } catch (Exception ignored) {
                            }
                        }
                    });
                    currentAudioPlayer.setOnCompletionListener(mp -> stopCurrentAudio());
                    currentAudioPlayer.setOnErrorListener((mp, what, extra) -> {
                        Log.e(TAG, "playAudio error: what=" + what + ", extra=" + extra);
                        stopCurrentAudio();
                        return true;
                    });
                } catch (Exception e) {
                    Log.e(TAG, "playAudio failed", e);
                    stopCurrentAudio();
                }
            }

            private void populateAudioDuration(String url, TextView tv) {
                if (url == null || tv == null)
                    return;
                new Thread(() -> {
                    try {
                        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                        try {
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
                                safeRunOnUiThread(() -> {
                                    try {
                                        tv.setText(txt);
                                    } catch (Exception ignored) {
                                    }
                                });
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    } catch (Throwable t) {
                    }
                }).start();
            }

            private void loadImageAsync(String url, ImageView iv) {
                new Thread(() -> {
                    try {
                        java.net.URL imageUrl = new java.net.URL(url);
                        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) imageUrl.openConnection();
                        conn.setConnectTimeout(10000);
                        conn.setReadTimeout(10000);
                        java.io.InputStream is = conn.getInputStream();
                        final Bitmap bitmap = android.graphics.BitmapFactory.decodeStream(is);
                        is.close();
                        conn.disconnect();
                        safeRunOnUiThread(() -> {
                            if (bitmap != null && iv != null) {
                                iv.setImageBitmap(bitmap);
                            }
                        });
                    } catch (Exception e) {
                        Log.w(TAG, "loadImageAsync failed", e);
                    }
                }).start();
            }

            private void showImageViewer(List<String> urls, int startIndex) {
                if (urls == null || urls.isEmpty())
                    return;
                android.app.Activity act = safeGetActivity();
                if (act == null)
                    return;

                final int safeStart = Math.max(0, Math.min(startIndex, urls.size() - 1));

                android.app.Dialog dialog = new android.app.Dialog(act,
                        android.R.style.Theme_Black_NoTitleBar_Fullscreen);
                LinearLayout root = new LinearLayout(act);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setBackgroundColor(0xFF000000);
                root.setGravity(android.view.Gravity.CENTER);

                FrameLayout imageFrame = new FrameLayout(act);
                LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                imageFrame.setLayoutParams(frameLp);

                androidx.viewpager2.widget.ViewPager2 viewPager = new androidx.viewpager2.widget.ViewPager2(act);
                viewPager.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                viewPager.setOrientation(androidx.viewpager2.widget.ViewPager2.ORIENTATION_HORIZONTAL);

                ImagePagerAdapter adapter = new ImagePagerAdapter(urls);
                viewPager.setAdapter(adapter);
                imageFrame.addView(viewPager);

                ImageButton btnClose = new ImageButton(act);
                btnClose.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
                btnClose.setBackgroundColor(0x80000000);
                btnClose.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(
                        (int) (48 * act.getResources().getDisplayMetrics().density),
                        (int) (48 * act.getResources().getDisplayMetrics().density));
                closeLp.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
                closeLp.topMargin = (int) (40 * act.getResources().getDisplayMetrics().density);
                closeLp.rightMargin = (int) (16 * act.getResources().getDisplayMetrics().density);
                btnClose.setLayoutParams(closeLp);
                btnClose.setOnClickListener(v -> dialog.dismiss());
                imageFrame.addView(btnClose);

                final TextView tvIndicator = new TextView(act);
                tvIndicator.setText((safeStart + 1) + " / " + urls.size());
                tvIndicator.setTextColor(0xFFFFFFFF);
                tvIndicator.setTextSize(16);
                tvIndicator.setGravity(android.view.Gravity.CENTER);
                tvIndicator.setPadding(0, (int) (8 * act.getResources().getDisplayMetrics().density), 0,
                        (int) (16 * act.getResources().getDisplayMetrics().density));

                root.addView(imageFrame);
                if (urls.size() > 1) {
                    root.addView(tvIndicator);
                }
                dialog.setContentView(root);

                viewPager
                        .registerOnPageChangeCallback(new androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                            @Override
                            public void onPageSelected(int position) {
                                tvIndicator.setText((position + 1) + " / " + urls.size());
                            }
                        });

                viewPager.setCurrentItem(safeStart, false);

                dialog.show();
            }

            private void loadImageToView(String url, ImageView imageView) {
                try {
                    com.bumptech.glide.Glide.with(imageView.getContext())
                            .load(url)
                            .placeholder(R.drawable.laoren1)
                            .error(R.drawable.laoren1)
                            .fitCenter()
                            .timeout(15000)
                            .into(imageView);
                } catch (Exception e) {
                    loadImageAsync(url, imageView);
                }
            }

            private class ImagePagerAdapter extends RecyclerView.Adapter<ImagePagerAdapter.ImageViewHolder> {
                private List<String> urls;

                ImagePagerAdapter(List<String> urls) {
                    this.urls = urls;
                }

                @NonNull
                @Override
                public ImageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    ImageView iv = new ImageView(parent.getContext());
                    iv.setLayoutParams(new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    return new ImageViewHolder(iv);
                }

                @Override
                public void onBindViewHolder(@NonNull ImageViewHolder holder, int position) {
                    String url = urls.get(position);
                    loadImageToView(url, holder.imageView);
                }

                @Override
                public int getItemCount() {
                    return urls.size();
                }

                class ImageViewHolder extends RecyclerView.ViewHolder {
                    ImageView imageView;

                    ImageViewHolder(View itemView) {
                        super(itemView);
                        imageView = (ImageView) itemView;
                    }
                }
            }

            private void toggleLike(Post post) {
                if (post == null)
                    return;
                post.liked = !post.liked;
                post.likeCount += post.liked ? 1 : -1;
                if (ivLike != null)
                    ivLike.setImageResource(post.liked ? R.drawable.ic_heart_red : R.drawable.ic_heart_black);
                if (tvLikeCount != null)
                    tvLikeCount.setText(String.valueOf(post.likeCount));
                try {
                    android.app.Activity act = safeGetActivity();
                    if (act == null)
                        return;
                    android.content.SharedPreferences sp = act.getSharedPreferences("posts_prefs",
                            Context.MODE_PRIVATE);
                    Set<String> likedSet = new java.util.HashSet<>(
                            sp.getStringSet("liked_posts", new java.util.HashSet<>()));
                    if (post.liked) {
                        likedSet.add(String.valueOf(post.id));
                    } else {
                        likedSet.remove(String.valueOf(post.id));
                    }
                    sp.edit().putStringSet("liked_posts", likedSet).apply();
                } catch (Exception ignored) {
                }
            }

            private void toggleFav(Post post) {
                if (post == null)
                    return;
                android.app.Activity act = safeGetActivity();
                if (act == null)
                    return;
                int userId = com.virhuman.testsdk.utils.AuthStore.getUserId(act);
                if (userId <= 0) {
                    Toast.makeText(act, "请先登录后再收藏", Toast.LENGTH_SHORT).show();
                    return;
                }
                post.favored = !post.favored;
                if (ivFav != null)
                    ivFav.setImageResource(post.favored ? R.drawable.ic_star_yellow : R.drawable.ic_star_black);
            }
        }
    }
}