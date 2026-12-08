package com.virhuman.testsdk.ui;

import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Toast;
import android.widget.VideoView;
import android.os.Handler;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.virhuman.testsdk.R;

public class VideoTutorialActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "extra_url";

    private VideoView videoView;
    private Button btnPlay;
    private Button btnPause;
    private Button btnReplay;
    private SeekBar seekBar;
    private Handler progressHandler = new Handler();
    private Runnable progressRunnable;
    private boolean userSeeking = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_tutorial);

        videoView = findViewById(R.id.video_view_tutorial);
        btnPlay = findViewById(R.id.btn_play);
        btnPause = findViewById(R.id.btn_pause);
        btnReplay = findViewById(R.id.btn_replay);

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null || url.trim().isEmpty()) {
            Toast.makeText(this, "未提供视频地址", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // 设置视频URI
        videoView.setVideoURI(Uri.parse(url));

        // 设置视频播放完成的监听器
        videoView.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer mp) {
                Toast.makeText(VideoTutorialActivity.this, "视频播放完成", Toast.LENGTH_SHORT).show();
            }
        });

        // 设置视频播放错误的监听器
        videoView.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer mp, int what, int extra) {
                Toast.makeText(VideoTutorialActivity.this, "视频播放失败", Toast.LENGTH_SHORT).show();
                return true;
            }
        });

        // 设置视频准备完成的监听器
        videoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer mp) {
                // 视频准备完成后自动开始播放
                videoView.start();
                Toast.makeText(VideoTutorialActivity.this, "视频开始播放", Toast.LENGTH_SHORT).show();
                try {
                    int duration = mp.getDuration();
                    if (seekBar != null && duration > 0) {
                        seekBar.setMax(duration);
                    }
                } catch (Exception ignored) {}

                // start progress updater
                startProgressUpdater();
            }
        });

        btnPlay.setOnClickListener(v -> {
            if (!videoView.isPlaying()) {
                videoView.start();
                Toast.makeText(VideoTutorialActivity.this, "开始播放", Toast.LENGTH_SHORT).show();
            }
        });

        btnPause.setOnClickListener(v -> {
            if (videoView.isPlaying()) {
                videoView.pause();
                Toast.makeText(VideoTutorialActivity.this, "已暂停", Toast.LENGTH_SHORT).show();
            }
        });

        btnReplay.setOnClickListener(v -> {
            videoView.seekTo(0);
            videoView.start();
            Toast.makeText(VideoTutorialActivity.this, "重新播放", Toast.LENGTH_SHORT).show();
        });
        
        // SeekBar handling
        seekBar = findViewById(R.id.seek_bar_video);
        if (seekBar != null) {
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        // show preview? just seek when user stops
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    userSeeking = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    userSeeking = false;
                    try {
                        int pos = seekBar.getProgress();
                        videoView.seekTo(pos);
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private void startProgressUpdater() {
        if (progressRunnable != null) return;
        progressRunnable = new Runnable() {
            @Override
            public void run() {
                try {
                    if (videoView != null && seekBar != null && !userSeeking) {
                        int pos = videoView.getCurrentPosition();
                        seekBar.setProgress(pos);
                    }
                } catch (Exception ignored) {}
                progressHandler.postDelayed(this, 500);
            }
        };
        progressHandler.post(progressRunnable);
    }

    private void stopProgressUpdater() {
        try {
            if (progressRunnable != null) {
                progressHandler.removeCallbacks(progressRunnable);
                progressRunnable = null;
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        if (videoView != null) {
            videoView.stopPlayback();
            videoView = null;
        }
        stopProgressUpdater();
        super.onDestroy();
    }
}




