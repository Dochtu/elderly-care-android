package com.virhuman.testsdk.net

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class AuthInterceptorTest {

    @Test
    fun `injects Bearer header when token is available and header is absent`() {
        val interceptor = AuthInterceptor { "jwt-token-123" }
        val chain = FakeChain(Request.Builder().url("http://127.0.0.1:8080/api/app/post/page").build())

        interceptor.intercept(chain)

        assertEquals("Bearer jwt-token-123", chain.proceededRequest?.header("Authorization"))
    }

    @Test
    fun `skips injection when token is blank`() {
        val interceptor = AuthInterceptor { "   " }
        val chain = FakeChain(Request.Builder().url("http://127.0.0.1:8080/api/app/post/page").build())

        interceptor.intercept(chain)

        assertNull(chain.proceededRequest?.header("Authorization"))
    }

    @Test
    fun `preserves explicit Authorization header on request`() {
        val interceptor = AuthInterceptor { "default-token" }
        val req = Request.Builder()
            .url("http://127.0.0.1:8080/api/app/post/page")
            .header("Authorization", "Bearer custom-override")
            .build()
        val chain = FakeChain(req)

        interceptor.intercept(chain)

        assertEquals("Bearer custom-override", chain.proceededRequest?.header("Authorization"))
    }

    private class FakeChain(private val initialRequest: Request) : Interceptor.Chain {
        var proceededRequest: Request? = null

        override fun request(): Request = initialRequest

        override fun proceed(request: Request): Response {
            proceededRequest = request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(ResponseBody.create(MediaType.parse("application/json"), "{}"))
                .build()
        }

        override fun connection() = null
        override fun call() = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 10_000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 10_000
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 10_000
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}
