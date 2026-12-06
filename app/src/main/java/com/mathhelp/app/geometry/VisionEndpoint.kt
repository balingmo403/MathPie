package com.mathhelp.app.geometry

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object VisionEndpoint {
    fun validate(baseUrl: String, model: String, allowHttp: Boolean): HttpUrl {
        require(baseUrl.isNotBlank()) { "请先在模型配置中填写视觉服务 Base URL" }
        require(model.isNotBlank()) { "请先填写支持图片输入的视觉模型名称" }
        val normalized = baseUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
        val url = requireNotNull(normalized.toHttpUrlOrNull()) {
            "视觉服务 Base URL 无效，请填写完整的 HTTPS 地址和兼容 API 路径"
        }
        require(url.username.isBlank() && url.password.isBlank() && url.query == null && url.fragment == null) {
            "视觉服务地址不能包含账号、密码或查询参数，请将 Key 填入独立的 API Key 栏"
        }
        require(url.isHttps || allowHttp) { "视觉服务必须使用 HTTPS 地址" }
        require(!url.encodedPath.trimEnd('/').endsWith("/chat/completions")) {
            "Base URL 请填写接口根路径，不要包含 /chat/completions"
        }
        return url
    }

    fun networkError(error: IOException): String = when (error) {
        is UnknownHostException -> "无法解析视觉服务地址，请检查网络和 Base URL 后重试"
        is SocketTimeoutException -> "视觉识别请求超时，请稍后重试或更换视觉模型"
        is ConnectException -> "无法连接视觉服务，请检查网络和服务地址"
        is SSLException -> "视觉服务安全连接失败，请检查 HTTPS 地址和证书"
        else -> "视觉服务连接中断，请检查网络后重试"
    }
}
