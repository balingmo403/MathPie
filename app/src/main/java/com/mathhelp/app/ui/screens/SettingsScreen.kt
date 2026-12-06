package com.mathhelp.app.ui.screens

import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mathhelp.app.data.AppSettings
import com.mathhelp.app.data.DeepSeekSettings
import com.mathhelp.app.data.GeometrySettings
import com.mathhelp.app.data.GeometrySettingsStore
import com.mathhelp.app.BuildConfig
import com.mathhelp.app.geometry.VisionEndpoint

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val appSettings = remember(context) { AppSettings(context) }
    val initialSettings = remember(appSettings) { appSettings.loadDeepSeek() }
    var baseUrl by remember { mutableStateOf(initialSettings.baseUrl) }
    var model by remember { mutableStateOf(initialSettings.model) }
    var apiKey by remember { mutableStateOf(initialSettings.apiKey) }
    var saved by remember { mutableStateOf(false) }
    var configError by remember { mutableStateOf<String?>(null) }
    val geometryStore = remember(context) { GeometrySettingsStore(context) }
    val initialGeometry = remember(geometryStore) { geometryStore.load() }
    var visionUrl by remember { mutableStateOf(initialGeometry.baseUrl) }
    var visionModel by remember { mutableStateOf(initialGeometry.model) }
    var visionKey by remember { mutableStateOf(initialGeometry.apiKey) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .background(Color(0xFFF6F8FB))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
            }
            Text("模型配置", style = MaterialTheme.typography.titleLarge)
        }

        Text(
            text = "分别配置解题模型和视觉识别模型。保存后直接生效，几何题识别需要联网，图片发送到你填写的视觉服务。",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF627D98)
        )

        Text("DeepSeek 解题模型", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Base URL") },
            singleLine = true
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("模型名称") },
            singleLine = true
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true
        )

        Text("在线视觉识别模型（几何题）", style = MaterialTheme.typography.titleMedium)
        Text("填写服务商提供的 OpenAI 兼容 Chat Completions 地址、支持图片输入的模型名称及其 Key。可使用与解题模型不同的服务商。",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(value = visionUrl, onValueChange = { visionUrl = it; saved = false },
            modifier = Modifier.fillMaxWidth(), label = { Text("视觉 Base URL") },
            supportingText = { Text("填写服务商的兼容 API 根路径，不含 /chat/completions") }, singleLine = true)
        OutlinedTextField(value = visionModel, onValueChange = { visionModel = it; saved = false },
            modifier = Modifier.fillMaxWidth(), label = { Text("视觉模型名称") },
            supportingText = { Text("填写服务商实际提供的视觉模型 ID，必须支持 image_url 输入") }, singleLine = true)
        OutlinedTextField(value = visionKey, onValueChange = { visionKey = it; saved = false },
            modifier = Modifier.fillMaxWidth(), label = { Text("视觉 API Key") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true)

        Button(
            onClick = {
                configError = null
                if (visionUrl.isNotBlank()) {
                    val validation = runCatching { VisionEndpoint.validate(visionUrl, visionModel, BuildConfig.DEBUG) }
                    if (validation.isFailure) {
                        configError = validation.exceptionOrNull()?.message
                        saved = false
                        return@Button
                    }
                }
                appSettings.saveDeepSeek(
                    DeepSeekSettings(
                        baseUrl = baseUrl.trim(),
                        model = model.trim(),
                        apiKey = apiKey.trim()
                    )
                )
                geometryStore.save(GeometrySettings(visionUrl, visionModel, visionKey))
                saved = true
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(Icons.Outlined.Save, contentDescription = null)
            Text("保存到本机")
        }

        configError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (saved) {
            Text(
                text = "配置已保存到本机。",
                color = Color(0xFF2F855A),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
