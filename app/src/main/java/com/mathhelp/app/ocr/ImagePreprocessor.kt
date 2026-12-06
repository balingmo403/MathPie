package com.mathhelp.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Decoding is bounded before allocation; transparent pixels are composited over paper white. */
object ImagePreprocessor {
    fun load(context: Context, uri: Uri, maxEdge: Int = 3072): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片，请重新选图" }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("无法解码图片")
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
            } ?: 1
        } catch (_: java.io.IOException) { 1 }
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f)
                3 -> setRotate(180f)
                4 -> { setRotate(180f); postScale(-1f, 1f) }
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(-90f); postScale(-1f, 1f) }
                8 -> setRotate(-90f)
            }
        }
        val oriented = if (matrix.isIdentity) decoded else {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                .also { if (it !== decoded) decoded.recycle() }
        }
        val paper = Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
        Canvas(paper).apply {
            drawColor(Color.WHITE)
            drawBitmap(oriented, 0f, 0f, null)
        }
        oriented.recycle()
        return paper
    }

    fun grayscale(bitmap: Bitmap): GrayImage {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return GrayImage(bitmap.width, bitmap.height, FloatArray(pixels.size) { i ->
            val c = pixels[i]
            .299f * Color.red(c) + .587f * Color.green(c) + .114f * Color.blue(c)
        })
    }

    /** Mild contrast stretching for ML Kit, without hard thresholding away pencil strokes. */
    fun textBitmap(bitmap: Bitmap): Bitmap {
        val gray = grayscale(bitmap)
        val low = gray.pixels.minOrNull() ?: 0f
        val high = gray.pixels.maxOrNull() ?: 255f
        val range = max(32f, high - low)
        val pixels = IntArray(gray.pixels.size) { i ->
            val v = ((gray.pixels[i] - low) * 255f / range).roundToInt().coerceIn(0, 255)
            Color.rgb(v, v, v)
        }
        return Bitmap.createBitmap(pixels, gray.width, gray.height, Bitmap.Config.ARGB_8888)
    }
}

data class GrayImage(val width: Int, val height: Int, val pixels: FloatArray) {
    init { require(width > 0 && height > 0 && pixels.size == width * height) }
}

/** Formula-model contract: grayscale, normalize polarity/contrast, crop ink, pad, NCHW. */
class FormulaPreprocessor(
    private val maxWidth: Int = 672,
    private val maxHeight: Int = 192,
    private val stride: Int = 32,
    private val mean: Float = .7931f,
    private val std: Float = .1738f
) {
    fun initial(image: GrayImage): GrayImage = fit(pad(image))

    fun iteration(image: GrayImage, width: Int, height: Int): GrayImage =
        pad(fit(resize(image, width.coerceAtLeast(1), height.coerceAtLeast(1))))

    fun tensor(image: GrayImage): FloatArray =
        FloatArray(image.pixels.size) { (image.pixels[it] / 255f - mean) / std }

    private fun fit(image: GrayImage): GrayImage {
        val ratio = min(1f, min(maxWidth.toFloat() / image.width, maxHeight.toFloat() / image.height))
        val scaled = if (ratio < 1f) resize(
            image,
            max(1, (image.width * ratio).toInt()),
            max(1, (image.height * ratio).toInt())
        ) else image
        return extend(scaled, max(stride, scaled.width), max(stride, scaled.height))
    }

    private fun pad(image: GrayImage): GrayImage {
        val low = image.pixels.minOrNull() ?: 0f
        val high = image.pixels.maxOrNull() ?: 255f
        require(high - low >= 8f) { "没有检测到清晰公式，请靠近拍摄并裁剪到单个公式" }
        val pixels = FloatArray(image.pixels.size) { (image.pixels[it] - low) * 255f / (high - low) }
        val invert = pixels.average() < 128.0
        if (invert) for (i in pixels.indices) pixels[i] = 255f - pixels[i]
        var left = image.width
        var top = image.height
        var right = -1
        var bottom = -1
        for (y in 0 until image.height) for (x in 0 until image.width) {
            if (pixels[y * image.width + x] < 128f) {
                left = min(left, x); right = max(right, x)
                top = min(top, y); bottom = max(bottom, y)
            }
        }
        require(right >= left && bottom >= top) { "没有检测到公式笔画" }
        val w = right - left + 1
        val h = bottom - top + 1
        val paddedW = (w + stride - 1) / stride * stride
        val paddedH = (h + stride - 1) / stride * stride
        val output = FloatArray(paddedW * paddedH) { 255f }
        for (y in 0 until h) pixels.copyInto(
            output, y * paddedW, (top + y) * image.width + left, (top + y) * image.width + left + w
        )
        return GrayImage(paddedW, paddedH, output)
    }

    private fun extend(image: GrayImage, width: Int, height: Int): GrayImage {
        if (image.width == width && image.height == height) return image
        val output = FloatArray(width * height) { 255f }
        for (y in 0 until image.height) image.pixels.copyInto(
            output, y * width, y * image.width, (y + 1) * image.width
        )
        return GrayImage(width, height, output)
    }

    private fun resize(image: GrayImage, width: Int, height: Int): GrayImage {
        if (image.width == width && image.height == height) return image
        val output = FloatArray(width * height)
        for (y in 0 until height) {
            val sy = ((y + .5f) * image.height / height - .5f).coerceIn(0f, image.height - 1f)
            val y0 = sy.toInt()
            val y1 = min(y0 + 1, image.height - 1)
            val fy = sy - y0
            for (x in 0 until width) {
                val sx = ((x + .5f) * image.width / width - .5f).coerceIn(0f, image.width - 1f)
                val x0 = sx.toInt()
                val x1 = min(x0 + 1, image.width - 1)
                val fx = sx - x0
                val a = image.pixels[y0 * image.width + x0] * (1 - fx) + image.pixels[y0 * image.width + x1] * fx
                val b = image.pixels[y1 * image.width + x0] * (1 - fx) + image.pixels[y1 * image.width + x1] * fx
                output[y * width + x] = a * (1 - fy) + b * fy
            }
        }
        return GrayImage(width, height, output)
    }
}
