package com.infinitestudio.chronoapplock.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * Custom 3x3 dot pattern lock view supporting both setup and verification modes.
 */
class PatternLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface OnPatternListener {
        fun onPatternStart()
        fun onPatternComplete(pattern: String)
    }

    var onPatternListener: OnPatternListener? = null

    private var accentColor: Int = 0xFF00D09C.toInt()
    private var dotIdleColor: Int = 0x88FFFFFF.toInt()
    private var isErrorState: Boolean = false

    private val selectedNodes = mutableListOf<Int>()
    private val nodeCentersX = FloatArray(9)
    private val nodeCentersY = FloatArray(9)
    private var cellSize = 0f
    private var hitRadius = 0f

    private var currentTouchX = -1f
    private var currentTouchY = -1f
    private var isDrawing = false

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 10f
    }

    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val linePath = Path()

    fun setAccentColor(color: Int) {
        accentColor = color
        invalidate()
    }

    fun setErrorState() {
        isErrorState = true
        invalidate()
        postDelayed({
            clearPattern()
        }, 550L)
    }

    fun clearPattern() {
        isErrorState = false
        isDrawing = false
        selectedNodes.clear()
        currentTouchX = -1f
        currentTouchY = -1f
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val size = if (width > 0 && height > 0) minOf(width, height) else maxOf(width, height, 600)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val size = minOf(w, h).toFloat()
        cellSize = size / 3f
        hitRadius = cellSize * 0.30f
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val idx = row * 3 + col
                nodeCentersX[idx] = col * cellSize + cellSize / 2f
                nodeCentersY[idx] = row * cellSize + cellSize / 2f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val activeColor = if (isErrorState) 0xFFEF4444.toInt() else accentColor

        if (selectedNodes.isNotEmpty()) {
            linePath.reset()
            val first = selectedNodes.first()
            linePath.moveTo(nodeCentersX[first], nodeCentersY[first])
            for (i in 1 until selectedNodes.size) {
                val idx = selectedNodes[i]
                linePath.lineTo(nodeCentersX[idx], nodeCentersY[idx])
            }
            if (isDrawing && currentTouchX >= 0f && currentTouchY >= 0f) {
                linePath.lineTo(currentTouchX, currentTouchY)
            }
            linePaint.color = (activeColor and 0x00FFFFFF) or 0xAA000000.toInt()
            canvas.drawPath(linePath, linePaint)
        }

        val baseDotRadius = (cellSize * 0.085f).coerceAtLeast(10f)
        val selectedRingRadius = (cellSize * 0.22f).coerceAtLeast(26f)

        for (i in 0 until 9) {
            val cx = nodeCentersX[i]
            val cy = nodeCentersY[i]
            val isSelected = selectedNodes.contains(i)
            if (isSelected) {
                outerRingPaint.color = activeColor
                canvas.drawCircle(cx, cy, selectedRingRadius, outerRingPaint)
                dotPaint.color = activeColor
                canvas.drawCircle(cx, cy, baseDotRadius * 1.25f, dotPaint)
            } else {
                dotPaint.color = dotIdleColor
                canvas.drawCircle(cx, cy, baseDotRadius, dotPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                isErrorState = false
                selectedNodes.clear()
                isDrawing = true
                currentTouchX = event.x
                currentTouchY = event.y
                checkNodeHit(event.x, event.y)
                onPatternListener?.onPatternStart()
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentTouchX = event.x
                currentTouchY = event.y
                checkNodeHit(event.x, event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDrawing = false
                currentTouchX = -1f
                currentTouchY = -1f
                invalidate()
                if (selectedNodes.isNotEmpty()) {
                    val result = selectedNodes.joinToString("-")
                    onPatternListener?.onPatternComplete(result)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun checkNodeHit(x: Float, y: Float) {
        for (i in 0 until 9) {
            if (!selectedNodes.contains(i)) {
                val dist = hypot((x - nodeCentersX[i]).toDouble(), (y - nodeCentersY[i]).toDouble())
                if (dist <= hitRadius) {
                    // Add intermediate skipped node if jumping straight across center.
                    if (selectedNodes.isNotEmpty()) {
                        val prev = selectedNodes.last()
                        val midRow = (prev / 3 + i / 3)
                        val midCol = (prev % 3 + i % 3)
                        if (midRow % 2 == 0 && midCol % 2 == 0) {
                            val mid = (midRow / 2) * 3 + (midCol / 2)
                            if (mid != prev && mid != i && !selectedNodes.contains(mid)) {
                                selectedNodes.add(mid)
                            }
                        }
                    }
                    selectedNodes.add(i)
                }
            }
        }
    }
}
