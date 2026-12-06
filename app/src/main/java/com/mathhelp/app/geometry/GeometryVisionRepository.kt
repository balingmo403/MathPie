package com.mathhelp.app.geometry

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.ConnectivityManager
import android.util.Base64
import com.mathhelp.app.BuildConfig
import com.mathhelp.app.data.GeometrySettingsStore
import com.mathhelp.app.data.remote.ChatCompletionResponse
import com.mathhelp.app.ocr.ImagePreprocessor
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class VisionMessage(val role: String, val content: List<Map<String, Any>>)
data class VisionRequest(
    val model: String,
    val messages: List<VisionMessage>,
    val temperature: Double = 0.1,
    @Json(name = "max_tokens") val maxTokens: Int = 4096,
    val stream: Boolean = false
)
interface GeometryVisionApi {
    @POST("chat/completions")
    suspend fun recognize(@Header("Authorization") authorization: String?, @Body request: VisionRequest): ChatCompletionResponse
}

class GeometryVisionRepository(private val context: Context) {
    /** Called only when the user taps the online recognition button. */
    suspend fun recognize(uri: Uri, stage: SchoolStage): GeometryRecognition {
        val config = GeometrySettingsStore(context).load()
        val url = VisionEndpoint.validate(config.baseUrl, config.model, BuildConfig.DEBUG)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        check(connectivity?.activeNetwork != null) { "当前未连接网络，几何题识别需要联网，请连接网络后重试" }
        val dataUrl = withContext(Dispatchers.Default) {
            // Preserve colored angle/equal-length markers; formula thresholding would lose information.
            val bitmap = ImagePreprocessor.load(context, uri, maxEdge = 2048)
            try {
                val bytes = ByteArrayOutputStream().use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output))
                    output.toByteArray()
                }
                "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            } finally { bitmap.recycle() }
        }
        val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
        val api = Retrofit.Builder().baseUrl(url).client(client)
            .addConverterFactory(MoshiConverterFactory.create(
                Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            )).build().create(GeometryVisionApi::class.java)
        val response = try {
            api.recognize(config.apiKey.takeIf { it.isNotBlank() }?.let { "Bearer $it" }, VisionRequest(
                config.model, listOf(VisionMessage("user", listOf(
                    mapOf("type" to "text", "text" to GeometryProtocol.recognitionPrompt(stage)),
                    mapOf("type" to "image_url", "image_url" to mapOf("url" to dataUrl))
                )))
            ))
        } catch (error: HttpException) {
            throw IllegalStateException(when (error.code()) {
                401, 403 -> "视觉服务授权失败，请检查独立的视觉 API Key"
                400, 422 -> "视觉服务不接受当前图片请求，请确认所选模型支持图片输入及 Chat Completions 接口"
                404 -> "视觉服务地址或模型不存在，请确认地址以 /v1/ 等兼容路径结尾"
                413 -> "视觉服务拒绝图片大小，请缩小裁剪范围"
                429 -> "视觉服务繁忙或配额不足，请稍后重试"
                else -> "视觉服务请求失败（HTTP ${error.code()}），请稍后重试或修改模型配置"
            })
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            throw IllegalStateException(VisionEndpoint.networkError(error), error)
        } finally {
            client.connectionPool.evictAll()
        }
        val choice = response.choices.firstOrNull() ?: error("视觉模型没有返回识别内容")
        return withContext(Dispatchers.Default) { GeometryProtocol.parse(choice.message.content) }
    }
}
