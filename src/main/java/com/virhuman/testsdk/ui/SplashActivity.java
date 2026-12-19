package com.virhuman.testsdk.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.qq.e.ads.rewardvideo.RewardVideoAD;
import com.qq.e.ads.rewardvideo.RewardVideoADListener;
import com.qq.e.comm.managers.GDTAdSdk;
import com.qq.e.comm.util.AdError;
import com.virhuman.testsdk.BuildConfig;
import com.virhuman.testsdk.DemoApplication;
import com.virhuman.testsdk.R;
import com.virhuman.testsdk.utils.AuthStore;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 合规启动页：
 * 1. 坚持隐私协议前置授权：未同意隐私政策前不初始化优量汇 SDK 及传感器/定位服务；
 * 2. 以 AtomicBoolean 幂等锁与超时兜底定时器（3.5s）协调 1.8s 进度动画与广告加载/展示时序，
 *    避免弱网挂起或多次回调引发重复跳转。
 */
public class SplashActivity extends AppCompatActivity implements RewardVideoADListener {
    private static final String TAG = "SplashActivity";
    private static final long PROGRESS_ANIMATION_DURATION_MS = 1800L;
    private static final long SPLASH_TIMEOUT_FALLBACK_MS = 3500L;

    private static final String APP_ID = BuildConfig.YLH_APP_ID;
    private static final String POS_ID = BuildConfig.YLH_POS_ID;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View progressFill;
    private ImageView avatarView;
    private ValueAnimator progressAnimator;
    private Animation swayAnimation;

    private RewardVideoAD mRewardVideoAD;

    // AtomicBoolean 幂等状态控制，防止动画回调、广告回调与超时兜底并发竞态
    private final AtomicBoolean isAnimationFinished = new AtomicBoolean(false);
    private final AtomicBoolean isAdLoadFinished = new AtomicBoolean(false);
    private final AtomicBoolean isAdShowing = new AtomicBoolean(false);
    private final AtomicBoolean gateDispatched = new AtomicBoolean(false);
    private final AtomicBoolean navigationDispatched = new AtomicBoolean(false);

    private final Runnable timeoutFallbackRunnable = () -> {
        if (!isAdShowing.get() && gateDispatched.compareAndSet(false, true)) {
            Log.w(TAG, "启动等待达到超时兜底阈值，直接进入主流程");
            enterNextActivity();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_splash);
            progressFill = findViewById(R.id.progress_fill);
            avatarView = findViewById(R.id.iv_avatar);

            if (isPrivacyAgreementAccepted()) {
                startSplashFlow();
            } else {
                showPrivacyAgreementDialog();
            }
        } catch (Exception e) {
            Log.e(TAG, "SplashActivity 初始化异常", e);
            enterNextActivity();
        }
    }

    private boolean isPrivacyAgreementAccepted() {
        return DemoApplication.isPrivacyAgreementAccepted(this);
    }

    private void setPrivacyAgreementAccepted() {
        DemoApplication.setPrivacyAgreementAccepted(this);
    }

    /**
     * 隐私协议授权通过后，启动动画、超时兜底看门狗、跌倒监护前台服务与优量汇 SDK。
     */
    private void startSplashFlow() {
        DemoApplication.initPostPrivacyServices(this);
        handler.removeCallbacks(timeoutFallbackRunnable);
        handler.postDelayed(timeoutFallbackRunnable, SPLASH_TIMEOUT_FALLBACK_MS);

        startSwayAnimation();
        if (progressFill != null) {
            progressFill.post(this::startProgressAnimation);
        } else {
            isAnimationFinished.set(true);
        }

        initAndLoadAd();
    }

    private void initAndLoadAd() {
        if (APP_ID == null || APP_ID.trim().isEmpty() || POS_ID == null || POS_ID.trim().isEmpty()) {
            Log.i(TAG, "未配置优量汇 APP_ID/POS_ID，跳过开屏广告加载");
            isAdLoadFinished.set(true);
            checkAndTryToShowAd();
            return;
        }
        try {
            GDTAdSdk.initWithoutStart(getApplicationContext(), APP_ID);
            GDTAdSdk.start(new GDTAdSdk.OnStartListener() {
                @Override
                public void onStartSuccess() {
                    if (isFinishing() || isDestroyed() || navigationDispatched.get()) {
                        return;
                    }
                    mRewardVideoAD = new RewardVideoAD(SplashActivity.this, POS_ID, SplashActivity.this, true);
                    mRewardVideoAD.loadAD();
                }

                @Override
                public void onStartFailed(Exception e) {
                    Log.e(TAG, "优量汇 SDK 启动失败", e);
                    isAdLoadFinished.set(true);
                    checkAndTryToShowAd();
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "广告初始化捕获异常", e);
            isAdLoadFinished.set(true);
            checkAndTryToShowAd();
        }
    }

    /**
     * 同步闸门：等待 1.8s 进度动画与广告加载均完成（或 3.5s 超时兜底触发）后再在主线程单次裁决。
     */
    private void checkAndTryToShowAd() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(this::checkAndTryToShowAd);
            return;
        }
        if (!isAnimationFinished.get() || !isAdLoadFinished.get()) {
            return;
        }
        if (!gateDispatched.compareAndSet(false, true)) {
            return;
        }

        if (isAdLoadFinished.get() && mRewardVideoAD != null && mRewardVideoAD.isValid()
                && !isFinishing() && !isDestroyed()) {
            isAdShowing.set(true);
            handler.removeCallbacks(timeoutFallbackRunnable);
            try {
                mRewardVideoAD.showAD();
            } catch (Exception e) {
                Log.e(TAG, "展示广告异常，降级直接进主流程", e);
                isAdShowing.set(false);
                enterNextActivity();
            }
        } else {
            enterNextActivity();
        }
    }

    /**
     * 幂等页面路由跳转：AtomicBoolean 确保无论多少条异步回调并发汇合，startActivity + finish 仅执行一次。
     */
    private void enterNextActivity() {
        if (!navigationDispatched.compareAndSet(false, true)) {
            return;
        }
        handler.removeCallbacks(timeoutFallbackRunnable);
        handler.post(() -> {
            try {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                boolean onboardingShown = AuthStore.isOnboardingShown(SplashActivity.this);
                Class<?> target;
                if (!onboardingShown) {
                    target = GuideActivity.class;
                } else if (AuthStore.isLoggedIn(SplashActivity.this) && AuthStore.isLoginExpired(SplashActivity.this)) {
                    AuthStore.clear(SplashActivity.this);
                    target = AuthActivity.class;
                } else {
                    target = AuthStore.isLoggedIn(SplashActivity.this)
                            ? MainContainerActivity.class
                            : AuthActivity.class;
                }
                startActivity(new Intent(SplashActivity.this, target));
                finish();
            } catch (Exception e) {
                Log.e(TAG, "启动页面跳转失败", e);
            }
        });
    }

    @Override
    public void onADLoad() {
        isAdLoadFinished.set(true);
        checkAndTryToShowAd();
    }

    @Override
    public void onError(AdError error) {
        Log.w(TAG, "广告加载/展示错误: code=" + (error != null ? error.getErrorCode() : -1));
        isAdLoadFinished.set(true);
        isAdShowing.set(false);
        if (isAnimationFinished.get()) {
            enterNextActivity();
        } else {
            checkAndTryToShowAd();
        }
    }

    @Override
    public void onADClose() {
        isAdShowing.set(false);
        enterNextActivity();
    }

    @Override
    public void onVideoCached() {
    }

    @Override
    public void onADShow() {
        isAdShowing.set(true);
        handler.removeCallbacks(timeoutFallbackRunnable);
    }

    @Override
    public void onADExpose() {
    }

    @Override
    public void onReward(Map<String, Object> map) {
    }

    @Override
    public void onADClick() {
    }

    @Override
    public void onVideoComplete() {
    }

    private void startProgressAnimation() {
        if (progressFill == null) {
            isAnimationFinished.set(true);
            checkAndTryToShowAd();
            return;
        }
        try {
            ViewParent parentRef = progressFill.getParent();
            if (!(parentRef instanceof ViewGroup)) {
                isAnimationFinished.set(true);
                checkAndTryToShowAd();
                return;
            }
            ViewGroup parent = (ViewGroup) parentRef;
            int maxWidth = parent.getWidth();
            if (maxWidth > 0) {
                animateProgress(maxWidth);
            } else {
                progressFill.postDelayed(() -> {
                    int delayedWidth = parent.getWidth();
                    if (delayedWidth > 0) {
                        animateProgress(delayedWidth);
                    } else {
                        isAnimationFinished.set(true);
                        checkAndTryToShowAd();
                    }
                }, 100L);
            }
        } catch (Exception e) {
            Log.e(TAG, "启动进度条动画失败", e);
            isAnimationFinished.set(true);
            checkAndTryToShowAd();
        }
    }

    private void animateProgress(int maxWidth) {
        ViewGroup.LayoutParams params = progressFill.getLayoutParams();
        params.width = 0;
        progressFill.setLayoutParams(params);

        progressAnimator = ValueAnimator.ofInt(0, maxWidth);
        progressAnimator.setDuration(PROGRESS_ANIMATION_DURATION_MS);
        progressAnimator.addUpdateListener(animation -> {
            if (progressFill == null) return;
            int width = (Integer) animation.getAnimatedValue();
            ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
            lp.width = width;
            progressFill.setLayoutParams(lp);
        });

        progressAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                isAnimationFinished.set(true);
                checkAndTryToShowAd();
            }
        });
        progressAnimator.start();
    }

    private void startSwayAnimation() {
        if (avatarView != null) {
            swayAnimation = AnimationUtils.loadAnimation(this, R.anim.sway_animation);
            avatarView.startAnimation(swayAnimation);
        }
    }

    private void showPrivacyAgreementDialog() {
        try {
            View view = getLayoutInflater().inflate(R.layout.dialog_privacy, null);
            if (view == null) {
                setPrivacyAgreementAccepted();
                startSplashFlow();
                return;
            }

            TextView tvTitle = view.findViewById(R.id.dialog_title);
            TextView tvMessage = view.findViewById(R.id.dialog_message);
            TextView btnDisagree = view.findViewById(R.id.btn_disagree);
            TextView btnAgree = view.findViewById(R.id.btn_agree);

            if (tvMessage == null || btnDisagree == null || btnAgree == null) {
                setPrivacyAgreementAccepted();
                startSplashFlow();
                return;
            }

            String message = "感谢您信任并使用养老智慧虚拟人交互管理平台。\n\n"
                    + "在您使用前请务必阅读并同意本平台《隐私政策》和《用户协议》并使用本应用。\n\n"
                    + "本APP是专为银发群体打造的智能陪伴综合服务平台，基本功能业务涵盖虚拟人语音及文字交互，扩展功能业务涵盖互动社区、悦享生活等。\n\n"
                    + "基于您的明示授权及服务之必要，基本功能的必要信息包括手机号、设备信息、麦克风权限、存储权限、个人位置信息等。";
            SpannableString ss = new SpannableString(message);
            String policy = "《隐私政策》";
            String agreement = "《用户协议》";
            int pStart = message.indexOf(policy);
            int aStart = message.indexOf(agreement);

            int linkColor = getColorSafely(R.color.profile_accent_orange, Color.parseColor("#FF9800"));

            if (pStart >= 0) {
                int pEnd = pStart + policy.length();
                ClickableSpan csPolicy = new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        startActivity(new Intent(SplashActivity.this, PrivacyPolicyActivity.class));
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setColor(linkColor);
                        ds.setUnderlineText(false);
                    }
                };
                ss.setSpan(csPolicy, pStart, pEnd, 0);
                ss.setSpan(new ForegroundColorSpan(linkColor), pStart, pEnd, 0);
            }
            if (aStart >= 0) {
                int aEnd = aStart + agreement.length();
                ClickableSpan csAgree = new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        startActivity(new Intent(SplashActivity.this, UserAgreementActivity.class));
                    }

                    @Override
                    public void updateDrawState(TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setColor(linkColor);
                        ds.setUnderlineText(false);
                    }
                };
                ss.setSpan(csAgree, aStart, aEnd, 0);
                ss.setSpan(new ForegroundColorSpan(linkColor), aStart, aEnd, 0);
            }
            tvMessage.setText(ss);
            tvMessage.setMovementMethod(LinkMovementMethod.getInstance());
            tvMessage.setHighlightColor(Color.TRANSPARENT);
            if (tvTitle != null) {
                tvTitle.setText("温馨提示");
            }

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setView(view)
                    .setCancelable(false)
                    .create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnDisagree.setOnClickListener(v -> {
                dialog.dismiss();
                finishAffinity();
                System.exit(0);
            });

            btnAgree.setOnClickListener(v -> {
                dialog.dismiss();
                setPrivacyAgreementAccepted();
                startSplashFlow();
            });

            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "隐私协议弹窗创建失败", e);
            setPrivacyAgreementAccepted();
            startSplashFlow();
        }
    }

    private int getColorSafely(int colorResId, int defaultColor) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                return getResources().getColor(colorResId, getTheme());
            } else {
                @SuppressWarnings("deprecation")
                int color = getResources().getColor(colorResId);
                return color;
            }
        } catch (Exception e) {
            return defaultColor;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (progressAnimator != null) {
            progressAnimator.cancel();
            progressAnimator = null;
        }
        if (swayAnimation != null && avatarView != null) {
            avatarView.clearAnimation();
            swayAnimation = null;
        }
    }
}
