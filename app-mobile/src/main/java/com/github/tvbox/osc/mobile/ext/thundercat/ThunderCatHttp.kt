package com.github.tvbox.osc.mobile.ext.thundercat

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * ThunderCat 的下载安全姿态移植（原 Infrastructure/SafeHttpClient.cs +
 * UrlSafetyValidator.cs，MIT，见 ThunderCatCore.kt 文件头）：
 * 只允许 HTTPS + 443 + host 白名单，手动跟随最多 3 次重定向且每跳重新校验，
 * 单次尝试超时、最多 2 次尝试、响应大小上限流式截断。
 *
 * 与原实现的一处有意偏离：不做 DNS 公网地址校验。原实现跑在 Emby 服务器上防 SSRF；
 * Koreplay 是手机客户端，只请求固定的白名单 host，且不少用户开代理 fake-IP
 * （域名解析到 198.18.x.x），保留那层校验会把正常用户挡在门外。
 */
internal class UrlPolicy(vararg allowedHosts: String) {
    private val hosts = allowedHosts.map { it.lowercase() }.toSet()
    fun isHostAllowed(host: String): Boolean = host.lowercase() in hosts
}

internal class UrlNotAllowedException(message: String) : IOException(message)

internal object ThunderCatHttp {
    const val USER_AGENT =
        "Koreplay-ThunderCat/1.0.0 (+https://github.com/drunkleee/Emby.Subtitle.ThunderCat)"
    private const val MAX_REDIRECTS = 3

    private val clients = HashMap<Long, OkHttpClient>()

    private fun client(timeoutMs: Long): OkHttpClient = synchronized(clients) {
        clients.getOrPut(timeoutMs) {
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
        }
    }

    fun validate(url: String, policy: UrlPolicy) {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw UrlNotAllowedException("URL 不合法")
        if (!uri.isAbsolute || !uri.scheme.equals("https", ignoreCase = true)) {
            throw UrlNotAllowedException("只允许 HTTPS 地址")
        }
        if (!uri.rawUserInfo.isNullOrEmpty()) throw UrlNotAllowedException("地址不能带用户信息")
        if (uri.port != -1 && uri.port != 443) throw UrlNotAllowedException("只允许 443 端口")
        val host = uri.host.orEmpty()
        if (host.isEmpty() || !policy.isHostAllowed(host)) {
            throw UrlNotAllowedException("域名不在白名单内：$host")
        }
    }

    /**
     * GET 并返回 bytes。非 2xx、IO 错误重试（共 [attempts] 次）；
     * 白名单校验失败和响应超限不重试。调用方取消时取消在途请求。
     */
    suspend fun getBytes(
        url: String,
        policy: UrlPolicy,
        maxBytes: Int,
        timeoutMs: Long,
        attempts: Int = 2,
    ): ByteArray {
        var lastError: Exception? = null
        for (attempt in 1..attempts) {
            currentCoroutineContext().ensureActive()
            try {
                return getBytesOnce(url, policy, maxBytes, timeoutMs)
            } catch (error: CancellationException) {
                throw error
            } catch (error: UrlNotAllowedException) {
                throw error
            } catch (error: ResponseTooLargeException) {
                throw error
            } catch (error: Exception) {
                lastError = error
                if (attempt < attempts) delay(250L * attempt + Random.nextLong(0, 100))
            }
        }
        throw lastError ?: IOException("请求失败")
    }

    private class ResponseTooLargeException : IOException("响应超过大小上限")

    private suspend fun getBytesOnce(
        startUrl: String,
        policy: UrlPolicy,
        maxBytes: Int,
        timeoutMs: Long,
    ): ByteArray {
        var url = startUrl
        for (redirect in 0..MAX_REDIRECTS) {
            validate(url, policy)
            val response = execute(url, timeoutMs)
            response.use {
                val code = it.code()
                if (code in intArrayOf(301, 302, 303, 307, 308)) {
                    val location = it.header("Location")
                        ?: throw IOException("重定向缺少 Location")
                    if (redirect == MAX_REDIRECTS) throw IOException("重定向次数过多")
                    url = SubtitleCatHtmlParser.resolveUrl(url, location)
                        ?: throw IOException("重定向地址不合法")
                    return@use
                }
                if (!it.isSuccessful) throw IOException("HTTP $code")
                val body = it.body() ?: throw IOException("响应为空")
                if (body.contentLength() > maxBytes) throw ResponseTooLargeException()
                val input = body.byteStream()
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (output.size() + read > maxBytes) throw ResponseTooLargeException()
                    output.write(buffer, 0, read)
                }
                return output.toByteArray()
            }
        }
        throw IOException("重定向次数过多")
    }

    private suspend fun execute(url: String, timeoutMs: Long): Response =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build()
            val call = client(timeoutMs).newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) {
                        continuation.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }
}
