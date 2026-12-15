package com.virhuman.testsdk.net

import okhttp3.Interceptor
import okhttp3.Response

/**
 * OkHttp 统一鉴权拦截器：
 * 为未显式携带 Authorization 请求头的接口自动注入 Bearer Token，
 * 解耦业务层与鉴权存储（AuthStore）。
 */
class AuthInterceptor(
    private val tokenProvider: () -> String?
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (!original.header(HEADER_AUTHORIZATION).isNullOrBlank()) {
            return chain.proceed(original)
        }
        val token = tokenProvider()?.trim().orEmpty()
        if (token.isEmpty()) {
            return chain.proceed(original)
        }
        val authenticatedRequest = original.newBuilder()
            .header(HEADER_AUTHORIZATION, "$BEARER_PREFIX$token")
            .build()
        return chain.proceed(authenticatedRequest)
    }

    companion object {
        const val HEADER_AUTHORIZATION = "Authorization"
        const val BEARER_PREFIX = "Bearer "
    }
}
