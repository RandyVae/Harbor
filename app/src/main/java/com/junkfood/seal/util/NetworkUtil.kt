package com.junkfood.seal.util

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.OkHttpClient

/** Shared HTTP client pool to reuse TCP/TLS/HTTP2 connections across Harbor resolvers and downloads. */
internal object NetworkUtil {
    val sharedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    internal data class ParsedProxy(
        val proxy: Proxy,
        val username: String? = null,
        val password: String? = null,
    )

    internal fun parseProxy(proxyUrl: String): Proxy? = parseProxyDetails(proxyUrl)?.proxy

    internal fun parseProxyDetails(proxyUrl: String): ParsedProxy? {
        val raw = proxyUrl.trim()
        if (raw.isEmpty()) return null
        val normalized = if ("://" in raw) raw else "http://$raw"
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val port =
            when {
                uri.port in 1..65535 -> uri.port
                scheme == "https" -> 443
                scheme.startsWith("socks") -> 1080
                else -> 80
            }
        val type =
            when {
                scheme == "http" || scheme == "https" -> Proxy.Type.HTTP
                scheme == "socks" || scheme == "socks5" || scheme == "socks5h" || scheme == "socks4" || scheme == "socks4a" ->
                    Proxy.Type.SOCKS
                else -> return null
            }
        val userInfo = uri.rawUserInfo
        val (user, pass) =
            if (!userInfo.isNullOrEmpty() && ":" in userInfo) {
                userInfo.substringBefore(':') to userInfo.substringAfter(':')
            } else {
                null to null
            }
        return ParsedProxy(
            proxy = Proxy(type, InetSocketAddress.createUnresolved(host, port)),
            username = user,
            password = pass,
        )
    }

    internal fun clientFor(
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
        connectTimeoutSec: Long = 8,
        readTimeoutSec: Long = 20,
        callTimeoutSec: Long = 45,
        followRedirects: Boolean = true,
    ): OkHttpClient {
        val builder =
            sharedClient
                .newBuilder()
                .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
                .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
                .callTimeout(callTimeoutSec, TimeUnit.SECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
        if (proxyEnabled && proxyUrl.isNotBlank()) {
            parseProxyDetails(proxyUrl)?.let { parsed ->
                builder.proxy(parsed.proxy)
                if (!parsed.username.isNullOrEmpty() && parsed.password != null) {
                    val credential = Credentials.basic(parsed.username, parsed.password)
                    builder.proxyAuthenticator(
                        Authenticator { _, response ->
                            response.request
                                .newBuilder()
                                .header("Proxy-Authorization", credential)
                                .build()
                        }
                    )
                }
            }
        }
        return builder.build()
    }
}
