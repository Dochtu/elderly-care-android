package com.virhuman.testsdk.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.virhuman.testsdk.R;

import java.io.IOException;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;

/**
 * 发帖界面（独立）
 */
public class CreatePostActivity extends AppCompatActivity {
    private EditText etContent;
    private Button btnSubmit;
    private static final int REQ_PICK = 1001;
    private static final int REQ_CAMERA = 1002;
    private static final int REQ_PERMS = 1003;
    private static final int REQ_LOCATION = 1004;
    private int pendingAction = 0; // 1 = camera, 2 = gallery
    private android.widget.LinearLayout mediaContainer;
    private android.widget.FrameLayout addMediaBox;
    private android.widget.LinearLayout audioContainer;
    private java.util.List<android.net.Uri> selectedUris = new java.util.ArrayList<>();
    private java.util.List<android.graphics.Bitmap> selectedBitmaps = new java.util.ArrayList<>();
    // audio recording
    private String audioFilePath = null;
    private android.media.MediaRecorder mediaRecorder = null;
    private boolean isRecordingAudio = false;

    // Topic and location selection
    private String selectedTopic = "";
    private String selectedLocation = "";
    private android.widget.TextView tvSelectedTopic;
    private android.widget.TextView tvSelectedLocation;

    // Location services
    private LocationManager locationManager;
    private LocationListener locationListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_create_post);
        etContent = findViewById(R.id.et_post_content);
        btnSubmit = findViewById(R.id.btn_publish);
        mediaContainer = findViewById(R.id.media_container);
        addMediaBox = findViewById(R.id.add_media_box);
        audioContainer = findViewById(R.id.audio_container);
        TextView btnCancel = findViewById(R.id.btn_cancel);

        btnCancel.setOnClickListener(v -> {
            // 返回社区交互界面
            finish();
        });

        btnSubmit.setOnClickListener(v -> {
            String text = etContent.getText().toString().trim();
            if (text.isEmpty()) {
                Toast.makeText(CreatePostActivity.this, "请输入内容", Toast.LENGTH_SHORT).show();
                return;
            }
            // 发送到后端
            String title = text.length() > 20 ? text.substring(0, 20) : text;
            uploadPostToServer(title, text);
        });

        addMediaBox.setOnClickListener(v -> showMediaChooser());
        // setup voice recorder as click-to-toggle (remove press-and-hold)
        android.view.View voiceBox = findViewById(R.id.voice_recorder_box);
        if (voiceBox != null) {
            voiceBox.setOnClickListener(v -> {
                // Toggle recording state on click
                if (!isRecordingAudio) {
                    // request permission if needed
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERMS);
                        return;
                    }
                    startAudioRecording();
                } else {
                    stopAudioRecording();
                }
            });
        }

        // Initialize topic and location selection
        initTopicAndLocationSelection();
    }

    private void showMediaChooser() {
        String[] options = new String[]{"拍照", "从相册选择", "取消"};
        new AlertDialog.Builder(this)
                .setTitle("选择媒体")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        // 拍照
                        pendingAction = 1;
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, REQ_PERMS);
                        } else {
                            startCamera();
                        }
                    } else if (which == 1) {
                        // 相册
                        pendingAction = 2;
                        String storagePerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ? Manifest.permission.READ_MEDIA_IMAGES
                                : Manifest.permission.READ_EXTERNAL_STORAGE;
                        if (ContextCompat.checkSelfPermission(this, storagePerm) != PackageManager.PERMISSION_GRANTED) {
                            ActivityCompat.requestPermissions(this, new String[]{storagePerm}, REQ_PERMS);
                        } else {
                            startGallery();
                        }
                    } else {
                        dialog.dismiss();
                    }
                })
                .show();
    }

    private void startCamera() {
        Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        if (camera.resolveActivity(getPackageManager()) != null) {
            startActivityForResult(camera, REQ_CAMERA);
        } else {
            Toast.makeText(this, "设备不支持拍照", Toast.LENGTH_SHORT).show();
        }
    }

    private void startAudioRecording() {
        try {
            if (isRecordingAudio) return;
            java.io.File outDir = getCacheDir();
            String fname = "post_audio_" + System.currentTimeMillis() + ".m4a";
            java.io.File outFile = new java.io.File(outDir, fname);
            audioFilePath = outFile.getAbsolutePath();

            mediaRecorder = new android.media.MediaRecorder();
            mediaRecorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioSamplingRate(16000);
            mediaRecorder.setOutputFile(audioFilePath);
            mediaRecorder.prepare();
            mediaRecorder.start();
            isRecordingAudio = true;
            runOnUiThread(() -> Toast.makeText(CreatePostActivity.this, "开始录音", Toast.LENGTH_SHORT).show());
        } catch (Exception e) {
            e.printStackTrace();
            runOnUiThread(() -> Toast.makeText(CreatePostActivity.this, "录音开始失败: " + e.getMessage(), Toast.LENGTH_SHORT).show());
        }
    }

    private void stopAudioRecording() {
        try {
            if (!isRecordingAudio) return;
            if (mediaRecorder != null) {
                try { mediaRecorder.stop(); } catch (Throwable ignored) {}
                mediaRecorder.reset();
                mediaRecorder.release();
                mediaRecorder = null;
            }
            isRecordingAudio = false;
            runOnUiThread(() -> Toast.makeText(CreatePostActivity.this, "录音已保存", Toast.LENGTH_SHORT).show());
            // show audio thumbnail in mediaContainer
            addAudioThumbnail(audioFilePath);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void addAudioThumbnail(String path) {
        if (path == null) return;
        FrameLayout audioBox = createAudioThumbBox(path);
        audioBox.setTag(path);
        // insert into dedicated audio container so it occupies its own row
        if (audioContainer != null) {
            // ensure full width layout params
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, (int)(8 * getResources().getDisplayMetrics().density));
            audioContainer.removeAllViews(); // keep single audio box; remove previous if any
            audioContainer.setVisibility(View.VISIBLE);
            audioContainer.addView(audioBox, lp);
        } else {
            // fallback to previous behavior
            insertThumbnailView(audioBox);
        }
    }

    private FrameLayout createAudioThumbBox(String path) {
        // Build a horizontal full-width audio row for clarity
        FrameLayout thumb = new FrameLayout(this);
        float density = getResources().getDisplayMetrics().density;
        int heightPx = (int) (72 * density + 0.5f);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, heightPx);
        lp.setMargins(0, 0, 0, (int)(8 * density));
        thumb.setLayoutParams(lp);

        // container background card with padding
        android.widget.LinearLayout container = new android.widget.LinearLayout(this);
        container.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        container.setPadding((int)(12*density), (int)(8*density), (int)(12*density), (int)(8*density));
        container.setBackgroundResource(R.drawable.bg_profile_card);
        FrameLayout.LayoutParams containerLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        container.setLayoutParams(containerLp);
        thumb.addView(container);

        // mic icon
        ImageView mic = new ImageView(this);
        mic.setImageResource(R.drawable.ic_mic);
        int micSize = (int)(44 * density);
        android.widget.LinearLayout.LayoutParams micParams = new android.widget.LinearLayout.LayoutParams(micSize, micSize);
        micParams.setMargins(0,0,(int)(12*density),0);
        mic.setLayoutParams(micParams);
        mic.setBackgroundResource(R.drawable.bg_circle_primary);
        mic.setPadding((int)(8*density),(int)(8*density),(int)(8*density),(int)(8*density));
        container.addView(mic);

        // center vertical: label + seekbar
        android.widget.LinearLayout center = new android.widget.LinearLayout(this);
        center.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout.LayoutParams centerLp = new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        center.setLayoutParams(centerLp);

        TextView tvLabel = new TextView(this);
        tvLabel.setText("语音留言");
        tvLabel.setTextColor(getResources().getColor(R.color.home_text_primary));
        tvLabel.setTextSize(14);
        center.addView(tvLabel);

        android.widget.SeekBar seek = new android.widget.SeekBar(this);
        seek.setId(R.id.seek_audio);
        seek.setMax(0);
        center.addView(seek, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));

        container.addView(center);

        // duration and play icon column
        android.widget.LinearLayout rightCol = new android.widget.LinearLayout(this);
        rightCol.setOrientation(android.widget.LinearLayout.VERTICAL);
        rightCol.setLayoutParams(new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        rightCol.setGravity(android.view.Gravity.CENTER_VERTICAL);

        ImageButton playBtn = new ImageButton(this);
        playBtn.setId(R.id.btn_audio_play);
        playBtn.setBackgroundResource(android.R.color.transparent);
        playBtn.setImageResource(R.drawable.ic_play);
        rightCol.addView(playBtn, new android.widget.LinearLayout.LayoutParams((int)(40*density),(int)(40*density)));

        TextView tvDur = new TextView(this);
        tvDur.setId(R.id.tv_audio_duration);
        tvDur.setText("00:00");
        tvDur.setTextSize(12);
        tvDur.setTextColor(getResources().getColor(R.color.profile_text_subtle));
        rightCol.addView(tvDur);

        container.addView(rightCol);

        // set duration if available
        try {
            android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
            mmr.setDataSource(path);
            String dur = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (dur != null) {
                int ms = Integer.parseInt(dur);
                int s = ms / 1000;
                String durText = String.format("%02d:%02d", s/60, s%60);
                tvDur.setText(durText);
            }
            mmr.release();
        } catch (Throwable ignored) {}

        // replace preview button with a small SeekBar player for local preview
        playBtn.setOnClickListener(v -> {
            // toggle playback: if not playing, create MediaPlayer and play; if playing, stop
            Object tag = thumb.getTag(R.id.tag_media_player);
            android.media.MediaPlayer mp = tag instanceof android.media.MediaPlayer ? (android.media.MediaPlayer) tag : null;
            if (mp == null) {
                try {
                    android.media.MediaPlayer player = new android.media.MediaPlayer();
                    player.setDataSource(path);
                    player.setOnPreparedListener(mediaPlayer -> {
                        mediaPlayer.start();
                        playBtn.setImageResource(R.drawable.ic_pause);
                        // start updating seek UI on this thumb
                        startThumbProgressUpdate(thumb, mediaPlayer);
                    });
                    player.setOnCompletionListener(mediaPlayer -> {
                        try { mediaPlayer.release(); } catch (Exception ignored) {}
                        thumb.setTag(R.id.tag_media_player, null);
                        playBtn.setImageResource(R.drawable.ic_play);
                        // reset seek
                        android.widget.SeekBar sbInner = thumb.findViewById(R.id.seek_audio);
                        if (sbInner != null) sbInner.setProgress(0);
                    });
                    player.prepareAsync();
                    thumb.setTag(R.id.tag_media_player, player);
                } catch (Exception e) {
                    e.printStackTrace();
                    Toast.makeText(this, "音频预览失败", Toast.LENGTH_SHORT).show();
                }
            } else {
                try {
                    if (mp.isPlaying()) mp.stop();
                } catch (Exception ignored) {}
                try { mp.release(); } catch (Exception ignored) {}
                thumb.setTag(R.id.tag_media_player, null);
                playBtn.setImageResource(R.drawable.ic_play);
            }
        });

        // close listener is set later when 'close' view is created

        return thumb;
    }

    private void startThumbProgressUpdate(FrameLayout thumb, android.media.MediaPlayer player) {
        try {
            android.widget.SeekBar sb = thumb.findViewById(R.id.seek_audio);
            ImageButton play = thumb.findViewById(R.id.btn_audio_play);
            android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
            Runnable r = new Runnable() {
                @Override
                public void run() {
                    try {
                        if (player != null && player.isPlaying()) {
                            int cur = player.getCurrentPosition();
                            int tot = player.getDuration();
                            if (sb != null && tot > 0) {
                                sb.setMax(tot);
                                sb.setProgress(cur);
                            }
                            handler.postDelayed(this, 500);
                        } else {
                            if (play != null) play.setImageResource(R.drawable.ic_play);
                        }
                    } catch (Exception ignored) {}
                }
            };
            handler.postDelayed(r, 500);
            // store handler runnable to thumb tag for cleanup (optional)
            thumb.setTag(R.id.tag_thumb_handler, r);
            // seekbar user control
            if (sb != null) {
                sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                        if (fromUser && player != null) {
                            try { player.seekTo(progress); } catch (Exception ignored) {}
                        }
                    }
                    @Override public void onStartTrackingTouch(android.widget.SeekBar seekBar) { if (handler != null) handler.removeCallbacks(r); }
                    @Override public void onStopTrackingTouch(android.widget.SeekBar seekBar) { handler.postDelayed(r, 500); }
                });
            }
        } catch (Exception ignored) {}
    }

    private void startGallery() {
        Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        startActivityForResult(pick, REQ_PICK);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMS) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingAction == 1) startCamera();
                else if (pendingAction == 2) startGallery();
            } else {
                Toast.makeText(this, "权限被拒绝，无法完成操作", Toast.LENGTH_SHORT).show();
            }
            pendingAction = 0;
        } else if (requestCode == REQ_LOCATION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showLocationSelector(); // Retry location selection
            } else {
                Toast.makeText(this, "定位权限被拒绝，无法获取当前位置", Toast.LENGTH_SHORT).show();
                // Show default location options
                showLocationDialog(null);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null) return;
        if (requestCode == REQ_CAMERA) {
            Bundle extras = data.getExtras();
            if (extras != null && extras.get("data") instanceof Bitmap) {
                Bitmap bmp = (Bitmap) extras.get("data");
                addThumbnail(bmp);
            }
        } else if (requestCode == REQ_PICK) {
            Uri uri = data.getData();
            if (uri != null) {
                try {
                    // 将选中的图片添加为缩略图
                    addThumbnail(uri);
                } catch (Exception e) {
                    Toast.makeText(this, "加载图片失败", Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    /* 添加缩略图到 mediaContainer（Bitmap 版本） */
    private void addThumbnail(Bitmap bmp) {
        FrameLayout thumbBox = createThumbBox();
        ImageView iv = thumbBox.findViewWithTag("thumb_image");
        if (iv != null) iv.setImageBitmap(bmp);
        // store bitmap reference for upload and deletion
        selectedBitmaps.add(bmp);
        thumbBox.setTag(bmp);
        insertThumbnailView(thumbBox);
    }

    /* 添加缩略图到 mediaContainer（Uri 版本） */
    private void addThumbnail(Uri uri) {
        FrameLayout thumbBox = createThumbBox();
        ImageView iv = thumbBox.findViewWithTag("thumb_image");
        if (iv != null) iv.setImageURI(uri);
        // store uri reference for upload and deletion
        selectedUris.add(uri);
        thumbBox.setTag(uri);
        insertThumbnailView(thumbBox);
    }

    private void insertThumbnailView(FrameLayout thumbBox) {
        // 插入到 addMediaBox 之前，这样添加的缩略图会显示在媒体块左侧，媒体块向右移动
        int insertIndex = mediaContainer.indexOfChild(addMediaBox);
        if (insertIndex < 0) {
            // fallback: append
            mediaContainer.addView(thumbBox);
        } else {
            mediaContainer.addView(thumbBox, insertIndex);
        }
    }

    /**
     * 点击发布时调用：构建 multipart/form-data 请求上传 postJson 和 images
     */
    private void uploadPostToServer(String title, String content) {
        // 构建 JSON 对象
        JSONObject postJson = new JSONObject();
        try {
            int authorId = 1;
            // 尝试从 AuthStore 获取 userId
            try {
                authorId = com.virhuman.testsdk.utils.AuthStore.getUserId(this);
                if (authorId == 0) authorId = 1;
            } catch (Throwable ignored) {}
            postJson.put("authorId", authorId);
            postJson.put("title", title);
            postJson.put("content", content);
            postJson.put("postTags", selectedTopic);
            postJson.put("locationTags", selectedLocation);
        } catch (Exception e) {
            e.printStackTrace();
        }

        final String postJsonStr = postJson.toString();

        // 检查 token（UI 线程）
        String tokenCheck = com.virhuman.testsdk.utils.AuthStore.getToken(this);
        if (tokenCheck == null || tokenCheck.trim().isEmpty()) {
            Toast.makeText(this, "未登录：请先登录后再发布", Toast.LENGTH_LONG).show();
            return;
        }

        new Thread(() -> {
            try {
                MultipartBody.Builder mb = new MultipartBody.Builder().setType(MultipartBody.FORM);
                mb.addFormDataPart("postJson", postJsonStr);

                int idx = 0;
                // URIs
                for (android.net.Uri uri : selectedUris) {
                    try {
                        java.io.InputStream is = getContentResolver().openInputStream(uri);
                        if (is == null) continue;
                        byte[] bytes = readAllBytes(is);
                        is.close();
                        RequestBody rb = RequestBody.create(MediaType.parse("image/*"), bytes);
                        mb.addFormDataPart("images", "img_" + (idx++) + ".jpg", rb);
                    } catch (Throwable t) { t.printStackTrace(); }
                }

                // Bitmaps
                for (android.graphics.Bitmap bmp : selectedBitmaps) {
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, baos);
                    byte[] bytes = baos.toByteArray();
                    RequestBody rb = RequestBody.create(MediaType.parse("image/*"), bytes);
                    mb.addFormDataPart("images", "img_bmp_" + (idx++) + ".jpg", rb);
                }
                // audio file
                if (audioFilePath != null) {
                    try {
                        java.io.File audioF = new java.io.File(audioFilePath);
                        if (audioF.exists()) {
                            RequestBody rbAudio = RequestBody.create(MediaType.parse("audio/m4a"), audioF);
                            mb.addFormDataPart("audio", audioF.getName(), rbAudio);
                        }
                    } catch (Throwable ignored) {}
                }

                RequestBody requestBody = mb.build();
                Request.Builder reqBuilder = new Request.Builder()
                        .url(com.virhuman.testsdk.net.ApiConfig.POSTS_WITH_IMAGES_URL)
                        .post(requestBody);
                // 添加 Authorization Header
                String token = com.virhuman.testsdk.utils.AuthStore.getToken(CreatePostActivity.this);
                if (token != null && !token.trim().isEmpty()) {
                    reqBuilder.header("Authorization", "Bearer " + token);
                }
                Request request = reqBuilder.build();

                Response resp = com.virhuman.testsdk.net.ApiClient.get().newCall(request).execute();
                final String respBody = resp.body() != null ? resp.body().string() : null;
                android.util.Log.d("CreatePost", "Post creation response code: " + resp.code());
                android.util.Log.d("CreatePost", "Post creation response body: " + respBody);
                
                boolean success = false;
                String message = "发布成功";
                try {
                    if (respBody != null) {
                        JSONObject respJson = new JSONObject(respBody);
                        success = respJson.optBoolean("success", false);
                        String msg = respJson.optString("message", "");
                        if (!msg.isEmpty()) {
                            message = msg;
                        }
                    } else if (resp.isSuccessful()) {
                        success = true;
                    }
                } catch (Exception e) {
                    android.util.Log.e("CreatePost", "Failed to parse response", e);
                    success = resp.isSuccessful();
                }
                
                final boolean finalSuccess = success;
                final String finalMessage = message;
                runOnUiThread(() -> {
                    if (finalSuccess) {
                        android.widget.Toast.makeText(CreatePostActivity.this, finalMessage, android.widget.Toast.LENGTH_SHORT).show();
                        try {
                            android.content.Intent b = new android.content.Intent("com.virhuman.POST_CREATED");
                            sendBroadcast(b);
                        } catch (Exception ignored) {}
                        finish();
                    } else {
                        android.widget.Toast.makeText(CreatePostActivity.this, "发布失败: " + respBody, android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Throwable t) {
                t.printStackTrace();
                runOnUiThread(() -> android.widget.Toast.makeText(CreatePostActivity.this, "发布异常: " + t.getMessage(), android.widget.Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void initTopicAndLocationSelection() {
        // Find topic selection UI
        android.widget.LinearLayout toolTopic = findViewById(R.id.tool_topic);
        tvSelectedTopic = findViewById(R.id.topic_text);

        // Find location selection UI
        tvSelectedLocation = findViewById(R.id.location_text);

        // Set click listeners
        if (toolTopic != null) {
            toolTopic.setOnClickListener(v -> showTopicSelector());
        }

        if (tvSelectedLocation != null) {
            // Find parent layout of location text to make the whole row clickable
            android.view.ViewParent parent = tvSelectedLocation.getParent();
            if (parent instanceof android.widget.LinearLayout) {
                ((android.widget.LinearLayout) parent).setOnClickListener(v -> showLocationSelector());
            }
        }
    }

    private void showTopicSelector() {
        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.setContentView(R.layout.dialog_topic_selector);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.getWindow().setLayout(
            (int)(getResources().getDisplayMetrics().widthPixels * 0.9),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        );

        // Setup click listeners for topic items
        setupTopicItemClick(dialog, R.id.topic_shaihua, "#今日晒花");
        setupTopicItemClick(dialog, R.id.topic_meishi, "#美食分享");
        setupTopicItemClick(dialog, R.id.topic_yundong, "#运动健身");
        setupTopicItemClick(dialog, R.id.topic_dushu, "#读书笔记");
        setupTopicItemClick(dialog, R.id.topic_lvxing, "#旅行记录");
        setupTopicItemClick(dialog, R.id.topic_shougong, "#手工DIY");
        setupTopicItemClick(dialog, R.id.topic_chongwu, "#宠物日常");
        setupTopicItemClick(dialog, R.id.topic_shishang, "#时尚穿搭");
        setupTopicItemClick(dialog, R.id.topic_keji, "#科技数码");
        setupTopicItemClick(dialog, R.id.topic_qita, "#其他话题");

        // Cancel button
        dialog.findViewById(R.id.btn_topic_cancel).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void setupTopicItemClick(android.app.Dialog dialog, int viewId, String topic) {
        android.view.View itemView = dialog.findViewById(viewId);
        if (itemView != null) {
            itemView.setOnClickListener(v -> {
                selectedTopic = topic;
                if (tvSelectedTopic != null) {
                    tvSelectedTopic.setText(selectedTopic);
                    tvSelectedTopic.setTextColor(getResources().getColor(android.R.color.black));
                }
                dialog.dismiss();
            });
        }
    }

    private void showLocationSelector() {
        // First, try to get current location
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
            return;
        }

        // Show loading dialog while getting location
        android.app.AlertDialog loadingDialog = new android.app.AlertDialog.Builder(this)
                .setView(new ProgressBar(this))
                .setMessage("正在获取位置...")
                .setCancelable(true)
                .create();

        // Allow user to cancel loading
        loadingDialog.setOnCancelListener(dialog -> {
            stopLocationUpdates();
        });

        loadingDialog.show();

        getCurrentLocation(new LocationCallback() {
            @Override
            public void onLocationReceived(String locationName) {
                if (loadingDialog.isShowing()) {
                    loadingDialog.dismiss();
                }
                showLocationDialog(locationName);
            }

            @Override
            public void onLocationError(String error) {
                if (loadingDialog.isShowing()) {
                    loadingDialog.dismiss();
                }
                Toast.makeText(CreatePostActivity.this, error, Toast.LENGTH_SHORT).show();
                showLocationDialog(null); // Show default options
            }
        });
    }

    private void showLocationDialog(String currentLocation) {
        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.setContentView(R.layout.dialog_location_selector);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.getWindow().setLayout(
            (int)(getResources().getDisplayMetrics().widthPixels * 0.9),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        );

        // Setup current location section
        android.widget.LinearLayout currentLocationSection = dialog.findViewById(R.id.current_location_section);
        android.widget.LinearLayout currentLocationItem = dialog.findViewById(R.id.current_location_item);
        android.widget.TextView tvCurrentLocation = dialog.findViewById(R.id.tv_current_location);

        if (currentLocation != null && !currentLocation.isEmpty()) {
            currentLocationSection.setVisibility(android.view.View.VISIBLE);
            tvCurrentLocation.setText("当前位置: " + currentLocation);
            currentLocationItem.setOnClickListener(v -> {
                selectedLocation = "当前位置: " + currentLocation;
                if (tvSelectedLocation != null) {
                    tvSelectedLocation.setText(selectedLocation);
                    tvSelectedLocation.setTextColor(getResources().getColor(android.R.color.black));
                }
                dialog.dismiss();
            });
        } else {
            currentLocationSection.setVisibility(android.view.View.GONE);
        }

        // Setup click listeners for common locations
        setupLocationItemClick(dialog, R.id.location_xingfu, "幸福社区");
        setupLocationItemClick(dialog, R.id.location_gongyuan, "公园");
        setupLocationItemClick(dialog, R.id.location_caishichang, "菜市场");
        setupLocationItemClick(dialog, R.id.location_yiyuan, "医院");
        setupLocationItemClick(dialog, R.id.location_yinhang, "银行");
        setupLocationItemClick(dialog, R.id.location_chaoshi, "超市");
        setupLocationItemClick(dialog, R.id.location_guagchang, "小区广场");
        setupLocationItemClick(dialog, R.id.location_huodong, "老年活动中心");
        setupLocationItemClick(dialog, R.id.location_qita, "其他地点");

        // Cancel button
        dialog.findViewById(R.id.btn_location_cancel).setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private void setupLocationItemClick(android.app.Dialog dialog, int viewId, String location) {
        android.view.View itemView = dialog.findViewById(viewId);
        if (itemView != null) {
            itemView.setOnClickListener(v -> {
                selectedLocation = location;
                if (tvSelectedLocation != null) {
                    tvSelectedLocation.setText(selectedLocation);
                    tvSelectedLocation.setTextColor(getResources().getColor(android.R.color.black));
                }
                dialog.dismiss();
            });
        }
    }

    private void getCurrentLocation(LocationCallback callback) {
        try {
            // Clean up any existing location updates first
            stopLocationUpdates();

            locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

            if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
                !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                callback.onLocationError("GPS和网络定位服务均未启用");
                return;
            }

            locationListener = new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    // Convert location to address
                    convertLocationToAddress(location, callback);
                    // Stop listening to save battery
                    stopLocationUpdates();
                }

                @Override
                public void onStatusChanged(String provider, int status, android.os.Bundle extras) {}

                @Override
                public void onProviderEnabled(String provider) {}

                @Override
                public void onProviderDisabled(String provider) {}
            };

            // Try to get last known location first for faster response
            Location lastKnownLocation = null;
            try {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                }
                if (lastKnownLocation == null && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                }
            } catch (SecurityException e) {
                // Permission might have been revoked
            }

            // If we have a recent last known location (within 5 minutes), use it
            if (lastKnownLocation != null && (System.currentTimeMillis() - lastKnownLocation.getTime()) < 5 * 60 * 1000) {
                convertLocationToAddress(lastKnownLocation, callback);
                return;
            }

            // Request fresh location updates
            boolean gpsRequested = false;
            boolean networkRequested = false;

            // Request GPS updates if available
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                try {
                    locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 10, locationListener);
                    gpsRequested = true;
                } catch (SecurityException e) {
                    // GPS permission issue
                }
            }

            // Also request network updates as backup
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                try {
                    locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000, 10, locationListener);
                    networkRequested = true;
                } catch (SecurityException e) {
                    // Network permission issue
                }
            }

            if (!gpsRequested && !networkRequested) {
                callback.onLocationError("无法获取位置权限");
                return;
            }

            // Set timeout - increased to 30 seconds
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                if (locationManager != null && locationListener != null) {
                    stopLocationUpdates();
                    callback.onLocationError("定位超时，请检查GPS设置或稍后重试");
                }
            }, 30000); // 30 seconds timeout

        } catch (Exception e) {
            callback.onLocationError("获取位置失败: " + e.getMessage());
        }
    }

    private void convertLocationToAddress(Location location, LocationCallback callback) {
        // Run geocoding in background thread
        new Thread(() -> {
            try {
                Geocoder geocoder = new Geocoder(CreatePostActivity.this, java.util.Locale.getDefault());
                java.util.List<Address> addresses = geocoder.getFromLocation(location.getLatitude(), location.getLongitude(), 1);

                final String locationName;
                if (addresses != null && !addresses.isEmpty()) {
                    Address address = addresses.get(0);
                    StringBuilder builder = new StringBuilder();

                    // Build readable address
                    if (address.getLocality() != null) {
                        builder.append(address.getLocality());
                    }
                    if (address.getSubLocality() != null) {
                        if (builder.length() > 0) builder.append(" ");
                        builder.append(address.getSubLocality());
                    } else if (address.getThoroughfare() != null) {
                        if (builder.length() > 0) builder.append(" ");
                        builder.append(address.getThoroughfare());
                    }

                    if (builder.length() == 0) {
                        // Fallback to country + admin area
                        if (address.getCountryName() != null) {
                            builder.append(address.getCountryName());
                        }
                        if (address.getAdminArea() != null) {
                            if (builder.length() > 0) builder.append(" ");
                            builder.append(address.getAdminArea());
                        }
                    }

                    locationName = builder.length() > 0 ? builder.toString() : "未知位置";
                } else {
                    locationName = "未知位置";
                }

                // Callback on main thread
                runOnUiThread(() -> callback.onLocationReceived(locationName));

            } catch (Exception e) {
                runOnUiThread(() -> callback.onLocationError("地址解析失败: " + e.getMessage()));
            }
        }).start();
    }

    private void stopLocationUpdates() {
        if (locationManager != null && locationListener != null) {
            try {
                locationManager.removeUpdates(locationListener);
            } catch (Exception e) {
                // Ignore if already removed
            }
            locationListener = null;
        }
    }

    private interface LocationCallback {
        void onLocationReceived(String locationName);
        void onLocationError(String error);
    }

    private static byte[] readAllBytes(java.io.InputStream is) throws java.io.IOException {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = is.read(buf)) != -1) {
            baos.write(buf, 0, r);
        }
        return baos.toByteArray();
    }

    private FrameLayout createThumbBox() {
        FrameLayout thumb = new FrameLayout(this);
        float density = getResources().getDisplayMetrics().density;
        int sizePx = (int) (120 * density + 0.5f);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(sizePx, sizePx);
        lp.setMargins(0, 0, (int)(8 * getResources().getDisplayMetrics().density), 0);
        thumb.setLayoutParams(lp);

        ImageView iv = new ImageView(this);
        iv.setId(View.generateViewId());
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        iv.setLayoutParams(ivLp);
        iv.setTag("thumb_image");
        thumb.addView(iv);

        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams((int)(24 * getResources().getDisplayMetrics().density),
                (int)(24 * getResources().getDisplayMetrics().density));
        closeLp.gravity = android.view.Gravity.END | android.view.Gravity.TOP;
        closeLp.setMargins(0, (int)(4 * getResources().getDisplayMetrics().density), (int)(4 * getResources().getDisplayMetrics().density), 0);
        close.setLayoutParams(closeLp);
        close.setBackgroundResource(android.R.color.transparent);
        thumb.addView(close);

        close.setOnClickListener(v -> {
            // 从容器移除该缩略图
            mediaContainer.removeView(thumb);
        });

        return thumb;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Clean up location services
        stopLocationUpdates();
    }
}


