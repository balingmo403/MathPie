package com.mathhelp.app.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.TextRecognition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class OcrMode { TEXT, FORMULA, GEOMETRY }

data class OcrResult(
    val rawText: String,
    val latex: String,
    val confidence: Float,
    val isModelReady: Boolean,
    val source: String
)

interface OnDeviceMathOcr {
    suspend fun recognize(imageUri: Uri, mode: OcrMode = OcrMode.TEXT): OcrResult
}

class OnDeviceMathOcrImpl(
    private val context: Context
) : OnDeviceMathOcr {
    override suspend fun recognize(imageUri: Uri, mode: OcrMode): OcrResult = withContext(Dispatchers.Default) {
        require(mode != OcrMode.GEOMETRY) { "几何图文识别请使用独立的几何题入口" }
        val bitmap = ImagePreprocessor.load(context, imageUri)
        try {
            if (mode == OcrMode.FORMULA) {
                val latex = OnnxFormulaRecognizer(context).recognize(ImagePreprocessor.grayscale(bitmap))
                OcrResult(latex, latex, -1f, true, "ONNX 本地公式识别 · LaTeX")
            } else {
                val prepared = ImagePreprocessor.textBitmap(bitmap)
                val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                try {
                    val text = recognizer.process(InputImage.fromBitmap(prepared, 0)).await().text.trim()
                    check(text.isNotBlank()) { "未识别到题目，请重新拍摄或切换到数学公式模式" }
                    OcrResult(text, "", -1f, true, "ML Kit 本地中文 OCR · 图像增强")
                } finally {
                    recognizer.close()
                    prepared.recycle()
                }
            }
        } finally {
            bitmap.recycle()
        }
    }
}
