package com.virhuman.testsdk.net;

import com.virhuman.testsdk.BuildConfig;

public final class ApiConfig {
    private ApiConfig() {
    }

    public static final String BASE_URL = BuildConfig.CARE_API_BASE_URL;

    public static final String ARTICLE_BASE_URL = BASE_URL;

    public static final String WS_URL = BuildConfig.CARE_ALERT_WS_URL;

    public static final String API_OPERA = BASE_URL + "/opera/list";
    public static final String API_OPERA_DETAIL = BASE_URL + "/opera";

    public static final String API_MUSIC = BASE_URL + "/music/list";

    public static final String API_ARTICLE = BASE_URL + "/article/list";
    public static final String API_ARTICLE_DETAIL = BASE_URL + "/article";

    public static final String SMS_LOGIN_URL = BASE_URL + "/auth/phone-login";

    public static final String USER_FAVORITES_URL = BASE_URL + "/collect-record/list";

    public static final String POSTS_URL = BASE_URL + "/post";
    public static final String POST_SEARCH_URL = BASE_URL + "/post/search";

    public static final String PASSWORD_LOGIN_URL = BASE_URL + "/auth/password-login";

    public static final String SEND_SMS_URL = BASE_URL + "/auth/send-sms";

    public static final String GET_USER_INFO_URL = BASE_URL + "/user/profile";

    public static final String UPDATE_USER_INFO_URL = BASE_URL + "/user/profile";

    public static final String GET_USER_PROFILE_URL = BASE_URL + "/users/profile/%d";

    public static final String LOGOUT_URL = BASE_URL + "/users/logout";

    public static final String VIRTUAL_HUMANS_URL = BASE_URL + "/virtual-humans";

    public static final String GET_BIND_CODE_URL = BASE_URL + "/device/%s/bind-code";

    public static final String BIND_BY_CODE_URL = BASE_URL + "/elder/elder/bind-by-code";

    public static final String BIND_LIST_URL = BASE_URL + "/elder-proxy/bind-list";

    public static final String DEVICE_REGISTER_URL = BASE_URL + "/device/register";

    public static final String GENERATE_BIND_CODE_URL = BASE_URL + "/bind/generate-code";

    public static final String GENERATE_CAPTCHA_URL = BASE_URL + "/auth/send-sms";

    public static final String CREATE_INVITE_CODE_URL = BASE_URL + "/auth/send-sms";

    public static final String APP_LOGIN_URL = BASE_URL + "/auth/phone-login";

    public static final String BIND_FAMILY_URL = BASE_URL + "/elder/elder/bind";

    // 文章相关
    public static final String ARTICLE_FAVORITE_URL = BASE_URL + "/article/%d/favorite?userId=%d";
    public static final String ARTICLE_UNFAVORITE_URL = BASE_URL + "/article/%d/unfavorite?userId=%d";
    public static final String ARTICLE_VIEW_URL = BASE_URL + "/article/%d/view";

    // 戏曲相关
    public static final String OPERA_FAVORITE_URL = BASE_URL + "/opera/%d/favorite?userId=%d";
    public static final String OPERA_UNFAVORITE_URL = BASE_URL + "/opera/%d/unfavorite?userId=%d";
    public static final String OPERA_VIEW_URL = BASE_URL + "/opera/%d/view";

    // 音乐相关
    public static final String MUSIC_FAVORITE_URL = BASE_URL + "/music/%d/favorite?userId=%d";
    public static final String MUSIC_UNFAVORITE_URL = BASE_URL + "/music/%d/unfavorite?userId=%d";

    // 社区帖子相关
    public static final String POSTS_WITH_IMAGES_URL = BASE_URL + "/posts/with-images";
    public static final String POST_DELETE_URL = BASE_URL + "/posts/%d";
    public static final String POST_VIEW_URL = BASE_URL + "/posts/%d/view";

    // 评论相关
    public static final String COMMENTS_URL = BASE_URL + "/comments";
    public static final String COMMENTS_BY_POST_URL = BASE_URL + "/comments/post/%d";
    public static final String COMMENT_DELETE_URL = BASE_URL + "/comments/%d";

    // 收藏记录相关
    public static final String COLLECTS_BY_USER_URL = BASE_URL + "/collects/user/%d";

    public static final String ALERT_REPORT_URL = BASE_URL + "/alerts/report";

    public static final int CONNECT_TIMEOUT = 10000;
    public static final int READ_TIMEOUT = 10000;
    public static final int WRITE_TIMEOUT = 10000;
}