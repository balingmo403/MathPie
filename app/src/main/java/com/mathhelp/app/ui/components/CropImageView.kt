package com.mathhelp.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class CropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private enum class DragMode {
        NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
    }

    private var bitmap: Bitmap? = null
    private val imageRect = RectF()
    private val cropRect = RectF()
    private var cropInitialized = false
    private var dragMode = DragMode.NONE
    private var lastX = 0f
    private var lastY = 0f
    private val density = resources.displayMetrics.density
    private val handleRadius = 8f * density
    private val handleTouchRadius = 40f * density
    private val minimumCropSize = 80f * density

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 0, 0, 0)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    fun setImageUri(uri: Uri) {
        val decoded = decodeSampledBitmap(uri)
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val oriented = if (degrees == 0f) {
            decoded
        } else {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(
                decoded,
                0,
                0,
                decoded.width,
                decoded.height,
                matrix,
                true
            ).also { decoded.recycle() }
        }

        bitmap?.recycle()
        bitmap = oriented
        cropInitialized = false
        updateImageRect()
        invalidate()
    }

    fun cropToCache(): Uri {
        val source = bitmap ?: error("图片尚未加载完成")
        check(imageRect.width() > 0f && cropRect.width() > 0f) { "裁剪区域无效" }

        val scaleX = source.width / imageRect.width()
        val scaleY = source.height / imageRect.height()
        val left = ((cropRect.left - imageRect.left) * scaleX)
            .roundToInt()
            .coerceIn(0, source.width - 1)
        val top = ((cropRect.top - imageRect.top) * scaleY)
            .roundToInt()
            .coerceIn(0, source.height - 1)
        val right = ((cropRect.right - imageRect.left) * scaleX)
            .roundToInt()
            .coerceIn(left + 1, source.width)
        val bottom = ((cropRect.bottom - imageRect.top) * scaleY)
            .roundToInt()
            .coerceIn(top + 1, source.height)

        val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
        val output = File.createTempFile("math-pi-crop-", ".jpg", context.cacheDir)
        output.outputStream().use { stream ->
            check(cropped.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                "保存裁剪图片失败"
            }
        }
        cropped.recycle()
        return Uri.fromFile(output)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateImageRect()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val source = bitmap ?: return
        if (imageRect.isEmpty) updateImageRect()

        canvas.drawBitmap(source, null, imageRect, bitmapPaint)
        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, cropRect.top, shadePaint)
        canvas.drawRect(imageRect.left, cropRect.bottom, imageRect.right, imageRect.bottom, shadePaint)
        canvas.drawRect(imageRect.left, cropRect.top, cropRect.left, cropRect.bottom, shadePaint)
        canvas.drawRect(cropRect.right, cropRect.top, imageRect.right, cropRect.bottom, shadePaint)
        canvas.drawRect(cropRect, borderPaint)

        val thirdWidth = cropRect.width() / 3f
        val thirdHeight = cropRect.height() / 3f
        canvas.drawLine(cropRect.left + thirdWidth, cropRect.top, cropRect.left + thirdWidth, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left + thirdWidth * 2f, cropRect.top, cropRect.left + thirdWidth * 2f, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdHeight, cropRect.right, cropRect.top + thirdHeight, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdHeight * 2f, cropRect.right, cropRect.top + thirdHeight * 2f, gridPaint)

        drawHandle(canvas, cropRect.left, cropRect.top)
        drawHandle(canvas, cropRect.right, cropRect.top)
        drawHandle(canvas, cropRect.left, cropRect.bottom)
        drawHandle(canvas, cropRect.right, cropRect.bottom)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragMode = findDragMode(event.x, event.y)
                if (dragMode == DragMode.NONE) return false
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val minimumSize = min(
                    minimumCropSize,
                    min(imageRect.width(), imageRect.height()) * 0.8f
                )
                when (dragMode) {
                    DragMode.MOVE -> moveCropRect(event.x - lastX, event.y - lastY)
                    DragMode.TOP_LEFT -> {
                        cropRect.left = event.x.coerceIn(imageRect.left, cropRect.right - minimumSize)
                        cropRect.top = event.y.coerceIn(imageRect.top, cropRect.bottom - minimumSize)
                    }
                    DragMode.TOP_RIGHT -> {
                        cropRect.right = event.x.coerceIn(cropRect.left + minimumSize, imageRect.right)
                        cropRect.top = event.y.coerceIn(imageRect.top, cropRect.bottom - minimumSize)
                    }
                    DragMode.BOTTOM_LEFT -> {
                        cropRect.left = event.x.coerceIn(imageRect.left, cropRect.right - minimumSize)
                        cropRect.bottom = event.y.coerceIn(cropRect.top + minimumSize, imageRect.bottom)
                    }
                    DragMode.BOTTOM_RIGHT -> {
                        cropRect.right = event.x.coerceIn(cropRect.left + minimumSize, imageRect.right)
                        cropRect.bottom = event.y.coerceIn(cropRect.top + minimumSize, imageRect.bottom)
                    }
                    DragMode.NONE -> Unit
                }
                lastX = event.x
                lastY = event.y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                dragMode = DragMode.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragMode = DragMode.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        bitmap?.recycle()
        bitmap = null
        super.onDetachedFromWindow()
    }

    private fun decodeSampledBitmap(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取所选图片" }

        var sampleSize = 1
        val longestEdge = max(bounds.outWidth, bounds.outHeight)
        while (longestEdge / sampleSize > 4096) sampleSize *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: error("无法读取所选图片")
    }

    private fun updateImageRect() {
        val source = bitmap ?: return
        if (width <= 0 || height <= 0) return

        val scale = min(width.toFloat() / source.width, height.toFloat() / source.height)
        val displayWidth = source.width * scale
        val displayHeight = source.height * scale
        val left = (width - displayWidth) / 2f
        val top = (height - displayHeight) / 2f
        imageRect.set(left, top, left + displayWidth, top + displayHeight)

        if (!cropInitialized) {
            val insetX = imageRect.width() * 0.08f
            val insetY = imageRect.height() * 0.08f
            cropRect.set(
                imageRect.left + insetX,
                imageRect.top + insetY,
                imageRect.right - insetX,
                imageRect.bottom - insetY
            )
            cropInitialized = true
        }
    }

    private fun drawHandle(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x, y, handleRadius, handlePaint)
    }

    private fun findDragMode(x: Float, y: Float): DragMode {
        fun near(targetX: Float, targetY: Float): Boolean {
            return hypot(x - targetX, y - targetY) <= handleTouchRadius
        }
        return when {
            near(cropRect.left, cropRect.top) -> DragMode.TOP_LEFT
            near(cropRect.right, cropRect.top) -> DragMode.TOP_RIGHT
            near(cropRect.left, cropRect.bottom) -> DragMode.BOTTOM_LEFT
            near(cropRect.right, cropRect.bottom) -> DragMode.BOTTOM_RIGHT
            cropRect.contains(x, y) -> DragMode.MOVE
            else -> DragMode.NONE
        }
    }

    private fun moveCropRect(deltaX: Float, deltaY: Float) {
        val safeDeltaX = deltaX.coerceIn(
            imageRect.left - cropRect.left,
            imageRect.right - cropRect.right
        )
        val safeDeltaY = deltaY.coerceIn(
            imageRect.top - cropRect.top,
            imageRect.bottom - cropRect.bottom
        )
        cropRect.offset(safeDeltaX, safeDeltaY)
    }
}
