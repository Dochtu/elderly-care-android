package com.virhuman.testsdk.fragments;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.graphics.Rect;
import android.graphics.Color;
import android.content.Context;
import android.view.inputmethod.InputMethodManager;
import android.view.WindowManager;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Intent;
import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat; // [MODIFIED] 引入 ContextCompat
import androidx.fragment.app.Fragment;

import com.iflytek.avalibrary.AvatarPlatform;
import com.iflytek.avalibrary.AvatarPlayController;
import com.iflytek.avalibrary.IAvatarListener;
import com.iflytek.avalibrary.constant.AvatarError;
import com.iflytek.avalibrary.params.AvatarParams;
import com.iflytek.avalibrary.params.TextParams;
import com.iflytek.avalibrary.params.AudioParams;
import com.iflytek.avalibrary.videoplayer.params.StreamPlayerParams;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import com.iflytek.avalibrary.videoplayer.rt.interfaces.IStreamPlayer;
import com.iflytek.ys.core.recorder.AudioRecorder;
import com.virhuman.testsdk.R;
import com.virhuman.testsdk.config.AvatarConfig;
import com.virhuman.testsdk.utils.AvatarUtils;
import com.virhuman.testsdk.utils.PermissionUtils;
import com.virhuman.testsdk.ui.AvatarSelectActivity;

import java.nio.charset.StandardCharsets; // [MODIFIED] 引入标准字符集

/**
 * 首页Fragment - 虚拟人居中展示 + 快捷提示语 + 文字/语音交互
 */
public class HomeFragment extends Fragment {
    private static final String TAG = "HomeFragment";
    private static final long FIRST_FRAME_TIMEOUT_MS = 60000L;

    // [MODIFIED] 提取硬编码的兜底默认值为常量
    private static final String DEFAULT_ANCHOR_ID = "110026013";
    private static final String DEFAULT_VCN = "x4_mingge";

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Runnable firstFrameTimeoutRunnable;
    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private Runnable delayedStartRunnable;
    private long recordPressStartTime = 0L;
    private static final long MIN_PRESS_TO_START_RECORD_MS = 250L;
    private boolean hasCreatedView = false;

    // 最大重试次数限制
    private static final int MAX_RETRY_COUNT = 3;
    private volatile int retryCount = 0; // [MODIFIED] 增加 volatile 确保多线程安全

    // UI
    private FrameLayout videoViewAva;
    private ImageView ivAvatarBg;
    private ImageButton btnHistory;
    private ImageButton btnSwitchAvatar;
    private TextView tvStatus;
    private EditText etInputText;
    private ImageButton btnSend;
    private ImageButton btnVoiceRecord;
    private Button btnStartRecordCtrl;
    private Button btnStopRecordCtrl;
    private ViewGroup audioOverlayContainer;

    private TextView chipWeather;
    private TextView chipSchedule;
    private TextView chipMedicine;

    // SDK
    private IStreamPlayer player;
    private AudioRecorder recorder;

    // state - [MODIFIED] 全部加上 volatile，因为涉及 SDK 回调子线程和 UI 线程并发读写
    private volatile boolean isInitialized = false;
    private volatile boolean isPlayerCreated = false;
    private volatile boolean isStarted = false;
    private volatile boolean isRecording = false;
    private volatile boolean isStarting = false;
    private volatile boolean isAvatarStarted = false;
    private volatile boolean pendingStartRecordAfterStart = false;
    private volatile boolean isNlpResponded = false;

    private Runnable nlpTimeoutCheck = null;
    private volatile long lastSendTextTime = 0; // [MODIFIED]
    private View rootViewChild;
    private boolean keyboardVisible = false;
    private ViewTreeObserver.OnGlobalLayoutListener keyboardListener;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        try {
            if (getActivity() != null) {
                getActivity().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        } catch (Exception ignored) {
        }

        initViews(view);
        setListeners();
        setupKeyboardListener(view);

        view.setOnTouchListener((v, event) -> handleTouchEvent(event));

        if (getActivity() != null) {
            if (!PermissionUtils.hasRequiredPermissions(getActivity())) {
                PermissionUtils.requestRequiredPermissions(getActivity());
                updateStatus("请授予麦克风/存储等权限后再开始交互");
            } else {
                videoViewAva.post(() -> {
                    if (getActivity() != null && !getActivity().isFinishing() && isAdded()) {
                        if (!isStarted && !isStarting) {
                            oneKeyStartAvatar();
                        }
                    }
                });
            }
        }

        hasCreatedView = true;
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (hasCreatedView && getActivity() != null && !isStarted && !isStarting
                && PermissionUtils.hasRequiredPermissions(getActivity())) {
            if (videoViewAva != null) {
                videoViewAva.post(() -> {
                    if (getActivity() != null && !getActivity().isFinishing() && isAdded()) {
                        if (!isStarted && !isStarting) {
                            oneKeyStartAvatar();
                        }
                    }
                });
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        try {
            if (uiHandler != null) {
                uiHandler.removeCallbacksAndMessages(null);
            }
            if (recordHandler != null) {
                recordHandler.removeCallbacksAndMessages(null);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // 关键修复: HomeFragment被隐藏（切换到其他tab）时，必须从Activity层级清理录音按钮覆盖层，
        // 否则覆盖层在其他Fragment页面上依然可见。
        if (hidden) {
            hideAudioInteractionButtons();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 100 && resultCode == Activity.RESULT_OK) {
            applySavedBackground();
            try {
                if (getActivity() != null && getView() != null) {
                    String name = AvatarSelectActivity.getSelectedAvatarName(getActivity());
                    if (name != null && !name.trim().isEmpty()) {
                        TextView tvGreeting = getView().findViewById(R.id.tv_greeting);
                        if (tvGreeting != null) {
                            tvGreeting.setText("爷爷奶奶好！我是" + name + "，今天想聊点什么呢？");
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            Log.d(TAG, "形象/背景切换结果已处理，准备重启虚拟人...");
            restartAvatar();
        }
    }

    private void restartAvatar() {
        Log.d(TAG, "开始重启虚拟人以应用新形象...");
        cancelFirstFrameWatchdog();

        try {
            stopAvatar(false);
        } catch (Exception ignored) {
        }

        if (player != null) {
            try {
                player.stopPlay(false);
            } catch (Exception ignored) {
            }
            player = null;
        }
        isPlayerCreated = false;

        if (recorder != null) {
            try {
                if (isRecording) {
                    recorder.stopRecord();
                }
            } catch (Exception ignored) {
            }
            recorder = null;
        }
        isRecording = false;

        isStarted = false;
        isAvatarStarted = false;
        isStarting = false;
        isNlpResponded = false;
        retryCount = 0;

        updateStatus("正在切换虚拟人...");
        updateUIState();

        uiHandler.postDelayed(() -> {
            if (isAdded() && getActivity() != null && !getActivity().isFinishing()) {
                oneKeyStartAvatar();
            }
        }, 300);
    }

    private void initViews(View view) {
        videoViewAva = view.findViewById(R.id.video_view_ava);
        ivAvatarBg = view.findViewById(R.id.iv_avatar_bg);
        if (getActivity() != null) {
            int historyResId = getResources().getIdentifier("btn_history", "id", getActivity().getPackageName());
            if (historyResId != 0) {
                btnHistory = view.findViewById(historyResId);
            } else {
                btnHistory = null;
            }
        }
        btnSwitchAvatar = view.findViewById(R.id.btn_switch_avatar);
        tvStatus = view.findViewById(R.id.tv_status);
        etInputText = view.findViewById(R.id.et_input_text);
        btnSend = view.findViewById(R.id.btn_send);
        btnVoiceRecord = view.findViewById(R.id.btn_voice_record);

        chipWeather = view.findViewById(R.id.chip_weather);
        chipSchedule = view.findViewById(R.id.chip_schedule);
        chipMedicine = view.findViewById(R.id.chip_medicine);

        updateUIState();
        updateStatus("准备就绪，正在唤醒虚拟人...");
        applySavedBackground();
        try {
            if (getActivity() != null) {
                String name = AvatarSelectActivity.getSelectedAvatarName(getActivity());
                if (name != null && !name.trim().isEmpty()) {
                    TextView tvGreeting = view.findViewById(R.id.tv_greeting);
                    if (tvGreeting != null) {
                        tvGreeting.setText("爷爷奶奶好！我是" + name + "，今天想聊点什么呢？");
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void setListeners() {
        if (btnHistory != null && getActivity() != null) {
            btnHistory.setOnClickListener(v -> Toast.makeText(getActivity(), "历史对话页暂未实现", Toast.LENGTH_SHORT).show());
        }
        if (getActivity() != null) {
            btnSwitchAvatar.setOnClickListener(v -> {
                Intent intent = new Intent(getActivity(), AvatarSelectActivity.class);
                startActivityForResult(intent, 100);
            });
        }

        btnSend.setOnClickListener(v -> sendTextFromInput());

        if (etInputText != null) {
            etInputText.setOnFocusChangeListener((v, hasFocus) -> {
                if (getActivity() == null || !(getActivity() instanceof com.virhuman.testsdk.ui.MainContainerActivity))
                    return;
                com.virhuman.testsdk.ui.MainContainerActivity mainActivity = (com.virhuman.testsdk.ui.MainContainerActivity) getActivity();
                if (hasFocus) {
                    Log.d(TAG, "EditText获得焦点，隐藏导航栏");
                    mainActivity.hideBottomNavigation();
                } else {
                    Log.d(TAG, "EditText失去焦点，显示导航栏");
                    mainActivity.showBottomNavigation();
                }
            });

            etInputText.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    if (getActivity() instanceof com.virhuman.testsdk.ui.MainContainerActivity) {
                        Log.d(TAG, "触摸输入框，确保隐藏导航栏");
                        ((com.virhuman.testsdk.ui.MainContainerActivity) getActivity()).hideBottomNavigation();
                    }
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    etInputText.requestFocus();
                    if (getActivity() != null) {
                        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getActivity()
                                .getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.showSoftInput(etInputText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        }
                    }
                }
                return false;
            });
        }

        btnVoiceRecord.setOnClickListener(v -> {
            try {
                if (getActivity() == null)
                    return;
                if (!PermissionUtils.hasRequiredPermissions(getActivity())) {
                    Toast.makeText(getActivity(), "请先授予麦克风权限", Toast.LENGTH_SHORT).show();
                    PermissionUtils.requestRequiredPermissions(getActivity());
                    pendingStartRecordAfterStart = true;
                    return;
                }
                if (recorder == null) {
                    createRecorder();
                }
                showAudioInteractionButtons();
            } catch (Exception e) {
                Log.w(TAG, "voice button click failed", e);
                if (getActivity() != null) {
                    Toast.makeText(getActivity(), "创建录音器失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }
        });

        chipWeather.setOnClickListener(v -> sendQuickPhrase(chipWeather.getText().toString()));
        chipSchedule.setOnClickListener(v -> sendQuickPhrase(chipSchedule.getText().toString()));
        chipMedicine.setOnClickListener(v -> sendQuickPhrase(chipMedicine.getText().toString()));
    }

    private void sendQuickPhrase(String text) {
        if (TextUtils.isEmpty(text))
            return;
        etInputText.setText(text);
        etInputText.setSelection(text.length());
        sendText(text);
    }

    private void sendTextFromInput() {
        if (getActivity() == null)
            return;
        String text = etInputText.getText().toString().trim();
        if (TextUtils.isEmpty(text)) {
            Toast.makeText(getActivity(), "请输入要发送的文字", Toast.LENGTH_SHORT).show();
            return;
        }
        hideKeyboardAndShowNav();
        sendText(text);
    }

    private void hideKeyboardAndShowNav() {
        try {
            Log.d(TAG, "hideKeyboardAndShowNav 开始执行");
            if (getActivity() == null || etInputText == null) {
                Log.w(TAG, "hideKeyboardAndShowNav: getActivity或etInputText为空");
                return;
            }
            InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(etInputText.getWindowToken(), 0);
                Log.d(TAG, "键盘已隐藏");
            }
            uiHandler.postDelayed(() -> {
                if (getActivity() instanceof com.virhuman.testsdk.ui.MainContainerActivity) {
                    ((com.virhuman.testsdk.ui.MainContainerActivity) getActivity()).showBottomNavigation();
                    Log.d(TAG, "导航栏已显示(延迟200ms)");
                }
            }, 200);
        } catch (Exception e) {
            Log.e(TAG, "hideKeyboardAndShowNav failed", e);
        }
    }

    private void sendText(String text) {
        if (getActivity() == null)
            return;
        if (!isStarted || !isAvatarStarted) {
            if (retryCount >= MAX_RETRY_COUNT) {
                String msg = "虚拟人启动已达最大重试次数，请检查网络和服务器配置";
                Toast.makeText(getActivity(), msg, Toast.LENGTH_LONG).show();
                updateStatus(msg);
                return;
            }
            Toast.makeText(getActivity(), "虚拟人尚未就绪，正在唤醒...", Toast.LENGTH_SHORT).show();
            if (!isStarting && PermissionUtils.hasRequiredPermissions(getActivity())) {
                oneKeyStartAvatar();
            }
            return;
        }

        if (!isInitialized) {
            Toast.makeText(getActivity(), "SDK未初始化，请等待初始化完成", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            AvatarPlayController controller = AvatarUtils.getControllerSafely();
            if (controller == null) {
                String errorMsg = "控制器未初始化 (错误码600001)";
                Toast.makeText(getActivity(), errorMsg, Toast.LENGTH_SHORT).show();
                isInitialized = false;
                isStarted = false;
                isAvatarStarted = false;
                return;
            }

            String vcn = AvatarSelectActivity.getSelectedVoiceId(getActivity());
            TextParams textParams = AvatarUtils.buildTextParams(text, true, vcn, true);
            if (textParams == null) {
                textParams = new TextParams();
                textParams.setNlp(false);
            }

            controller.writeText(text, textParams);
            lastSendTextTime = System.currentTimeMillis();
            etInputText.setText("");
            updateStatus("已发送：" + text);
            isNlpResponded = false;

            if (uiHandler != null) {
                if (nlpTimeoutCheck != null) {
                    uiHandler.removeCallbacks(nlpTimeoutCheck);
                }
                nlpTimeoutCheck = () -> {
                    if (isAdded() && !isNlpResponded) {
                        updateStatus("回复有点慢，请耐心等待...");
                    }
                };
                uiHandler.postDelayed(nlpTimeoutCheck, 8000);
            }
        } catch (Exception e) {
            Log.e(TAG, "✗ 发送文字失败", e);
            if (getActivity() != null) {
                Toast.makeText(getActivity(), "发送失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
            try {
                AvatarPlayController controller = AvatarUtils.getControllerSafely();
                if (controller != null) {
                    controller.writeText(text); // 回退纯TTS模式
                    etInputText.setText("");
                    updateStatus("已发送(驱动模式)：" + text);
                }
            } catch (Exception e2) {
                Log.e(TAG, "✗ 驱动模式也发送失败", e2);
            }
        }
    }

    private void showAudioInteractionButtons() {
        try {
            if (getActivity() == null || etInputText == null)
                return;
            etInputText.setVisibility(View.GONE);
            if (btnSend != null)
                btnSend.setVisibility(View.GONE);
            if (btnVoiceRecord != null)
                btnVoiceRecord.setVisibility(View.GONE);

            ViewGroup root = getActivity().findViewById(android.R.id.content);
            if (root == null)
                return;

            float density = getResources().getDisplayMetrics().density;
            View inputArea = getView().findViewById(R.id.input_area);
            int topMargin = 0;
            int overlayHeight = ViewGroup.LayoutParams.WRAP_CONTENT;

            if (inputArea != null) {
                try {
                    int[] locInput = new int[2];
                    int[] locRoot = new int[2];
                    inputArea.getLocationOnScreen(locInput);
                    root.getLocationOnScreen(locRoot);
                    topMargin = locInput[1] - locRoot[1];
                    overlayHeight = inputArea.getHeight() > 0 ? inputArea.getHeight() : (int) (56 * density);
                } catch (Exception ignored) {
                }
            } else {
                topMargin = root.getHeight() - (int) (density * 200);
                overlayHeight = (int) (56 * density);
            }

            if (audioOverlayContainer == null) {
                audioOverlayContainer = new FrameLayout(getActivity());
                audioOverlayContainer.setClickable(true);
                FrameLayout.LayoutParams overlayLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, overlayHeight);
                overlayLp.gravity = Gravity.TOP | Gravity.START;
                overlayLp.setMargins(0, topMargin, 0, 0);
                root.addView(audioOverlayContainer, overlayLp);
                audioOverlayContainer.bringToFront();
            } else {
                audioOverlayContainer.removeAllViews();
                try {
                    ViewGroup.LayoutParams lp = audioOverlayContainer.getLayoutParams();
                    if (lp instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                        flp.height = overlayHeight;
                        flp.topMargin = topMargin;
                        audioOverlayContainer.setLayoutParams(flp);
                    }
                } catch (Exception ignored) {
                }
                audioOverlayContainer.bringToFront();
            }

            LinearLayout btnLayout = new LinearLayout(getActivity());
            btnLayout.setOrientation(LinearLayout.HORIZONTAL);
            int pad = (int) (8 * density);
            btnLayout.setPadding(pad, pad, pad, pad);
            btnLayout.setBackgroundColor(Color.parseColor("#FFFFFF"));
            btnLayout.setGravity(Gravity.CENTER);

            btnStartRecordCtrl = new Button(getActivity());
            btnStartRecordCtrl.setText("开始录音");
            btnStartRecordCtrl.setAllCaps(false);
            btnStartRecordCtrl.setOnClickListener(v -> {
                if (getActivity() == null)
                    return;
                if (recorder == null) {
                    Toast.makeText(getActivity(), "正在创建录音器，请稍候后再点击开始", Toast.LENGTH_SHORT).show();
                    createRecorder();
                    return;
                }
                startVoiceRecord();
            });

            btnStopRecordCtrl = new Button(getActivity());
            btnStopRecordCtrl.setText("结束录音");
            btnStopRecordCtrl.setAllCaps(false);
            btnStopRecordCtrl.setOnClickListener(v -> {
                if (getActivity() == null)
                    return;
                if (!isRecording) {
                    Toast.makeText(getActivity(), "当前未处于录音状态", Toast.LENGTH_SHORT).show();
                } else {
                    stopVoiceRecord();
                }
                hideAudioInteractionButtons();
            });

            LinearLayout.LayoutParams childLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int childMargin = (int) (12 * density);
            childLp.setMargins(childMargin, 0, childMargin, 0);

            btnLayout.addView(btnStartRecordCtrl, childLp);
            btnLayout.addView(btnStopRecordCtrl, childLp);

            FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            btnLp.gravity = Gravity.CENTER;
            audioOverlayContainer.addView(btnLayout, btnLp);

            // [MODIFIED] 使用 ContextCompat 替换弃用的 getResources().getDrawable()
            try {
                btnStartRecordCtrl.setBackground(ContextCompat.getDrawable(getActivity(), R.drawable.bg_rounded_green));
                btnStartRecordCtrl.setTextColor(Color.WHITE);
                btnStartRecordCtrl.setPadding(20, 10, 20, 10);
                btnStartRecordCtrl.setMinWidth(120);
                btnStartRecordCtrl.setMinHeight(48);

                btnStopRecordCtrl.setBackground(ContextCompat.getDrawable(getActivity(), R.drawable.bg_rounded_red));
                btnStopRecordCtrl.setTextColor(Color.WHITE);
                btnStopRecordCtrl.setPadding(20, 10, 20, 10);
                btnStopRecordCtrl.setMinWidth(120);
                btnStopRecordCtrl.setMinHeight(48);
            } catch (Exception e) {
                Log.w(TAG, "设置录音按钮背景失败", e);
            }
            audioOverlayContainer.setVisibility(View.VISIBLE);
        } catch (Throwable t) {
            Log.w(TAG, "showAudioInteractionButtons failed", t);
        }
    }

    private void hideAudioInteractionButtons() {
        try {
            if (btnStartRecordCtrl != null)
                btnStartRecordCtrl.setVisibility(View.GONE);
            if (btnStopRecordCtrl != null)
                btnStopRecordCtrl.setVisibility(View.GONE);
            if (etInputText != null)
                etInputText.setVisibility(View.VISIBLE);
            if (btnSend != null)
                btnSend.setVisibility(View.VISIBLE);
            if (btnVoiceRecord != null)
                btnVoiceRecord.setVisibility(View.VISIBLE);

            // [MODIFIED] 彻底从父布局中移除，防止内存泄漏
            if (audioOverlayContainer != null) {
                audioOverlayContainer.removeAllViews();
                audioOverlayContainer.setVisibility(View.GONE);
                if (getActivity() != null) {
                    ViewGroup root = getActivity().findViewById(android.R.id.content);
                    if (root != null) {
                        root.removeView(audioOverlayContainer);
                    }
                }
            }
            audioOverlayContainer = null;
            btnStartRecordCtrl = null;
            btnStopRecordCtrl = null;
        } catch (Throwable t) {
            Log.w(TAG, "hideAudioInteractionButtons failed", t);
        }
    }

    private void oneKeyStartAvatar() {
        if (getActivity() == null)
            return;
        if (isStarted)
            return;
        if (isStarting)
            return;

        if (retryCount >= MAX_RETRY_COUNT) {
            String msg = "虚拟人启动已达最大重试次数(" + MAX_RETRY_COUNT + ")，请检查网络和讯飞控制台配置";
            updateStatus(msg);
            Toast.makeText(getActivity(), msg, Toast.LENGTH_LONG).show();
            return;
        }

        if (!PermissionUtils.hasRequiredPermissions(getActivity())) {
            updateStatus("请先授予权限");
            PermissionUtils.requestRequiredPermissions(getActivity());
            return;
        }

        isStarting = true;
        updateStatus("正在唤醒虚拟人...");
        updateUIState();

        String appId = AvatarConfig.DEFAULT_APP_ID;
        String apiKey = AvatarConfig.DEFAULT_API_KEY;
        String apiSecret = AvatarConfig.DEFAULT_API_SECRET;

        if (TextUtils.isEmpty(appId) || TextUtils.isEmpty(apiKey) || TextUtils.isEmpty(apiSecret)) {
            updateStatus("请先在 local.properties 配置 avatar.appId / avatar.apiKey / avatar.apiSecret");
            Toast.makeText(getActivity(), "请先配置 SDK 参数", Toast.LENGTH_LONG).show();
            isStarting = false;
            updateUIState();
            return;
        }

        boolean sdkInitialized = AvatarUtils.isSDKInitialized();
        if (sdkInitialized && isInitialized) {
            AvatarPlayController controller = AvatarUtils.getControllerSafely();
            if (controller != null) {
                createPlayerAndStart();
                return;
            } else {
                isInitialized = false;
            }
        }

        final Activity activity = getActivity();
        boolean initStarted = AvatarUtils.initializeSDK(activity, appId, apiKey, apiSecret,
                (code, desc) -> {
                    if (activity == null || activity.isFinishing())
                        return;
                    activity.runOnUiThread(() -> {
                        if (!isAdded())
                            return;
                        if (AvatarError.SUCCESS.getErrorCode().equals(code)) {
                            AvatarPlayController controller = AvatarUtils.getControllerSafely();
                            if (controller == null) {
                                isStarting = false;
                                updateStatus("SDK初始化成功，但控制器不可用");
                                updateUIState();
                                return;
                            }
                            isInitialized = true;
                            createPlayerAndStart();
                        } else {
                            isStarting = false;
                            updateStatus("SDK初始化失败: " + desc + " (code: " + code + ")");
                            updateUIState();
                        }
                    });
                });

        if (!initStarted) {
            isStarting = false;
            updateStatus("SDK初始化启动失败，请检查配置参数");
            updateUIState();
        }
    }

    private void createPlayerAndStart() {
        updateStatus("正在创建播放器...");

        if (videoViewAva == null || !videoViewAva.isAttachedToWindow()) {
            uiHandler.postDelayed(() -> createPlayerAndStart(), 300);
            return;
        }

        IAvatarListener playerListener = new IAvatarListener() {
            @Override
            public void onResult(String dataType, byte[] data, String extra) {
                // ... 省略非核心日志打印
            }

            @Override
            public void onEvent(String eventType, String extra) {
                if (getActivity() == null || !isAdded())
                    return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded())
                        return;
                    if ("first_frame".equals(eventType)) {
                        updateStatus("虚拟人已就绪");
                        cancelFirstFrameWatchdog();
                        retryCount = 0;
                        applySavedBackground();
                    }
                });
            }

            @Override
            public void onError(String errorCode, String errorDesc, String extra) {
                if (getActivity() == null || !isAdded())
                    return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded())
                        return;
                    String errorMsg = "播放器错误: " + errorDesc;
                    updateStatus(errorMsg);

                    if ("700003".equals(errorCode) || "700004".equals(errorCode)) {
                        if (retryCount < MAX_RETRY_COUNT) {
                            retryCount++;
                            if (getActivity() != null) {
                                Toast.makeText(getActivity(), "播放器异常，正在自动重试...", Toast.LENGTH_SHORT).show();
                            }
                            if (isStarted || isStarting) {
                                uiHandler.postDelayed(() -> {
                                    if (!isStarting) {
                                        // [MODIFIED] 注意这里的入参，传 false 代表只断开不销毁平台
                                        stopAvatar(false);
                                        uiHandler.postDelayed(() -> {
                                            if (!isStarting && isInitialized) {
                                                isStarting = true;
                                                createPlayerAndStart();
                                            } else if (!isStarting) {
                                                oneKeyStartAvatar();
                                            }
                                        }, 800);
                                    }
                                }, 500);
                            }
                        } else {
                            updateStatus("虚拟人连接超时，请检查网络后重新进入页面");
                            isStarting = false;
                            updateUIState();
                        }
                    }
                });
            }
        };

        try {
            if (getActivity() == null)
                return;
            videoViewAva.requestLayout();
            player = AvatarUtils.createStreamPlayer(getActivity(), videoViewAva, playerListener);

            if (player == null) {
                isStarting = false;
                updateStatus("播放器创建失败");
                updateUIState();
                return;
            }

            isPlayerCreated = true;
            startFirstFrameWatchdog();

            videoViewAva.post(() -> {
                if (getActivity() != null && !getActivity().isFinishing() && isAdded()) {
                    startAvatarWithParams();
                }
            });
        } catch (Exception e) {
            isStarting = false;
            updateStatus("播放器创建异常: " + e.getMessage());
            updateUIState();
        }
    }

    private void startFirstFrameWatchdog() {
        cancelFirstFrameWatchdog();
        firstFrameTimeoutRunnable = () -> {
            if (!isStarted && !isStarting)
                return;
            updateStatus("加载超时：未收到首帧（可尝试重试/检查网络）");
            if (getActivity() != null) {
                Toast.makeText(getActivity(), "虚拟人加载超时，请检查网络后重试", Toast.LENGTH_LONG).show();
            }
        };
        uiHandler.postDelayed(firstFrameTimeoutRunnable, FIRST_FRAME_TIMEOUT_MS);
    }

    private void cancelFirstFrameWatchdog() {
        if (firstFrameTimeoutRunnable != null) {
            uiHandler.removeCallbacks(firstFrameTimeoutRunnable);
            firstFrameTimeoutRunnable = null;
        }
    }

    private void startAvatarWithParams() {
        if (getActivity() == null)
            return;
        updateStatus("正在启动虚拟人...");

        if (!isInitialized) {
            isStarting = false;
            updateStatus("SDK未初始化，无法启动虚拟人");
            updateUIState();
            return;
        }

        try {
            AvatarPlayController controller = AvatarUtils.getControllerSafely();
            if (controller == null) {
                isStarting = false;
                updateStatus("获取控制器失败");
                isInitialized = false;
                updateUIState();
                return;
            }

            String anchorId = AvatarSelectActivity.getSelectedAvatarId(getActivity());
            String vcn = AvatarSelectActivity.getSelectedVoiceId(getActivity());

            // [MODIFIED] 使用常量替代硬编码兜底
            if (android.text.TextUtils.isEmpty(anchorId)) {
                anchorId = DEFAULT_ANCHOR_ID;
            }
            if (android.text.TextUtils.isEmpty(vcn)) {
                vcn = DEFAULT_VCN;
            }

            AvatarParams params = AvatarUtils.buildDefaultParams(anchorId, vcn);
            try {
                AvatarParams.Avatar avatarCfg = params.getAvatar();
                if (avatarCfg != null && videoViewAva != null) {
                    int vw = videoViewAva.getWidth() > 0 ? videoViewAva.getWidth() : videoViewAva.getMeasuredWidth();
                    int vh = videoViewAva.getHeight() > 0 ? videoViewAva.getHeight() : videoViewAva.getMeasuredHeight();
                    if (vw > 0 && vh > 0) {
                        avatarCfg.setWidth(vw);
                        avatarCfg.setHeight(vh);
                    }
                }
            } catch (Exception ignored) {
            }

            if (params == null) {
                isStarting = false;
                updateStatus("参数构建失败");
                updateUIState();
                return;
            }

            controller.setGlobalParams(params);

            if (player == null) {
                isStarting = false;
                updateStatus("播放器未创建");
                updateUIState();
                return;
            }

            try {
                controller.setStreamPlayer(player);
            } catch (Throwable t) {
                isStarting = false;
                updateStatus("虚拟人核心引擎挂载失败(请检查so库配置或混淆)");
                updateUIState();
                cancelFirstFrameWatchdog();
                return;
            }

            controller.addAvatarListener(new IAvatarListener() {
                @Override
                public void onResult(String dataType, byte[] data, String extra) {
                    if (data == null || data.length == 0)
                        return;
                    try {
                        // [MODIFIED] 规范化字符集转换
                        String result = new String(data, StandardCharsets.UTF_8);
                        if ("asr".equals(dataType)) {
                            if (getActivity() != null && isAdded()) {
                                getActivity().runOnUiThread(() -> {
                                    if (isAdded())
                                        updateStatus("你说：" + result);
                                });
                            }
                        } else if ("nlp".equals(dataType)) {
                            isNlpResponded = true;
                            if (nlpTimeoutCheck != null && uiHandler != null) {
                                uiHandler.removeCallbacks(nlpTimeoutCheck);
                            }
                            if (getActivity() != null && isAdded()) {
                                getActivity().runOnUiThread(() -> {
                                    if (isAdded())
                                        updateStatus("虚拟人回复：" + result);
                                });
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "处理回调数据失败", e);
                    }
                }

                @Override
                public void onEvent(String eventType, String extra) {
                    if (getActivity() == null || !isAdded())
                        return;
                    getActivity().runOnUiThread(() -> {
                        if (!isAdded())
                            return;
                        if ("frame_start".equals(eventType)) {
                            isNlpResponded = true;
                            if (nlpTimeoutCheck != null && uiHandler != null) {
                                uiHandler.removeCallbacks(nlpTimeoutCheck);
                            }
                            updateStatus("虚拟人正在回复...");
                        } else if ("frame_end".equals(eventType)) {
                            updateStatus("可以继续和我聊天啦～");
                        }
                    });
                }

                @Override
                public void onError(String errorCode, String errorDesc, String extra) {
                    if (getActivity() == null || !isAdded())
                        return;
                    getActivity().runOnUiThread(() -> {
                        if (!isAdded())
                            return;
                        String errorMsg = "错误: " + errorDesc;
                        updateStatus(errorMsg);

                        if ("11203".equals(errorCode)) {
                            retryCount++;
                            isStarted = false;
                            isAvatarStarted = false;
                            isStarting = false;
                            stopAvatar(false);
                            updateUIState();
                            if (retryCount < MAX_RETRY_COUNT) {
                                uiHandler.postDelayed(() -> {
                                    if (isAdded() && getActivity() != null && !isStarted && !isStarting) {
                                        oneKeyStartAvatar();
                                    }
                                }, retryCount * 1000L);
                            } else {
                                updateStatus("认证失败(11203)：已达最大重试次数，请检查凭据");
                            }
                        } else if ("10170".equals(errorCode)) {
                            Log.e(TAG, "错误码10170表示会话无效(session is invalid)，需要重新初始化虚拟人");
                            Log.e(TAG, "当前SID: " + extra);
                            isStarted = false;
                            isAvatarStarted = false;
                            isStarting = false;
                            stopAvatar(false);
                            updateUIState();
                            if (retryCount < MAX_RETRY_COUNT) {
                                uiHandler.postDelayed(() -> {
                                    if (isAdded() && getActivity() != null && !isStarted && !isStarting) {
                                        oneKeyStartAvatar();
                                    }
                                }, retryCount * 1000L);
                            } else {
                                updateStatus("会话失效(10170)：已达最大重试次数");
                            }
                        }
                    });
                }
            });

            controller.start();
            isStarted = true;
            isAvatarStarted = true;

            try {
                if (PermissionUtils.hasRequiredPermissions(getActivity())) {
                    createRecorder();
                } else {
                    PermissionUtils.requestRequiredPermissions(getActivity());
                }
            } catch (Exception e) {
                Log.w(TAG, "启动后创建录音器失败", e);
            }

            try {
                if (pendingStartRecordAfterStart && PermissionUtils.hasRequiredPermissions(getActivity())) {
                    if (recorder == null)
                        createRecorder();
                    pendingStartRecordAfterStart = false;
                }
            } catch (Exception ignored) {
            }

            isStarting = false;
            updateStatus("可以开始和我聊天啦～");
            updateUIState();
        } catch (Exception e) {
            isStarting = false;
            updateStatus("启动失败: " + e.getMessage());
            updateUIState();
        }
    }

    private void createRecorder() {
        try {
            if (getActivity() == null || !isInitialized)
                return;

            AudioRecorder audioRecorder = new AudioRecorder(
                    MediaRecorder.AudioSource.MIC,
                    16000,
                    AudioFormat.ENCODING_PCM_16BIT,
                    AudioFormat.CHANNEL_IN_MONO);

            this.recorder = audioRecorder;

            if (player != null) {
                try {
                    StreamPlayerParams params = player.getPlayerParams();
                    if (params != null) {
                        params.setAudioSessionId(audioRecorder.getAudioSessionId());
                        player.setPlayerParams(params);
                    }
                } catch (Throwable ignored) {
                }
            }

            AudioParams audioParams = new AudioParams();
            try {
                audioParams.setNlp(true);
            } catch (Throwable ignored) {
            }
            try {
                AvatarParams.ASR asr = new AvatarParams.ASR();
                asr.setFullDuplex(0);
                audioParams.setASR(asr);
            } catch (Throwable ignored) {
            }

            AvatarPlayController controller = AvatarPlatform.getController();
            if (controller != null) {
                try {
                    controller.setAudioRecorder(audioRecorder, audioParams);
                } catch (Throwable t) {
                    Log.e(TAG, "将录音器设置到控制器失败", t);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "创建录音器失败", e);
        }
    }

    private void startVoiceRecord() {
        if (getActivity() == null || !isStarted || isRecording)
            return;
        try {
            AvatarPlayController controller = AvatarUtils.getControllerSafely();
            if (controller == null || controller.getRecorder() == null)
                return;

            try {
                controller.interrupt();
            } catch (Throwable ignored) {
            }

            boolean started = controller.getRecorder().startRecord();
            if (started) {
                isRecording = true;
                btnVoiceRecord.setSelected(true);
                updateStatus("正在录音，请说话...");
            } else {
                Toast.makeText(getActivity(), "录音开启失败：请检查权限或麦克风", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "开始录音失败", e);
        }
    }

    private void stopVoiceRecord() {
        if (!isRecording)
            return;
        try {
            AvatarPlayController controller = AvatarUtils.getControllerSafely();
            if (controller != null && controller.getRecorder() != null) {
                controller.getRecorder().stopRecord();
            }
        } catch (Exception e) {
            Log.e(TAG, "停止录音失败", e);
        } finally {
            isRecording = false;
            btnVoiceRecord.setSelected(false);
            updateStatus("录音已停止，等待识别结果...");
        }
    }

    private void updateUIState() {
        if (etInputText != null)
            etInputText.setEnabled(true);
        if (btnSend != null)
            btnSend.setEnabled(true);
        if (btnVoiceRecord != null)
            btnVoiceRecord.setEnabled(isStarted && !isStarting);
    }

    private void updateStatus(String status) {
        if (tvStatus != null)
            tvStatus.setText(status);
    }

    private boolean handleTouchEvent(MotionEvent ev) {
        if (getActivity() == null)
            return false;
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            View v = getActivity().getCurrentFocus();
            if (v instanceof EditText) {
                Rect outRect = new Rect();
                v.getGlobalVisibleRect(outRect);
                if (!outRect.contains((int) ev.getRawX(), (int) ev.getRawY())) {
                    hideKeyboard();
                    v.clearFocus();
                }
            }
        }
        return false;
    }

    private void hideKeyboard() {
        if (getActivity() == null)
            return;
        View view = getActivity().getCurrentFocus();
        if (view == null)
            return;
        InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void setupKeyboardListener(View view) {
        if (getActivity() == null)
            return;
        final ViewGroup content = getActivity().findViewById(android.R.id.content);
        if (content == null)
            return;

        keyboardListener = new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                Rect r = new Rect();
                content.getWindowVisibleDisplayFrame(r);
                int screenHeight = content.getRootView().getHeight();
                int keypadHeight = screenHeight - r.bottom;
                boolean isKeyboardShowing = keypadHeight > screenHeight * 0.15;
                if (isKeyboardShowing != keyboardVisible) {
                    keyboardVisible = isKeyboardShowing;
                    Log.d(TAG, "键盘状态变化: " + (isKeyboardShowing ? "显示" : "隐藏"));
                    if (!isKeyboardShowing && getActivity() instanceof com.virhuman.testsdk.ui.MainContainerActivity) {
                        Log.d(TAG, "键盘隐藏，显示导航栏");
                        ((com.virhuman.testsdk.ui.MainContainerActivity) getActivity()).showBottomNavigation();
                    }
                }
            }
        };
        content.getViewTreeObserver().addOnGlobalLayoutListener(keyboardListener);
    }

    private void applySavedBackground() {
        if (ivAvatarBg == null || getActivity() == null)
            return;
        try {
            int bgRes = AvatarSelectActivity.getSelectedBgRes(getActivity());



            if (bgRes == -1){
                //默认显示第一张背景图
                bgRes = R.drawable.background1;
            }
            ivAvatarBg.setImageResource(bgRes) ;
            ivAvatarBg.setVisibility(bgRes);

        } catch (Exception e) {
            ivAvatarBg.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        hasCreatedView = false;
        hideAudioInteractionButtons(); // [MODIFIED] 复用方法彻底销毁悬浮窗以防泄漏

        try {
            if (uiHandler != null)
                uiHandler.removeCallbacksAndMessages(null);
            if (recordHandler != null)
                recordHandler.removeCallbacksAndMessages(null);
        } catch (Exception ignored) {
        }

        firstFrameTimeoutRunnable = null;
        delayedStartRunnable = null;

        try {
            stopAvatar(false);
        } catch (Exception ignored) {
        }

        if (player != null) {
            try {
                player.stopPlay(false);
            } catch (Exception ignored) {
            }
            player = null;
        }
        if (recorder != null) {
            if (isRecording) {
                try {
                    recorder.stopRecord();
                } catch (Exception ignored) {
                }
            }
            recorder = null;
        }
        isRecording = false;

        try {
            if (getActivity() != null && keyboardListener != null) {
                ViewGroup content = getActivity().findViewById(android.R.id.content);
                if (content != null) {
                    content.getViewTreeObserver().removeOnGlobalLayoutListener(keyboardListener);
                }
            }
            keyboardListener = null;
        } catch (Exception ignored) {
        }
    }

    private void stopAvatar(boolean destroy) {
        try {
            AvatarPlayController controller = AvatarPlatform.getController();
            if (controller != null) {
                // 使用封装好的工具类安全停止虚拟人控制器与连线
                AvatarUtils.safeStopController();
            }
        } catch (Exception e) {
            Log.w(TAG, "停止虚拟人失败", e);
        }

        isStarted = false;
        isAvatarStarted = false;

        // [MODIFIED] 核心修复：移除不存在的全局静态销毁方法
        // Fragment 销毁或页面切换时，只需将初始化状态重置，让下次进入时能重新触发 oneKeyStartAvatar() 即可
        if (destroy) {
            isInitialized = false;
        }
    }
}