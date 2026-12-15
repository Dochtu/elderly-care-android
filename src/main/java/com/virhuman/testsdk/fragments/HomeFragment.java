package com.virhuman.testsdk.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.avatar.AvatarSessionController;
import com.virhuman.testsdk.avatar.AvatarSessionState;
import com.virhuman.testsdk.ui.AvatarSelectActivity;
import com.virhuman.testsdk.ui.MainContainerActivity;

/**
 * 首页 Fragment - 虚拟人展示 + 快捷提示语 + 文字/语音交互：
 * 音视频链路与显式状态机（sealed interface AvatarSessionState）统一由 AvatarSessionController 托管，
 * Fragment 仅负责视图绑定、软键盘导航栏联动及生命周期释放。
 */
public class HomeFragment extends Fragment {
    private static final String TAG = "HomeFragment";
    private static final int REQUEST_SELECT_AVATAR = 100;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean hasCreatedView = false;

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

    private boolean keyboardVisible = false;
    private ViewTreeObserver.OnGlobalLayoutListener keyboardListener;

    private AvatarSessionController sessionController;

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

        sessionController = new AvatarSessionController(new AvatarSessionController.Listener() {
            @Override
            public void onStateChanged(@NonNull AvatarSessionState state) {
                if (!isAdded()) return;
                applySessionStateToViews(state);
            }

            @Override
            public void onStatusMessage(@NonNull String message) {
                if (!isAdded()) return;
                updateStatus(message);
            }

            @Override
            public void onToastMessage(@NonNull String message) {
                if (!isAdded() || getContext() == null) return;
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFirstFrameRendered() {
                if (!isAdded()) return;
                applySavedBackground();
            }
        });

        initViews(view);
        setListeners();
        setupKeyboardListener();

        view.setOnTouchListener((v, event) -> handleTouchEvent(event));

        if (videoViewAva != null) {
            videoViewAva.post(this::triggerStartAvatarIfEligible);
        }

        hasCreatedView = true;
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (hasCreatedView && videoViewAva != null && !isHidden()) {
            videoViewAva.post(this::triggerStartAvatarIfEligible);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        uiHandler.removeCallbacksAndMessages(null);
        if (sessionController != null) {
            sessionController.onPause();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) {
            hideAudioInteractionButtons();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SELECT_AVATAR && resultCode == Activity.RESULT_OK) {
            applySavedBackground();
            refreshGreetingName(getView());
            Activity act = getActivity();
            if (act != null && videoViewAva != null && sessionController != null) {
                sessionController.restartSession(
                        act,
                        videoViewAva,
                        AvatarSelectActivity.getSelectedAvatarId(act),
                        AvatarSelectActivity.getSelectedVoiceId(act)
                );
            }
        }
    }

    private void triggerStartAvatarIfEligible() {
        Activity act = getActivity();
        if (act == null || act.isFinishing() || !isAdded() || videoViewAva == null || sessionController == null) {
            return;
        }
        AvatarSessionState state = sessionController.getCurrentState();
        if (!state.isSessionReady() && !state.isConnectingOrInitializing()) {
            sessionController.startSession(
                    act,
                    videoViewAva,
                    AvatarSelectActivity.getSelectedAvatarId(act),
                    AvatarSelectActivity.getSelectedVoiceId(act)
            );
        }
    }

    private void initViews(View view) {
        videoViewAva = view.findViewById(R.id.video_view_ava);
        ivAvatarBg = view.findViewById(R.id.iv_avatar_bg);
        if (getActivity() != null) {
            int historyResId = getResources().getIdentifier("btn_history", "id", getActivity().getPackageName());
            btnHistory = historyResId != 0 ? view.findViewById(historyResId) : null;
        }
        btnSwitchAvatar = view.findViewById(R.id.btn_switch_avatar);
        tvStatus = view.findViewById(R.id.tv_status);
        etInputText = view.findViewById(R.id.et_input_text);
        btnSend = view.findViewById(R.id.btn_send);
        btnVoiceRecord = view.findViewById(R.id.btn_voice_record);

        chipWeather = view.findViewById(R.id.chip_weather);
        chipSchedule = view.findViewById(R.id.chip_schedule);
        chipMedicine = view.findViewById(R.id.chip_medicine);

        applySessionStateToViews(AvatarSessionState.Idle.INSTANCE);
        updateStatus("准备就绪，正在唤醒虚拟人...");
        applySavedBackground();
        refreshGreetingName(view);
    }

    private void refreshGreetingName(@Nullable View rootView) {
        try {
            if (getActivity() != null && rootView != null) {
                String name = AvatarSelectActivity.getSelectedAvatarName(getActivity());
                if (name != null && !name.trim().isEmpty()) {
                    TextView tvGreeting = rootView.findViewById(R.id.tv_greeting);
                    if (tvGreeting != null) {
                        tvGreeting.setText("爷爷奶奶好！我是" + name + "，今天想聊点什么呢？");
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private void setListeners() {
        if (btnHistory != null) {
            btnHistory.setOnClickListener(v -> {
                if (getContext() != null) {
                    Toast.makeText(getContext(), "历史对话页暂未实现", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnSwitchAvatar != null) {
            btnSwitchAvatar.setOnClickListener(v -> {
                if (getActivity() != null) {
                    Intent intent = new Intent(getActivity(), AvatarSelectActivity.class);
                    startActivityForResult(intent, REQUEST_SELECT_AVATAR);
                }
            });
        }

        if (btnSend != null) {
            btnSend.setOnClickListener(v -> sendTextFromInput());
        }

        if (etInputText != null) {
            etInputText.setOnFocusChangeListener((v, hasFocus) -> {
                if (!(getActivity() instanceof MainContainerActivity)) return;
                MainContainerActivity mainActivity = (MainContainerActivity) getActivity();
                if (hasFocus) {
                    mainActivity.hideBottomNavigation();
                } else {
                    mainActivity.showBottomNavigation();
                }
            });

            etInputText.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    if (getActivity() instanceof MainContainerActivity) {
                        ((MainContainerActivity) getActivity()).hideBottomNavigation();
                    }
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    etInputText.requestFocus();
                    if (getActivity() != null) {
                        InputMethodManager imm = (InputMethodManager) getActivity()
                                .getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.showSoftInput(etInputText, InputMethodManager.SHOW_IMPLICIT);
                        }
                    }
                }
                return false;
            });
        }

        if (btnVoiceRecord != null) {
            btnVoiceRecord.setOnClickListener(v -> {
                Activity act = getActivity();
                if (act == null || sessionController == null) return;
                if (sessionController.ensureRecorderConfigured(act)) {
                    showAudioInteractionButtons();
                }
            });
        }

        if (chipWeather != null) {
            chipWeather.setOnClickListener(v -> sendQuickPhrase(chipWeather.getText().toString()));
        }
        if (chipSchedule != null) {
            chipSchedule.setOnClickListener(v -> sendQuickPhrase(chipSchedule.getText().toString()));
        }
        if (chipMedicine != null) {
            chipMedicine.setOnClickListener(v -> sendQuickPhrase(chipMedicine.getText().toString()));
        }
    }

    private void sendQuickPhrase(String text) {
        if (TextUtils.isEmpty(text) || etInputText == null) return;
        etInputText.setText(text);
        etInputText.setSelection(text.length());
        dispatchSendText(text);
    }

    private void sendTextFromInput() {
        if (getActivity() == null || etInputText == null) return;
        String text = etInputText.getText().toString().trim();
        if (TextUtils.isEmpty(text)) {
            Toast.makeText(getActivity(), "请输入要发送的文字", Toast.LENGTH_SHORT).show();
            return;
        }
        hideKeyboardAndShowNav();
        dispatchSendText(text);
    }

    private void dispatchSendText(String text) {
        Activity act = getActivity();
        if (act == null || videoViewAva == null || sessionController == null) return;
        boolean sent = sessionController.sendText(
                act,
                videoViewAva,
                text,
                AvatarSelectActivity.getSelectedVoiceId(act)
        );
        if (sent && etInputText != null) {
            etInputText.setText("");
        }
    }

    private void hideKeyboardAndShowNav() {
        if (getActivity() == null || etInputText == null) return;
        InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etInputText.getWindowToken(), 0);
        }
        uiHandler.postDelayed(() -> {
            if (getActivity() instanceof MainContainerActivity) {
                ((MainContainerActivity) getActivity()).showBottomNavigation();
            }
        }, 200L);
    }

    private void showAudioInteractionButtons() {
        try {
            Activity act = getActivity();
            if (act == null || etInputText == null || getView() == null) return;
            etInputText.setVisibility(View.GONE);
            if (btnSend != null) btnSend.setVisibility(View.GONE);
            if (btnVoiceRecord != null) btnVoiceRecord.setVisibility(View.GONE);

            ViewGroup root = act.findViewById(android.R.id.content);
            if (root == null) return;

            float density = getResources().getDisplayMetrics().density;
            View inputArea = getView().findViewById(R.id.input_area);
            int topMargin;
            int overlayHeight;

            if (inputArea != null) {
                int[] locInput = new int[2];
                int[] locRoot = new int[2];
                inputArea.getLocationOnScreen(locInput);
                root.getLocationOnScreen(locRoot);
                topMargin = locInput[1] - locRoot[1];
                overlayHeight = inputArea.getHeight() > 0 ? inputArea.getHeight() : (int) (56 * density);
            } else {
                topMargin = root.getHeight() - (int) (density * 200);
                overlayHeight = (int) (56 * density);
            }

            if (audioOverlayContainer == null) {
                audioOverlayContainer = new FrameLayout(act);
                audioOverlayContainer.setClickable(true);
                FrameLayout.LayoutParams overlayLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, overlayHeight);
                overlayLp.gravity = Gravity.TOP | Gravity.START;
                overlayLp.setMargins(0, topMargin, 0, 0);
                root.addView(audioOverlayContainer, overlayLp);
            } else {
                audioOverlayContainer.removeAllViews();
                ViewGroup.LayoutParams lp = audioOverlayContainer.getLayoutParams();
                if (lp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                    flp.height = overlayHeight;
                    flp.topMargin = topMargin;
                    audioOverlayContainer.setLayoutParams(flp);
                }
            }
            audioOverlayContainer.bringToFront();

            LinearLayout btnLayout = new LinearLayout(act);
            btnLayout.setOrientation(LinearLayout.HORIZONTAL);
            int pad = (int) (8 * density);
            btnLayout.setPadding(pad, pad, pad, pad);
            btnLayout.setBackgroundColor(Color.WHITE);
            btnLayout.setGravity(Gravity.CENTER);

            btnStartRecordCtrl = new Button(act);
            btnStartRecordCtrl.setText("开始录音");
            btnStartRecordCtrl.setAllCaps(false);
            btnStartRecordCtrl.setOnClickListener(v -> {
                Activity host = getActivity();
                if (host != null && sessionController != null) {
                    sessionController.startRecording(host);
                }
            });

            btnStopRecordCtrl = new Button(act);
            btnStopRecordCtrl.setText("结束录音");
            btnStopRecordCtrl.setAllCaps(false);
            btnStopRecordCtrl.setOnClickListener(v -> {
                if (sessionController != null) {
                    if (!sessionController.getCurrentState().isRecordingActive() && getContext() != null) {
                        Toast.makeText(getContext(), "当前未处于录音状态", Toast.LENGTH_SHORT).show();
                    } else {
                        sessionController.stopRecording();
                    }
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

            btnStartRecordCtrl.setBackground(ContextCompat.getDrawable(act, R.drawable.bg_rounded_green));
            btnStartRecordCtrl.setTextColor(Color.WHITE);
            btnStartRecordCtrl.setPadding(20, 10, 20, 10);
            btnStartRecordCtrl.setMinWidth(120);
            btnStartRecordCtrl.setMinHeight(48);

            btnStopRecordCtrl.setBackground(ContextCompat.getDrawable(act, R.drawable.bg_rounded_red));
            btnStopRecordCtrl.setTextColor(Color.WHITE);
            btnStopRecordCtrl.setPadding(20, 10, 20, 10);
            btnStopRecordCtrl.setMinWidth(120);
            btnStopRecordCtrl.setMinHeight(48);

            audioOverlayContainer.setVisibility(View.VISIBLE);
        } catch (Throwable t) {
            Log.w(TAG, "showAudioInteractionButtons failed", t);
        }
    }

    private void hideAudioInteractionButtons() {
        try {
            if (etInputText != null) etInputText.setVisibility(View.VISIBLE);
            if (btnSend != null) btnSend.setVisibility(View.VISIBLE);
            if (btnVoiceRecord != null) btnVoiceRecord.setVisibility(View.VISIBLE);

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

    private void applySessionStateToViews(@NonNull AvatarSessionState state) {
        if (etInputText != null) {
            etInputText.setEnabled(true);
        }
        if (btnSend != null) {
            btnSend.setEnabled(true);
        }
        if (btnVoiceRecord != null) {
            btnVoiceRecord.setEnabled(state.isSessionReady());
            btnVoiceRecord.setSelected(state.isRecordingActive());
        }
    }

    private void updateStatus(String status) {
        if (tvStatus != null) {
            tvStatus.setText(status);
        }
    }

    private boolean handleTouchEvent(MotionEvent ev) {
        if (getActivity() == null) return false;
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
        if (getActivity() == null) return;
        View focused = getActivity().getCurrentFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
    }

    private void setupKeyboardListener() {
        if (getActivity() == null) return;
        final ViewGroup content = getActivity().findViewById(android.R.id.content);
        if (content == null) return;

        keyboardListener = () -> {
            Rect r = new Rect();
            content.getWindowVisibleDisplayFrame(r);
            int screenHeight = content.getRootView().getHeight();
            int keypadHeight = screenHeight - r.bottom;
            boolean isKeyboardShowing = keypadHeight > screenHeight * 0.15;
            if (isKeyboardShowing != keyboardVisible) {
                keyboardVisible = isKeyboardShowing;
                if (!isKeyboardShowing && getActivity() instanceof MainContainerActivity) {
                    ((MainContainerActivity) getActivity()).showBottomNavigation();
                }
            }
        };
        content.getViewTreeObserver().addOnGlobalLayoutListener(keyboardListener);
    }

    private void applySavedBackground() {
        if (ivAvatarBg == null || getActivity() == null) return;
        try {
            int bgRes = AvatarSelectActivity.getSelectedBgRes(getActivity());
            if (bgRes == -1) {
                bgRes = R.drawable.background1;
            }
            ivAvatarBg.setImageResource(bgRes);
            ivAvatarBg.setVisibility(View.VISIBLE);
        } catch (Exception e) {
            ivAvatarBg.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        hasCreatedView = false;
        hideAudioInteractionButtons();
        uiHandler.removeCallbacksAndMessages(null);

        if (sessionController != null) {
            sessionController.release();
            sessionController = null;
        }

        try {
            if (getActivity() != null && keyboardListener != null) {
                ViewGroup content = getActivity().findViewById(android.R.id.content);
                if (content != null) {
                    content.getViewTreeObserver().removeOnGlobalLayoutListener(keyboardListener);
                }
            }
        } catch (Exception ignored) {
        }
        keyboardListener = null;

        videoViewAva = null;
        ivAvatarBg = null;
        btnHistory = null;
        btnSwitchAvatar = null;
        tvStatus = null;
        etInputText = null;
        btnSend = null;
        btnVoiceRecord = null;
        chipWeather = null;
        chipSchedule = null;
        chipMedicine = null;
        super.onDestroyView();
    }
}
