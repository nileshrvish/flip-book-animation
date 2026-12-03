package com.flipbookstudio.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** A 1080x1920 drawing page shown fitted to the view, with an onion-skin of the previous page. */
class DrawingView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Tool { PEN, ERASER }

    var tool = Tool.PEN
    var color = Color.BLACK
    /** Stroke width in frame pixels (the frame is 1080 wide). */
    var strokeWidth = 12f
    var onionSkin: Bitmap? = null
        set(value) { field = value; invalidate() }
    var onionEnabled = true
        set(value) { field = value; invalidate() }

    /** Called after each finished stroke, undo or clear. */
    var onChanged: (() -> Unit)? = null

    var bitmap: Bitmap = Project.blankFrame()
        private set
    private var canvas = Canvas(bitmap)
    var dirty = false

    private val undoStack = ArrayDeque<Bitmap>()
    private val maxUndo = 6

    private val path = Path()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val onionPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 70 }
    private val borderPaint = Paint().apply {
        style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x33000000
    }

    private val toView = Matrix()
    private val toFrame = Matrix()
    private val pageRect = RectF()
    private var lastX = 0f
    private var lastY = 0f
    private var drawing = false

    fun setFrame(b: Bitmap) {
        bitmap = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true)
        canvas = Canvas(bitmap)
        undoStack.clear()
        dirty = false
        invalidate()
    }

    fun canUndo() = undoStack.isNotEmpty()

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        bitmap = prev
        canvas = Canvas(bitmap)
        dirty = true
        invalidate()
        onChanged?.invoke()
    }

    fun clearPage() {
        pushUndo()
        bitmap.eraseColor(PAPER_COLOR)
        dirty = true
        invalidate()
        onChanged?.invoke()
    }

    private fun pushUndo() {
        undoStack.addLast(bitmap.copy(Bitmap.Config.ARGB_8888, true))
        while (undoStack.size > maxUndo) undoStack.removeFirst().recycle()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = minOf(w.toFloat() / FRAME_W, h.toFloat() / FRAME_H)
        val dx = (w - FRAME_W * scale) / 2f
        val dy = (h - FRAME_H * scale) / 2f
        toView.setScale(scale, scale)
        toView.postTranslate(dx, dy)
        toView.invert(toFrame)
        pageRect.set(dx, dy, dx + FRAME_W * scale, dy + FRAME_H * scale)
    }

    private fun configurePaint() {
        strokePaint.color = if (tool == Tool.ERASER) PAPER_COLOR else color
        strokePaint.strokeWidth = if (tool == Tool.ERASER) strokeWidth * 3 else strokeWidth
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF2B2B33.toInt())
        c.save()
        c.concat(toView)
        c.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
        if (drawing) {
            configurePaint()
            c.drawPath(path, strokePaint)
        }
        if (onionEnabled) onionSkin?.let { c.drawBitmap(it, null, RectF(0f, 0f, FRAME_W.toFloat(), FRAME_H.toFloat()), onionPaint) }
        c.restore()
        c.drawRect(pageRect, borderPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pts = floatArrayOf(e.x, e.y)
        toFrame.mapPoints(pts)
        val x = pts[0]; val y = pts[1]
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                path.reset(); path.moveTo(x, y)
                // a dot for a single tap
                path.lineTo(x + 0.1f, y + 0.1f)
                lastX = x; lastY = y
                drawing = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!drawing) return true
                for (i in 0 until e.historySize) {
                    val hp = floatArrayOf(e.getHistoricalX(i), e.getHistoricalY(i))
                    toFrame.mapPoints(hp)
                    quadTo(hp[0], hp[1])
                }
                quadTo(x, y)
            }
            MotionEvent.ACTION_UP -> {
                if (!drawing) return true
                path.lineTo(x, y)
                pushUndo()
                configurePaint()
                canvas.drawPath(path, strokePaint)
                path.reset()
                drawing = false
                dirty = true
                onChanged?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> {
                path.reset(); drawing = false
            }
        }
        invalidate()
        return true
    }

    private fun quadTo(x: Float, y: Float) {
        path.quadTo(lastX, lastY, (x + lastX) / 2f, (y + lastY) / 2f)
        lastX = x; lastY = y
    }
}
