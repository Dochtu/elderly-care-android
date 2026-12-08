package com.virhuman.testsdk.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import android.text.SpannableString;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.method.LinkMovementMethod;
import android.text.TextPaint;
import android.graphics.Color;
import android.util.Log;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.utils.AuthStore;

// 导入优量汇广告所需的类
import com.qq.e.ads.rewardvideo.RewardVideoAD;
import com.qq.e.ads.rewardvideo.RewardVideoADListener;
import com.qq.e.comm.managers.GDTAdSdk;
import com.qq.e.comm.util.AdError;
import java.util.Map;

/**
 * 启动页：带进度条加载动画，虚拟人左右摇摆动画
 * 核心逻辑：隐私合规通过后，进度条动画开始。动画播放完毕 且 广告加载成功后，才弹出激励视频广告。
 */
public class SplashActivity extends AppCompatActivity implements RewardVideoADListener {
    private static final String TAG = "SplashActivity";
    private static final long PROGRESS_ANIMATION_DURATION_MS = 1800L;

    // 优量汇后台对应的 ID
    private static final String APP_ID = "1217856010"; // 应用ID
    private static final String POS_ID = "2321255521669605"; // 激励广告位ID

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View progressFill;
    private ImageView avatarView;
    private ValueAnimator progressAnimator;
    private Animation swayAnimation;

    private RewardVideoAD mRewardVideoAD;

    // 🚀 核心状态控制开关
    private boolean isAnimationFinished = false; // 进度条动画是否执行完毕
    private boolean isAdLoadedFinished = false; // 广告是否在后台下载完毕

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
        try {
            return getSharedPreferences("app_prefs", MODE_PRIVATE)
                    .getBoolean("privacy_agreement_accepted", false);
        } catch (Exception e) {
            Log.e(TAG, "读取隐私协议状态失败", e);
            return false;
        }
    }

    private void setPrivacyAgreementAccepted() {
        try {
            getSharedPreferences("app_prefs", MODE_PRIVATE)
                    .edit()
                    .putBoolean("privacy_agreement_accepted", true)
                    .apply();
        } catch (Exception e) {
            Log.e(TAG, "保存隐私协议状态失败", e);
        }
    }

    /**
     * 开始正常的启动流程
     */
    private void startSplashFlow() {
        startSwayAnimation();
        if (progressFill != null) {
            progressFill.post(() -> startProgressAnimation());
        }

        // 默默在后台初始化并拉取广告，不打断动画
        initAndLoadAd();
    }

    /**
     * 初始化优量汇并开始在后台拉取广告
     */
    private void initAndLoadAd() {
        try {
            Log.d(TAG, "开始后台预加载优量汇 SDK...");
            GDTAdSdk.initWithoutStart(this.getApplicationContext(), APP_ID);
            GDTAdSdk.start(new GDTAdSdk.OnStartListener() {
                @Override
                public void onStartSuccess() {
                    Log.d(TAG, "优量汇 SDK 启动成功，开始后台拉取广告素材...");
                    mRewardVideoAD = new RewardVideoAD(SplashActivity.this, POS_ID, SplashActivity.this, true);
                    mRewardVideoAD.loadAD();
                }

                @Override
                public void onStartFailed(Exception e) {
                    Log.e(TAG, "优量汇 SDK 启动失败", e);
                    // 如果SDK启动都失败了，广告肯定指望不上了，标记广告已结束（即跳过广告逻辑）
                    isAdLoadedFinished = true;
                    checkAndTryToShowAd();
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "广告初始化捕获异常", e);
            isAdLoadedFinished = true;
            checkAndTryToShowAd();
        }
    }

    /**
     * 🚀 核心同步闸门：只有当“动画播完”并且“广告加载好”两个条件同时满足，才弹出广告
     */
    private void checkAndTryToShowAd() {
        Log.d(TAG, "检查状态闸门 -> 进度条动画结束: " + isAnimationFinished + ", 广告素材加载好: " + isAdLoadedFinished);

        // 必须等进度条动画播完
        if (!isAnimationFinished) {
            Log.d(TAG, "进度条动画还没走完，憋着先不弹广告");
            return;
        }

        // 此时动画已经播完了，看看广告状态
        if (mRewardVideoAD != null && mRewardVideoAD.isValid()) {
            Log.d(TAG, "双重条件均合拢！正在自动弹出激励广告...");
            mRewardVideoAD.showAD();
        } else {
            // 来到这里意味着：要么广告加载失败了（onError），要么网络太慢动画完了广告还没下来
            // 为了防止用户死等，如果广告还没准备好，我们直接进主流程
            Log.d(TAG, "广告未准备就绪或加载失败，跳过广告直接进入应用");
            enterNextActivity();
        }
    }

    private void enterNextActivity() {
        handler.post(() -> {
            try {
                if (isFinishing())
                    return;
                Log.d(TAG, "准备跳转到目标页面");
                boolean onboardingShown = AuthStore.isOnboardingShown(SplashActivity.this);
                Class<?> target;
                if (!onboardingShown) {
                    target = GuideActivity.class;
                } else if (AuthStore.isLoggedIn(SplashActivity.this) && AuthStore.isLoginExpired(SplashActivity.this)) {
                    AuthStore.clear(SplashActivity.this);
                    Log.d(TAG, "登录已过期（超过24小时），清除登录状态，跳转登录页");
                    target = AuthActivity.class;
                } else {
                    target = AuthStore.isLoggedIn(SplashActivity.this) ? MainContainerActivity.class
                            : AuthActivity.class;
                }
                Intent intent = new Intent(SplashActivity.this, target);
                startActivity(intent);
                finish();
                Log.d(TAG, "成功跳转到: " + target.getSimpleName());
            } catch (Exception e) {
                Log.e(TAG, "启动页面跳转失败", e);
            }
        });
    }

    // =========================================================================
    // 优量汇广告状态监听回调
    // =========================================================================

    @Override
    public void onADLoad() {
        Log.d(TAG, "广告数据后台加载成功！");
        isAdLoadedFinished = true;
        // 尝试触发弹出（如果动画没完，这里会被check拦截；如果动画完了，这里会秒弹）
        checkAndTryToShowAd();
    }

    @Override
    public void onError(AdError error) {
        Log.e(TAG, "广告加载出错，错误码: " + error.getErrorCode() + "，原因: " + error.getErrorMsg());
        isAdLoadedFinished = true;
        // 广告失败了也算一个终点，去检查要不要直接进应用
        checkAndTryToShowAd();
    }

    @Override
    public void onADClose() {
        Log.d(TAG, "用户关闭了广告，正式进入 App 内部");
        enterNextActivity();
    }

    @Override
    public void onVideoCached() {
        Log.d(TAG, "视频素材缓存成功");
    }

    @Override
    public void onADShow() {
        Log.d(TAG, "广告全屏展示中");
    }

    @Override
    public void onADExpose() {
        Log.d(TAG, "广告曝光成功");
    }

    @Override
    public void onReward(Map<String, Object> map) {
        Log.d(TAG, "激励发放成功");
    }

    @Override
    public void onADClick() {
        Log.d(TAG, "广告被点击");
    }

    @Override
    public void onVideoComplete() {
        Log.d(TAG, "视频播放完毕");
    }

    // =========================================================================
    // 进度条动画控制
    // =========================================================================

    private void startProgressAnimation() {
        if (progressFill == null)
            return;
        try {
            android.view.ViewParent parentRef = progressFill.getParent();
            if (!(parentRef instanceof ViewGroup))
                return;
            ViewGroup parent = (ViewGroup) parentRef;
            int maxWidth = parent.getWidth();
            if (maxWidth > 0) {
                animateProgress(maxWidth);
            } else {
                progressFill.postDelayed(() -> {
                    if (parent.getWidth() > 0)
                        animateProgress(parent.getWidth());
                }, 100);
            }
        } catch (Exception e) {
            Log.e(TAG, "启动进度条动画失败", e);
        }
    }

    private void animateProgress(int maxWidth) {
        ViewGroup.LayoutParams params = progressFill.getLayoutParams();
        params.width = 0;
        progressFill.setLayoutParams(params);

        progressAnimator = ValueAnimator.ofInt(0, maxWidth);
        progressAnimator.setDuration(PROGRESS_ANIMATION_DURATION_MS);
        progressAnimator.addUpdateListener(animation -> {
            int width = (Integer) animation.getAnimatedValue();
            ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
            lp.width = width;
            progressFill.setLayoutParams(lp);
        });

        // 🚀 核心改动：给进度条动画加一个“播放结束”的监听器
        progressAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                Log.d(TAG, "🚀 进度条加载动画完美走完 100% 了！");
                isAnimationFinished = true;
                // 动画完了，立刻去冲撞状态闸门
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

    // =========================================================================
    // 隐私协议弹窗（保持不动）
    // =========================================================================
    private void showPrivacyAgreementDialog() {
        try {
            Log.d(TAG, "开始创建隐私协议弹窗");
            android.view.View view = getLayoutInflater().inflate(R.layout.dialog_privacy, null);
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
                        try {
                            startActivity(new Intent(SplashActivity.this, PrivacyPolicyActivity.class));
                        } catch (Exception e) {
                            Log.e(TAG, "跳转隐私政策页面失败", e);
                        }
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
                        try {
                            startActivity(new Intent(SplashActivity.this, UserAgreementActivity.class));
                        } catch (Exception e) {
                            Log.e(TAG, "跳转用户协议页面失败", e);
                        }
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
            if (tvTitle != null)
                tvTitle.setText("温馨提示");

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setView(view);
            builder.setCancelable(false);
            AlertDialog dialog = builder.create();
            if (dialog.getWindow() != null)
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

            btnDisagree.setOnClickListener(v -> {
                try {
                    dialog.dismiss();
                } catch (Exception e) {
                    Log.e(TAG, "关闭隐私协议弹窗失败", e);
                }
                finishAffinity();
                System.exit(0);
            });

            btnAgree.setOnClickListener(v -> {
                try {
                    dialog.dismiss();
                } catch (Exception e) {
                    Log.e(TAG, "关闭隐私协议弹窗失败", e);
                }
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
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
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