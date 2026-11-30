package com.phasma.launcher.core.di

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class NetworkModuleTest {

    private val logging = NetworkModule.provideOkHttpClient().interceptors
        .filterIsInstance<HttpLoggingInterceptor>()

    @Test
    fun `bodies are never logged`() {
        logging.forEach { assertNotEquals(HttpLoggingInterceptor.Level.BODY, it.level) }
    }

    @Test
    fun `authorization header never reaches the log`() {
        val lines = mutableListOf<String>()
        val interceptor = NetworkModule.loggingInterceptor { lines += it }
            .apply { level = HttpLoggingInterceptor.Level.HEADERS } // worst case allowed in debug
        val request = Request.Builder().url("https://api.example.com/")
            .header("Authorization", "Bearer SECRET-TOKEN").build()
        interceptor.intercept(FakeChain(request))
        assertFalse(lines.joinToString("\n"), lines.any { "SECRET-TOKEN" in it })
    }

    private class FakeChain(private val request: Request) : Interceptor.Chain {
        override fun request() = request
        override fun proceed(request: Request) = Response.Builder().request(request)
            .protocol(Protocol.HTTP_1_1).code(200).message("OK").body("{}".toResponseBody()).build()
        override fun connection() = null
        override fun call() = throw UnsupportedOperationException()
        override fun connectTimeoutMillis() = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit) = this
        override fun readTimeoutMillis() = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit) = this
        override fun writeTimeoutMillis() = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit) = this
    }
}
