package com.mathhelp.app.ocr

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.min

/** CPU inference for the pinned RapidLaTeXOCR encoder/decoder, without network access. */
class OnnxFormulaRecognizer(private val context: Context) {
    suspend fun recognize(image: GrayImage): String {
        val assets = FormulaModelAssets(context)
        val config = assets.config
        val preprocessor = FormulaPreprocessor(
            config.getInt("maxWidth"), config.getInt("maxHeight"), config.getInt("stride"),
            config.getDouble("mean").toFloat(), config.getDouble("std").toFloat()
        )
        val initial = preprocessor.initial(image)
        val vocabulary = assets.vocabulary()
        val environment = OrtEnvironment.getEnvironment()
        val started = System.nanoTime()
        val deadline = config.getLong("timeoutSeconds") * 1_000_000_000L
        suspend fun checkActive() {
            currentCoroutineContext().ensureActive()
            check(System.nanoTime() - started < deadline) { "公式识别超时，请缩小到单个公式后重试" }
        }
        fun session(name: String): OrtSession {
            val file = assets.materialize(name)
            return OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(min(4, Runtime.getRuntime().availableProcessors()).coerceAtLeast(1))
                environment.createSession(file.absolutePath, options)
            }
        }
        fun tensor(input: GrayImage): OnnxTensor = OnnxTensor.createTensor(
            environment, FloatBuffer.wrap(preprocessor.tensor(input)),
            longArrayOf(1, 1, input.height.toLong(), input.width.toLong())
        )

        var prepared = initial
        session("image_resizer.onnx").use { resizer ->
            var ratio = 1f
            var width = initial.width
            var height = initial.height
            for (attempt in 0 until 10) {
                checkActive()
                height = (height * ratio).toInt().coerceAtLeast(1)
                prepared = preprocessor.iteration(initial, width, height)
                val nextWidth = tensor(prepared).use { input ->
                    resizer.run(mapOf(resizer.inputNames.single() to input)).use { result ->
                        val values = (result[0] as OnnxTensor).floatBuffer
                        var best = 0
                        for (i in 1 until values.remaining()) if (values.get(i) > values.get(best)) best = i
                        (best + 1) * config.getInt("stride")
                    }
                }
                if (nextWidth == prepared.width) break
                width = nextWidth
                ratio = width.toFloat() / prepared.width
            }
        }
        checkActive()
        session("encoder.onnx").use { encoder ->
            tensor(prepared).use { input ->
                encoder.run(mapOf(encoder.inputNames.single() to input)).use { encoded ->
                    val contextTensor = encoded[0] as OnnxTensor
                    session("decoder.onnx").use { decoder ->
                        val inputs = decoder.inputInfo
                        fun inputName(type: OnnxJavaType): String = inputs.entries.single {
                            (it.value.info as TensorInfo).type == type
                        }.key
                        val tokenName = inputName(OnnxJavaType.INT64)
                        val maskName = inputName(OnnxJavaType.BOOL)
                        val contextName = inputName(OnnxJavaType.FLOAT)
                        val tokens = mutableListOf(config.getInt("bosToken").toLong())
                        val output = StringBuilder()
                        repeat(config.getInt("maxTokens")) {
                            checkActive()
                            val shape = longArrayOf(1, tokens.size.toLong())
                            OnnxTensor.createTensor(environment, LongBuffer.wrap(tokens.toLongArray()), shape).use { ids ->
                                OnnxTensor.createTensor(
                                    environment, ByteBuffer.wrap(ByteArray(tokens.size) { 1 }),
                                    shape, OnnxJavaType.BOOL
                                ).use { mask ->
                                    decoder.run(mapOf(tokenName to ids, maskName to mask, contextName to contextTensor)).use { result ->
                                        val logits = result[0] as OnnxTensor
                                        val info = logits.info as TensorInfo
                                        val vocabSize = info.shape.last().toInt()
                                        // The exported output head includes unused vocabulary slots.
                                        require(vocabulary.keys.all { it in 0 until vocabSize }) {
                                            "公式模型与词表版本不匹配"
                                        }
                                        val values = logits.floatBuffer
                                        val offset = values.remaining() - vocabSize
                                        var next = 0
                                        for (i in 1 until vocabSize) {
                                            if (values.get(offset + i) > values.get(offset + next)) next = i
                                        }
                                        if (next == config.getInt("eosToken")) {
                                            val latex = output.toString().replace("Ġ", " ")
                                                .replace("Ċ", "\n").replace("č", "\r").trim()
                                            check(latex.isNotBlank()) { "未识别到公式，请重新裁剪" }
                                            return latex
                                        }
                                        check(next > 2) { "公式识别失败，请确保只包含一个清晰公式" }
                                        check(vocabulary.containsKey(next)) { "模型生成了未知公式符号，请重新裁剪" }
                                        output.append(vocabulary.getValue(next))
                                        tokens.add(next.toLong())
                                    }
                                }
                            }
                        }
                        error("公式过长或识别未完成，请缩小识别范围")
                    }
                }
            }
        }
    }
}
