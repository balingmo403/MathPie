package com.mathhelp.app.ui.screens

import android.net.Uri
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathhelp.app.data.GeometrySettingsStore
import com.mathhelp.app.geometry.GeometryProtocol
import com.mathhelp.app.geometry.GeometryVisionRepository
import com.mathhelp.app.geometry.SchoolStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun GeometryReviewScreen(
    photoUri: Uri, onBack: () -> Unit, onSettings: () -> Unit, onSolve: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stageName by rememberSaveable(photoUri.toString()) { mutableStateOf(SchoolStage.MIDDLE.name) }
    val stage = SchoolStage.valueOf(stageName)
    var draft by rememberSaveable(photoUri.toString()) { mutableStateOf("") }
    var reviewed by rememberSaveable(photoUri.toString()) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val config = GeometrySettingsStore(context).load()
    BackHandler { job?.cancel(); onBack() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { job?.cancel(); onBack() }) { Text("返回") }
            Text("几何题识别", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = onSettings, enabled = !busy) { Text("模型配置") }
        }
        AndroidView(factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            update = { it.setImageURI(photoUri) }, modifier = Modifier.fillMaxWidth().height(220.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SchoolStage.entries.forEach { item ->
                FilterChip(selected = stage == item, enabled = !busy,
                    onClick = { stageName = item.name; reviewed = false },
                    label = { Text(item.label) })
            }
        }
        Text("请保留整道题的文字与图形。识别结果需逐项核对，不能仅凭外观认定平行、垂直或等长。")
        Text("视觉服务：${config.baseUrl.ifBlank { "未配置" }}\n模型：${config.model}",
            style = MaterialTheme.typography.bodySmall)
        Text("几何题识别需要联网。点击“在线识别”会将当前图片发送至你配置的视觉服务，识别后的文字条件交给 DeepSeek 解题。",
            style = MaterialTheme.typography.bodySmall)
        if (config.baseUrl.isBlank() || config.model.isBlank()) {
            Text("请先配置视觉模型的 Base URL、模型名称和 API Key。",
                color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("配置视觉识别模型") }
        }
        Button(enabled = !busy && config.baseUrl.isNotBlank() && config.model.isNotBlank(),
            onClick = {
                busy = true; error = null; reviewed = false
                job = scope.launch {
                    try {
                        draft = GeometryVisionRepository(context.applicationContext).recognize(photoUri, stage).editableText()
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "几何图文识别失败，请重试" }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (draft.isBlank()) "在线识别几何题" else "重新在线识别") }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { job?.cancel() }) { Text("取消识别") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(value = draft, onValueChange = { draft = it; reviewed = false },
            enabled = !busy, modifier = Modifier.fillMaxWidth(), minLines = 8,
            label = { Text("题干、图形条件、求解目标（可修改）") })
        Row {
            Checkbox(checked = reviewed, enabled = !busy && draft.isNotBlank(), onCheckedChange = { reviewed = it })
            Text("我已对照原图核对点名、数值、标记与求解目标。未确认的条件保留为待核实。",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        }
        Button(enabled = !busy && reviewed && draft.isNotBlank(), modifier = Modifier.fillMaxWidth(),
            onClick = { onSolve(GeometryProtocol.solverQuestion(stage, draft.trim())) }) {
            Text("提交已核对条件给 DeepSeek 解题")
        }
    }
}
