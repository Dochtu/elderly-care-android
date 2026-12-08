package com.virhuman.testsdk.net;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.virhuman.testsdk.utils.AuthStore;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class DeviceApi {
    private static final String TAG = "DeviceApi";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(ApiConfig.CONNECT_TIMEOUT, TimeUnit.MILLISECONDS)
            .readTimeout(ApiConfig.READ_TIMEOUT, TimeUnit.MILLISECONDS)
            .writeTimeout(ApiConfig.WRITE_TIMEOUT, TimeUnit.MILLISECONDS)
            .build();

    private static final Gson gson = new Gson();

    private DeviceApi() {}

    public interface DeviceRegisterCallback {
        void onSuccess(DeviceRegisterResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface BindByCodeCallback {
        void onSuccess(BindByCodeResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface BindListCallback {
        void onSuccess(BindListResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface GenerateCaptchaCallback {
        void onSuccess(GenerateCaptchaResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface CreateInviteCodeCallback {
        void onSuccess(CreateInviteCodeResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface AppLoginCallback {
        void onSuccess(AppLoginResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface BindFamilyCallback {
        void onSuccess(BindFamilyResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface GetBindCodeCallback {
        void onSuccess(GetBindCodeResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface GenerateBindCodeCallback {
        void onSuccess(GenerateBindCodeResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public interface AlertReportCallback {
        void onSuccess(AlertReportResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public static void getBindCode(Context context, String deviceId, GetBindCodeCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "获取绑定码失败: token为空，用户未登录");
            return;
        }

        if (isBlank(deviceId)) {
            callback.onFailure("设备ID不能为空", null);
            return;
        }

        String url = String.format(ApiConfig.GET_BIND_CODE_URL, deviceId);
        Log.d(TAG, "========== 获取绑定码请求开始 ==========");
        Log.d(TAG, "URL: " + url);
        Log.d(TAG, "Method: GET");
        Log.d(TAG, "Token: " + (token != null ? "已获取(长度:" + token.length() + ")" : "null"));
        Log.d(TAG, "======================================");

        Request request = new Request.Builder()
                .url(url)
                .get()
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "获取绑定码请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 获取绑定码响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        GetBindCodeResponse errorResult = gson.fromJson(responseBody, GetBindCodeResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "获取绑定码失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    GetBindCodeResponse result = gson.fromJson(responseBody, GetBindCodeResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "获取绑定码成功: bindCode=" + (result.data != null ? result.data.bindCode : "null"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void generateBindCode(Context context, GenerateBindCodeCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "生成绑定码失败: token为空，用户未登录");
            return;
        }

        Log.d(TAG, "========== 生成绑定码请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.GENERATE_BIND_CODE_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "Token: " + (token != null ? "已获取(长度:" + token.length() + ")" : "null"));
        Log.d(TAG, "======================================");

        RequestBody body = RequestBody.create(JSON, "{}");

        Request request = new Request.Builder()
                .url(ApiConfig.GENERATE_BIND_CODE_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "生成绑定码请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 生成绑定码响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        GenerateBindCodeResponse errorResult = gson.fromJson(responseBody, GenerateBindCodeResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "生成绑定码失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    GenerateBindCodeResponse result = gson.fromJson(responseBody, GenerateBindCodeResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "生成绑定码成功: bindCode=" + (result.data != null ? result.data.bindCode : "null"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void registerDevice(Context context, String deviceId, String pushToken, DeviceRegisterCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "设备注册失败: token为空，用户未登录");
            return;
        }

        if (isBlank(deviceId)) {
            callback.onFailure("设备ID不能为空", null);
            return;
        }

        DeviceRegisterRequest requestBody = new DeviceRegisterRequest();
        requestBody.deviceId = deviceId;
        requestBody.deviceType = "android_app";
        requestBody.phoneNumber = pushToken;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== 设备注册请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.DEVICE_REGISTER_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "DeviceId: " + deviceId);
        Log.d(TAG, "Token: " + (token != null ? "已获取(长度:" + token.length() + ")" : "null"));
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");
        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.DEVICE_REGISTER_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "设备注册请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 设备注册响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "响应头: " + response.headers().toString());
                Log.d(TAG, "请求URL: " + call.request().url());
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        DeviceRegisterResponse errorResult = gson.fromJson(responseBody, DeviceRegisterResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "设备注册失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    DeviceRegisterResponse result = gson.fromJson(responseBody, DeviceRegisterResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "设备注册成功: bindCode=" + (result.data != null ? result.data.bindCode : "null"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    private static String getErrorMessage(Throwable e) {
        if (e == null) {
            return "网络请求失败";
        }

        if (e instanceof UnknownHostException || e instanceof ConnectException) {
            return "无法连接到服务器";
        } else if (e instanceof SocketTimeoutException) {
            return "连接超时";
        } else if (e instanceof IOException) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("Failed to connect")) {
                return "连接失败";
            }
            return "网络错误: " + msg;
        }

        return "网络请求失败: " + (e.getMessage() != null ? e.getMessage() : "未知错误");
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public static class DeviceRegisterRequest {
        public String deviceId;
        public String deviceType;
        public String phoneNumber;
    }

    public static class DeviceRegisterResponse {
        public int code;
        public String message;
        public DeviceData data;

        public static class DeviceData {
            public String deviceId;
            public String bindCode;
            public String bindQrUrl;
            public String expireAt;
        }
    }

    public static void bindByCode(Context context, String bindCode, String relation, BindByCodeCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "绑定失败: token为空，用户未登录");
            return;
        }

        if (isBlank(bindCode)) {
            callback.onFailure("绑定码不能为空", null);
            return;
        }

        BindByCodeRequest requestBody = new BindByCodeRequest();
        requestBody.bindCode = bindCode;
        requestBody.relation = relation;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== 绑定请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.BIND_BY_CODE_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "BindCode: " + bindCode);
        Log.d(TAG, "Relation: " + relation);
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");

        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.BIND_BY_CODE_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "绑定请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 绑定响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        BindByCodeResponse errorResult = gson.fromJson(responseBody, BindByCodeResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "绑定失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    BindByCodeResponse result = gson.fromJson(responseBody, BindByCodeResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "绑定成功: " + (result.data != null ? result.data : "success"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void getBindList(Context context, BindListCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "查询绑定列表失败: token为空，用户未登录");
            return;
        }

        Log.d(TAG, "========== 查询绑定列表请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.BIND_LIST_URL);
        Log.d(TAG, "Method: GET");
        Log.d(TAG, "======================================");

        Request request = new Request.Builder()
                .url(ApiConfig.BIND_LIST_URL)
                .get()
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "查询绑定列表请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 查询绑定列表响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        BindListResponse errorResult = gson.fromJson(responseBody, BindListResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "查询绑定列表失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    BindListResponse result = gson.fromJson(responseBody, BindListResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "查询绑定列表成功: count=" + (result.data != null ? result.data.size() : 0));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static class BindByCodeRequest {
        public String bindCode;
        public String relation;
    }

    public static class BindByCodeResponse {
        public int code;
        public String message;
        public String data;
    }

    public static class BindListResponse {
        public int code;
        public String message;
        public java.util.List<BindListItem> data;

        public static class BindListItem {
            public int id;
            public String account;
            public String username;
            public String phone;
            public String realname;
            public String avatar;
        }
    }

    public static class GetBindCodeResponse {
        public int code;
        public String message;
        public GetBindCodeData data;

        public static class GetBindCodeData {
            public String deviceId;
            public String bindCode;
            public String bindQrUrl;
            public String expireAt;
        }
    }

    public static class GenerateBindCodeResponse {
        public int code;
        public String message;
        public GenerateBindCodeData data;

        public static class GenerateBindCodeData {
            public String bindCode;
            public Long expireIn;
            public String elderlyId;
            public Long expireAt;
            public Long generatedAt;
        }
    }

    

    public static void generateCaptcha(Context context, String phone, GenerateCaptchaCallback callback) {
        if (callback == null) return;

        if (isBlank(phone)) {
            callback.onFailure("手机号不能为空", null);
            return;
        }

        GenerateCaptchaRequest requestBody = new GenerateCaptchaRequest();
        requestBody.phone = phone;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== 生成验证码请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.GENERATE_CAPTCHA_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "Phone: " + phone);
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");
        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.GENERATE_CAPTCHA_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "生成验证码请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 生成验证码响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        GenerateCaptchaResponse errorResult = gson.fromJson(responseBody, GenerateCaptchaResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "生成验证码失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    GenerateCaptchaResponse result = gson.fromJson(responseBody, GenerateCaptchaResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "生成验证码成功");
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void createInviteCode(Context context, CreateInviteCodeCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "生成邀请码失败: token为空，用户未登录");
            return;
        }

        Log.d(TAG, "========== 生成邀请码请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.CREATE_INVITE_CODE_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "======================================");

        RequestBody body = RequestBody.create(JSON, "{}");

        Request request = new Request.Builder()
                .url(ApiConfig.CREATE_INVITE_CODE_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "生成邀请码请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 生成邀请码响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        CreateInviteCodeResponse errorResult = gson.fromJson(responseBody, CreateInviteCodeResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "生成邀请码失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    CreateInviteCodeResponse result = gson.fromJson(responseBody, CreateInviteCodeResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "生成邀请码成功: inviteCode=" + (result.data != null ? result.data.inviteCode : "null"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void appLogin(Context context, String phone, String captcha, AppLoginCallback callback) {
        if (callback == null) return;

        if (isBlank(phone)) {
            callback.onFailure("手机号不能为空", null);
            return;
        }

        if (isBlank(captcha)) {
            callback.onFailure("验证码不能为空", null);
            return;
        }

        AppLoginRequest requestBody = new AppLoginRequest();
        requestBody.phone = phone;
        requestBody.smsCode = captcha;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== APP登录请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.APP_LOGIN_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "Phone: " + phone);
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");
        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.APP_LOGIN_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "APP登录请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== APP登录响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        AppLoginResponse errorResult = gson.fromJson(responseBody, AppLoginResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "APP登录失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    AppLoginResponse result = gson.fromJson(responseBody, AppLoginResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "APP登录成功: token=" + (result.data != null && result.data.token != null ? "已获取" : "null"));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static void bindFamily(Context context, String phone, String relation, BindFamilyCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "绑定亲情关系失败: token为空，用户未登录");
            return;
        }

        if (isBlank(phone)) {
            callback.onFailure("手机号不能为空", null);
            return;
        }

        if (isBlank(relation)) {
            callback.onFailure("关系不能为空", null);
            return;
        }

        BindFamilyRequest requestBody = new BindFamilyRequest();
        requestBody.phone = phone;
        requestBody.relation = relation;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== 绑定亲情关系请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.BIND_FAMILY_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "Phone: " + phone);
        Log.d(TAG, "Relation: " + relation);
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");
        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.BIND_FAMILY_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "绑定亲情关系请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 绑定亲情关系响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        BindFamilyResponse errorResult = gson.fromJson(responseBody, BindFamilyResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "绑定亲情关系失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    BindFamilyResponse result = gson.fromJson(responseBody, BindFamilyResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "绑定亲情关系成功");
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static class GenerateCaptchaRequest {
        public String phone;
    }

    public static class GenerateCaptchaResponse {
        public int code;
        public String message;
        public Object data;
    }

    public static class CreateInviteCodeResponse {
        public int code;
        public String message;
        public CreateInviteCodeData data;

        public static class CreateInviteCodeData {
            public String inviteCode;
            public String expireAt;
        }
    }

    public static class AppLoginRequest {
        public String phone;
        public String smsCode;
    }

    public static class AppLoginResponse {
        public int code;
        public String msg;
        public String message;
        public AppLoginData data;

        public static class AppLoginData {
            public String token;
            public AppLoginUser user;

            public static class AppLoginUser {
                public int id;
                public String account;
                public String username;
                public String phone;
                public String realname;
                public String avatar;
                public String role;
            }
        }
    }

    public static class BindFamilyRequest {
        public String phone;
        public String relation;
    }

    public static class BindFamilyResponse {
        public int code;
        public String message;
        public Object data;
    }

    public static void reportAlert(Context context, String elderlyId, String eventType, String severity,
                                   String title, AlertReportRequest.AlertLocation location, 
                                   AlertReportRequest.AlertSnapshot snapshot, AlertReportCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "预警上报失败: token为空，用户未登录");
            return;
        }

        AlertReportRequest requestBody = new AlertReportRequest();
        requestBody.elderlyId = elderlyId;
        requestBody.eventType = eventType;
        requestBody.severity = severity;
        requestBody.title = title;
        requestBody.location = location;
        requestBody.snapshot = snapshot;

        String json = gson.toJson(requestBody);
        Log.d(TAG, "========== 预警上报请求开始 ==========");
        Log.d(TAG, "URL: " + ApiConfig.ALERT_REPORT_URL);
        Log.d(TAG, "Method: POST");
        Log.d(TAG, "请求体: " + json);
        Log.d(TAG, "======================================");
        RequestBody body = RequestBody.create(JSON, json);

        Request request = new Request.Builder()
                .url(ApiConfig.ALERT_REPORT_URL)
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "预警上报请求失败", e);
                String errorMsg = getErrorMessage(e);
                callback.onFailure(errorMsg, e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String responseBody = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "========== 预警上报响应开始 ==========");
                Log.d(TAG, "HTTP状态码: " + response.code());
                Log.d(TAG, "响应体: " + responseBody);
                Log.d(TAG, "======================================");

                if (!response.isSuccessful()) {
                    String errorMsg = "服务器错误: " + response.code();
                    try {
                        AlertReportResponse errorResult = gson.fromJson(responseBody, AlertReportResponse.class);
                        if (errorResult != null && errorResult.message != null && !errorResult.message.trim().isEmpty()) {
                            errorMsg = errorResult.message;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "解析错误响应失败", e);
                    }
                    Log.e(TAG, "预警上报失败: " + errorMsg);
                    callback.onFailure(errorMsg, null);
                    return;
                }

                try {
                    AlertReportResponse result = gson.fromJson(responseBody, AlertReportResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "预警上报成功: broadcastCount=" + (result.data != null ? result.data.broadcastCount : 0));
                    callback.onSuccess(result);
                } catch (JsonSyntaxException e) {
                    Log.e(TAG, "JSON解析失败: " + responseBody, e);
                    callback.onFailure("响应解析失败: " + e.getMessage(), e);
                }
            }
        });
    }

    public static class AlertReportRequest {
        public String elderlyId;
        public String eventType;
        public String severity;
        public String title;
        public AlertLocation location;
        public AlertSnapshot snapshot;

        public static class AlertLocation {
            public double latitude;
            public double longitude;
            public String address;
        }

        public static class AlertSnapshot {
            public int heartRate;
            public int bloodPressureSys;
            public int bloodPressureDia;
        }
    }

    public static class AlertReportResponse {
        public int code;
        public String message;
        public AlertReportData data;

        public static class AlertReportData {
            public String alertId;
            public int broadcastCount;
            public String createdAt;
        }
    }
}