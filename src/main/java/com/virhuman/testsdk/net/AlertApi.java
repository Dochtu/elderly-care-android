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

public final class AlertApi {
    private static final String TAG = "AlertApi";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(ApiConfig.CONNECT_TIMEOUT, TimeUnit.MILLISECONDS)
            .readTimeout(ApiConfig.READ_TIMEOUT, TimeUnit.MILLISECONDS)
            .writeTimeout(ApiConfig.WRITE_TIMEOUT, TimeUnit.MILLISECONDS)
            .build();

    private static final Gson gson = new Gson();

    private AlertApi() {}

    public interface AlertCallback {
        void onSuccess(AlertResponse response);

        void onFailure(String errorMessage, Throwable t);
    }

    public static void reportFall(Context context, String elderlyId, AlertCallback callback) {
        reportAlert(context, elderlyId, "fall", "critical", null, null, null, callback);
    }

    public static void reportAlert(Context context, String userId, String eventType, String severity,
                                   String title, AlertLocation location, AlertSnapshot snapshot, AlertCallback callback) {
        if (callback == null) return;

        String token = context != null ? AuthStore.getToken(context) : null;
        if (TextUtils.isEmpty(token)) {
            callback.onFailure("未登录，请先登录", null);
            Log.e(TAG, "预警上报失败: token为空，用户未登录");
            return;
        }

        AlertRequest requestBody = new AlertRequest();
        requestBody.elderlyId = userId;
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
                        AlertResponse errorResult = gson.fromJson(responseBody, AlertResponse.class);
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
                    AlertResponse result = gson.fromJson(responseBody, AlertResponse.class);
                    if (result == null) {
                        callback.onFailure("响应解析失败: 返回数据为空", null);
                        return;
                    }
                    Log.d(TAG, "预警上报成功: broadcastTo=" + (result.data != null ? result.data.broadcastTo : 0));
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

    public static class AlertRequest {
        public String elderlyId;
        public String eventType;
        public String severity;
        public String title;
        public AlertLocation location;
        public AlertSnapshot snapshot;
    }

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

    public static class AlertResponse {
        public boolean success;
        public int code;
        public String message;
        public AlertData data;

        public static class AlertData {
            public String eventId;
            public int broadcastTo;
        }
    }
}