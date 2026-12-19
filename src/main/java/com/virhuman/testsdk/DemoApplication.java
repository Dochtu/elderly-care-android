package com.virhuman.testsdk;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.util.Log;
import android.os.Bundle;

import com.virhuman.testsdk.utils.StatusBarUtils;

import dagger.hilt.android.HiltAndroidApp;

@HiltAndroidApp
public class DemoApplication extends Application {
    private static final String TAG = "DemoApplication";
    private static final String PREFS_APP = "app_prefs";
    private static final String KEY_PRIVACY_ACCEPTED = "privacy_agreement_accepted";
    private static DemoApplication instance;
    private static volatile boolean postPrivacyInitialized = false;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;

        // 初始化全局配置
        initGlobalConfig();

        // 设置全局异常处理
        setupGlobalExceptionHandler();

        // 设置全局透明状态栏
        setupTransparentStatusBar();

        Log.d(TAG, "应用程序启动完成");
    }

    /**
     * 获取应用实例
     * 
     * @return 应用实例
     */
    public static DemoApplication getInstance() {
        return instance;
    }

    public static boolean isPrivacyAgreementAccepted(Context context) {
        if (context == null) {
            return false;
        }
        try {
            return context.getApplicationContext()
                    .getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
                    .getBoolean(KEY_PRIVACY_ACCEPTED, false);
        } catch (Exception e) {
            Log.e(TAG, "读取隐私协议同意状态失败", e);
            return false;
        }
    }

    public static void setPrivacyAgreementAccepted(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_APP, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_PRIVACY_ACCEPTED, true)
                    .apply();
        } catch (Exception e) {
            Log.e(TAG, "保存隐私协议同意状态失败", e);
        }
    }

    /**
     * 仅在用户同意隐私政策后初始化传感器/定位等敏感后台服务（幂等，异常安全）
     */
    public static void initPostPrivacyServices(Context context) {
        if (context == null || postPrivacyInitialized || !isPrivacyAgreementAccepted(context)) {
            return;
        }
        Context appContext = context.getApplicationContext();
        if (com.virhuman.testsdk.service.FallDetectionService.isUserEnabled(appContext)) {
            try {
                com.virhuman.testsdk.service.FallDetectionService.startService(appContext);
                postPrivacyInitialized = true;
                Log.d(TAG, "隐私合规通过，已根据用户偏好启动跌倒检测服务");
            } catch (Exception e) {
                // Android 12+ 后台启动前台服务可能抛出 ForegroundServiceStartNotAllowedException，
                // 保持 postPrivacyInitialized=false 以便 SplashActivity 进入前台后重试。
                Log.e(TAG, "启动跌倒检测服务失败，将在前台阶段重试", e);
            }
        } else {
            postPrivacyInitialized = true;
        }
    }

    /**
     * 初始化全局配置
     */
    private void initGlobalConfig() {
        try {
            // 可以在这里设置一些全局默认配置
            // 应用保存的字体缩放
            com.virhuman.testsdk.utils.FontUtils.applyFontScale(this);

            if (isPrivacyAgreementAccepted(this)) {
                initPostPrivacyServices(this);
            } else {
                Log.d(TAG, "隐私协议尚未同意，延迟初始化跌倒检测等敏感服务");
            }

            Log.d(TAG, "全局配置初始化完成");
        } catch (Exception e) {
            Log.e(TAG, "全局配置初始化失败", e);
        }
    }

    private void setupGlobalExceptionHandler() {
        final Thread.UncaughtExceptionHandler originalHandler = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable ex) {
                Log.e(TAG, "========================================", null);
                Log.e(TAG, "应用程序发生未捕获的异常", null);
                Log.e(TAG, "线程名称: " + thread.getName(), null);
                Log.e(TAG, "线程ID: " + thread.getId(), null);
                Log.e(TAG, "异常类型: " + ex.getClass().getName(), null);
                Log.e(TAG, "异常消息: " + ex.getMessage(), null);
                Log.e(TAG, "详细堆栈信息:", ex);
                Log.e(TAG, "========================================", null);

                try {
                    android.content.Intent intent = new android.content.Intent(DemoApplication.this,
                            CrashReportActivity.class);
                    intent.setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.putExtra("crash_info", getCrashInfo(thread, ex));
                    startActivity(intent);
                } catch (Exception e) {
                    Log.w(TAG, "无法启动崩溃报告页面", e);
                }

                if (originalHandler != null) {
                    originalHandler.uncaughtException(thread, ex);
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                }
            }

            private String getCrashInfo(Thread thread, Throwable ex) {
                StringBuilder sb = new StringBuilder();
                sb.append("崩溃时间: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                        .format(new java.util.Date())).append("\n");
                sb.append("线程: ").append(thread.getName()).append(" (").append(thread.getId()).append(")\n");
                sb.append("异常: ").append(ex.getClass().getName()).append("\n");
                sb.append("消息: ").append(ex.getMessage()).append("\n\n");

                sb.append("堆栈跟踪:\n");
                for (StackTraceElement element : ex.getStackTrace()) {
                    sb.append("  at ").append(element.toString()).append("\n");
                }

                Throwable cause = ex.getCause();
                if (cause != null) {
                    sb.append("\n原因:\n");
                    sb.append(cause.getClass().getName()).append(": ").append(cause.getMessage()).append("\n");
                    for (StackTraceElement element : cause.getStackTrace()) {
                        sb.append("  at ").append(element.toString()).append("\n");
                    }
                }

                return sb.toString();
            }
        });

        Log.i(TAG, "全局异常处理器已设置（增强版）");
    }

    /**
     * 全局透明状态栏
     */
    private void setupTransparentStatusBar() {
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                try {
                    StatusBarUtils.setTransparentStatusBar(activity, true);
                    com.virhuman.testsdk.utils.FontUtils.applyFontScale(activity);
                } catch (Exception e) {
                    Log.w(TAG, "全局状态栏/字体初始化异常: " + activity.getClass().getSimpleName(), e);
                }
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    @Override
    public void onTerminate() {
        super.onTerminate();

        // 应用程序终止时理论上可以在此处释放 SDK 资源。
        // 由于当前 SDK 未提供静态 destroy/release 方法，这里仅打印日志占位。
        Log.d(TAG, "onTerminate 调用，建议在具体 Activity 中显式停止虚拟人和播放器。");
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        Log.w(TAG, "系统内存不足");
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Log.d(TAG, "系统要求释放内存，级别: " + level);
    }
}
