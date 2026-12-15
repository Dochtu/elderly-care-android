package com.virhuman.testsdk.net;

import com.virhuman.testsdk.BuildConfig;
import com.virhuman.testsdk.DemoApplication;
import com.virhuman.testsdk.utils.AuthStore;

import java.util.concurrent.TimeUnit;

import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * 统一网络客户端：
 * 集成 OkHttp 连接池、自定义鉴权拦截器（AuthInterceptor）、耗时监控拦截器（TimingInterceptor）
 * 以及 Retrofit 动态代理服务工厂，兼容 Java 存量接口与 Kotlin 协程挂起调用。
 */
public final class ApiClient {
    private static volatile OkHttpClient client;
    private static volatile Retrofit retrofit;

    private ApiClient() {
    }

    public static OkHttpClient get() {
        if (client != null) {
            return client;
        }
        synchronized (ApiClient.class) {
            if (client == null) {
                AuthInterceptor authInterceptor = new AuthInterceptor(() -> {
                    DemoApplication app = DemoApplication.getInstance();
                    return app != null ? AuthStore.getToken(app) : null;
                });

                TimingInterceptor timingInterceptor = new TimingInterceptor(1000L);

                HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
                logging.setLevel(BuildConfig.DEBUG
                        ? HttpLoggingInterceptor.Level.BASIC
                        : HttpLoggingInterceptor.Level.NONE);

                client = new OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .writeTimeout(15, TimeUnit.SECONDS)
                        .connectionPool(new ConnectionPool(5, 5, TimeUnit.MINUTES))
                        .addInterceptor(authInterceptor)
                        .addInterceptor(timingInterceptor)
                        .addInterceptor(logging)
                        .build();
            }
        }
        return client;
    }

    public static Retrofit getRetrofit() {
        if (retrofit != null) {
            return retrofit;
        }
        synchronized (ApiClient.class) {
            if (retrofit == null) {
                retrofit = new Retrofit.Builder()
                        .baseUrl(getNormalizedBaseUrl())
                        .client(get())
                        .addConverterFactory(GsonConverterFactory.create())
                        .build();
            }
        }
        return retrofit;
    }

    public static <T> T createService(Class<T> serviceClass) {
        return getRetrofit().create(serviceClass);
    }

    public static String getNormalizedBaseUrl() {
        String base = ApiConfig.BASE_URL;
        if (base == null || base.trim().isEmpty()) {
            return "http://127.0.0.1:8080/api/app/";
        }
        String trimmed = base.trim();
        return trimmed.endsWith("/") ? trimmed : (trimmed + "/");
    }
}
