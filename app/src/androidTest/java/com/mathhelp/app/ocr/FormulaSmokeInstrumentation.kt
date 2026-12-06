package com.mathhelp.app.ocr

import android.app.Activity
import android.app.Instrumentation
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import java.io.File

/** Uses platform Instrumentation so the offline project needs no new test dependency. */
class FormulaSmokeInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val processor = FormulaPreprocessor()
            val blank = GrayImage(64, 64, FloatArray(64 * 64) { 255f })
            check(runCatching { processor.initial(blank) }.exceptionOrNull() is IllegalArgumentException)
            val ink = FloatArray(100 * 50) { 255f }
            for (y in 10 until 30) for (x in 20 until 80) ink[y * 100 + x] = 0f
            val padded = processor.initial(GrayImage(100, 50, ink))
            check(padded.width == 64 && padded.height == 32)
            val normalized = processor.tensor(padded)
            check(normalized.all { it.isFinite() })
            check(kotlin.math.abs(normalized[0] - (0f - .7931f) / .1738f) < .001f)
            check(kotlin.math.abs(normalized.last() - (1f - .7931f) / .1738f) < .001f)
            val inverted = processor.initial(GrayImage(100, 50, FloatArray(ink.size) { 255f - ink[it] }))
            check(inverted.pixels.contentEquals(padded.pixels))

            val fixture = File(targetContext.cacheDir, "formula-hyperbola-test.png")
            context.assets.open("formula-hyperbola.png").use { input ->
                fixture.outputStream().use { input.copyTo(it) }
            }
            try {
                val recognized = runBlocking {
                    OnDeviceMathOcrImpl(targetContext).recognize(Uri.fromFile(fixture), OcrMode.FORMULA)
                }
                val compact = recognized.latex.filterNot { it.isWhitespace() || it == '{' || it == '}' }
                check(compact == "\\fracx^2a^2-\\fracy^2b^2=1") {
                    "Unexpected formula: ${recognized.latex}"
                }
                check(recognized.rawText == recognized.latex)
                result.putString("stream", "PASS: blank, padding, normalization, inversion, real ONNX formula: ${recognized.latex}\n")
            } finally { fixture.delete() }
            finish(Activity.RESULT_OK, result)
        } catch (error: Throwable) {
            result.putString("stream", "FAIL: ${error.stackTraceToString()}\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
