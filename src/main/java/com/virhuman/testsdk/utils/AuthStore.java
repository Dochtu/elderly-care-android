package com.virhuman.testsdk.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * 登录态存储
 */
public final class AuthStore {
    private static final String SP_NAME = "auth_store";
    private static final String KEY_LOGGED_IN = "logged_in";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_ACCOUNT = "account";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_AVATAR = "avatar"; // 添加头像存储键
    // 是否已经看过引导页
    private static final String KEY_ONBOARDING_SHOWN = "onboarding_shown";
    // 登录时间戳，用于24小时超时检查
    private static final String KEY_LOGIN_TIMESTAMP = "login_timestamp";
    // 绑定码
    private static final String KEY_BIND_CODE = "bind_code";
    // 24小时毫秒数
    private static final long LOGIN_EXPIRE_MS = 24 * 60 * 60 * 1000L;

    private AuthStore() {
    }

    public static boolean isLoggedIn(Context context) {
        SharedPreferences sp = sp(context);
        // 兼容旧逻辑：如果 token 存在就认为已登录
        String token = sp.getString(KEY_TOKEN, null);
        if (token != null && !token.trim().isEmpty())
            return true;
        return sp.getBoolean(KEY_LOGGED_IN, false);
    }

    public static void setLoggedIn(Context context, boolean loggedIn) {
        sp(context).edit().putBoolean(KEY_LOGGED_IN, loggedIn).apply();
    }

    /**
     * 是否已经展示过引导页
     */
    public static boolean isOnboardingShown(Context context) {
        return sp(context).getBoolean(KEY_ONBOARDING_SHOWN, false);
    }

    /**
     * 记录引导页已展示
     */
    public static void setOnboardingShown(Context context, boolean shown) {
        sp(context).edit().putBoolean(KEY_ONBOARDING_SHOWN, shown).apply();
    }

    /**
     * 升级后的登录数据保存方法（包含头像）
     */
    public static void saveAuth(Context context, String token, int userId, String account, String username,
            String avatar) {
        sp(context).edit()
                .putBoolean(KEY_LOGGED_IN, true)
                .putString(KEY_TOKEN, token)
                .putInt(KEY_USER_ID, userId)
                .putString(KEY_ACCOUNT, account)
                .putString(KEY_USERNAME, username)
                .putString(KEY_AVATAR, avatar) // 保存用户头像 URL
                .apply();
    }

    // 保留旧的 saveAuth 方法签名，防止其他地方编译报错
    public static void saveAuth(Context context, String token, int userId, String account, String username) {
        saveAuth(context, token, userId, account, username, "");
    }

    /**
     * 保存登录信息并记录登录时间戳
     */
    public static void saveAuthWithTimestamp(Context context, String token, int userId, String account, String username,
            String avatar) {
        saveAuth(context, token, userId, account, username, avatar);
        sp(context).edit().putLong(KEY_LOGIN_TIMESTAMP, System.currentTimeMillis()).apply();
    }

    /**
     * 检查登录是否已过期（超过24小时）
     * 
     * @return true 表示已过期，需要重新登录
     */
    public static boolean isLoginExpired(Context context) {
        long loginTime = sp(context).getLong(KEY_LOGIN_TIMESTAMP, 0);
        if (loginTime == 0)
            return false;
        return System.currentTimeMillis() - loginTime > LOGIN_EXPIRE_MS;
    }

    public static void clear(Context context) {
        sp(context).edit().clear().apply();
    }

    public static String getToken(Context context) {
        return sp(context).getString(KEY_TOKEN, null);
    }

    public static int getUserId(Context context) {
        return sp(context).getInt(KEY_USER_ID, 0);
    }

    public static String getAccount(Context context) {
        return sp(context).getString(KEY_ACCOUNT, null);
    }

    public static String getUsername(Context context) {
        return sp(context).getString(KEY_USERNAME, null);
    }

    /**
     * 新增：提供统一获取用户昵称/名称的方法（等同于 Username）
     */
    public static String getNickname(Context context) {
        return sp(context).getString(KEY_USERNAME, "未登录用户");
    }

    private static SharedPreferences sp(Context context) {
        return context.getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
    }

    /**
     * 修复原有的空实现：使其能够正确返回 SharedPreferences 存储的头像 URL
     */
    public static String getAvatar(Context context) {
        if (context == null)
            return "";
        return sp(context).getString(KEY_AVATAR, "");
    }

    // 兼容你原有的 Activity 传参签名
    public static String getAvatar(Activity act) {
        return getAvatar((Context) act);
    }

    public static void saveBindCode(Context context, String bindCode) {
        sp(context).edit().putString(KEY_BIND_CODE, bindCode).apply();
    }

    public static String getBindCode(Context context) {
        return sp(context).getString(KEY_BIND_CODE, "");
    }
}