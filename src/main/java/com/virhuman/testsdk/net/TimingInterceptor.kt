package com.virhuman.testsdk.net

import android.util.Log
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * OkHttp 请求耗时监控拦截器：
 * 基于单调时钟记录接口往返耗时并对超过阈值的慢请求输出告警标记。
 */
class TimingInterceptor(
    private val slowThresholdMs: Long = 1000L
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val startNs = System.nanoTime()
        val method = request.method()
        val url = request.url().toString()
        Log.d(TAG, "→ $method $url")

        val response = chain.proceed(request)
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
        val slowMarker = if (elapsedMs > slowThresholdMs) " ⚠️SLOW" else ""
        Log.d(TAG, "← ${response.code()} $method $url [${elapsedMs}ms]$slowMarker")
        return response
    }

    companion object {
        private const val TAG = "ApiTiming"
    }
}
