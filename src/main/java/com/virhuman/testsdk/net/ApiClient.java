package com.virhuman.testsdk.net;

import android.util.Log;

import java.util.concurrent.TimeUnit;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.logging.HttpLoggingInterceptor;

public final class ApiClient {
    private static volatile OkHttpClient client;
    private static final String TAG = "ApiTiming";

    private ApiClient() {}

    public static OkHttpClient get() {
        if (client != null) return client;
        synchronized (ApiClient.class) {
            if (client == null) {
                HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
                logging.setLevel(HttpLoggingInterceptor.Level.BODY);

                // 请求耗时拦截器
                Interceptor timingInterceptor = chain -> {
                    Request request = chain.request();
                    long startTime = System.currentTimeMillis();
                    String method = request.method();
                    String url = request.url().toString();
                    Log.d(TAG, "→ " + method + " " + url);

                    Response response = chain.proceed(request);
                    long elapsed = System.currentTimeMillis() - startTime;
                    String marker = elapsed > 1000 ? " ⚠️SLOW" : "";
                    Log.d(TAG, "← " + response.code() + " " + method + " " + url + " [" + elapsed + "ms]" + marker);
                    return response;
                };

                client = new OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .writeTimeout(15, TimeUnit.SECONDS)
                        .addInterceptor(timingInterceptor)
                        .addInterceptor(logging)
                        .build();
            }
        }
        return client;
    }
}


