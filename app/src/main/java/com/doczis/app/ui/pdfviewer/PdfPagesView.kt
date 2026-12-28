package com.doczis.app.ui.pdfviewer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.max
import kotlin.math.min

/**
 * Continuous, "stitched" PDF surface.
 *
 * All pages are laid out one after another in a single virtual document, so the
 * user scrolls and zooms across page boundaries exactly like a single long page,
 * yet only the pages currently visible are requested/kept in memory. This gives
 * the continuous zoom/pan behaviour of the old single-bitmap viewer without the
 * memory blow-up that made large PDFs fail to open.
 */
class PdfPagesView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface PageProvider {
        val pageCount: Int

        /** height / width for the page (used to lay out the virtual document). */
        fun aspectOf(index: Int): Float

        /** A ready, undraw bitmaps for the page, or null if not rendered yet. */
        fun cachedBitmap(index: Int): Bitmap?

        /** Kick off async rendering; the view calls [onPageBitmapReady] when done. */
        fun requestBitmap(index: Int, widthPx: Int)

        /** First visible page index changed. */
        fun onVisiblePageChanged(index: Int)
    }

    private var provider: PageProvider? = null

    private val pageGap = 12f * resources.displayMetrics.density
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val placeholderPaint = Paint().apply { color = Color.WHITE }

    private val viewMatrix = Matrix()
    private val savedMatrix = Matrix()
    private val values = FloatArray(9)
    private val dst = RectF()

    private var minScale = 1f
    private var maxScale = 6f

    private var docWidth = 0f
    private var totalHeight = 0f
    private var pageTops = FloatArray(0)
    private var pageHeights = FloatArray(0)

    private val pendingRequests = HashSet<Int>()
    private var lastReportedPage = -1

    var paddingTop = 0f
        set(value) { field = value; clampMatrix(); invalidate() }
    var paddingBottom = 0f
        set(value) { field = value; clampMatrix(); invalidate() }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var activePointerId = -1
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false
    private var isFlinging = false

    private val scroller = OverScroller(context)
    private var zoomAnimator: ValueAnimator? = null

    fun setProvider(p: PageProvider) {
        provider = p
        pendingRequests.clear()
        lastReportedPage = -1
        rebuildLayout()
        resetToTop()
    }

    fun onPageBitmapReady(@Suppress("UNUSED_PARAMETER") index: Int) {
        if (index >= 0) pendingRequests.remove(index)
        invalidate()
    }

    private fun rebuildLayout() {
        val p = provider ?: return
        val w = width.toFloat()
        if (w <= 0f) return
        docWidth = w
        val count = p.pageCount
        pageTops = FloatArray(count)
        pageHeights = FloatArray(count)
        var y = 0f
        for (i in 0 until count) {
            pageTops[i] = y
            val h = (w * p.aspectOf(i)).coerceAtLeast(1f)
            pageHeights[i] = h
            y += h + pageGap
        }
        totalHeight = (y - pageGap).coerceAtLeast(0f)
        pendingRequests.clear()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildLayout()
        resetToTop()
    }

    private fun resetToTop() {
        viewMatrix.reset()
        viewMatrix.postTranslate(0f, paddingTop)
        clampMatrix()
        invalidate()
    }

    /** Scroll so the given page top is aligned to the top of the viewport. */
    fun scrollToPage(index: Int) {
        if (index !in pageTops.indices) return
        viewMatrix.getValues(values)
        val s = values[Matrix.MSCALE_X]
        values[Matrix.MTRANS_Y] = paddingTop - pageTops[index] * s
        viewMatrix.setValues(values)
        clampMatrix()
        invalidate()
    }

    private fun currentScale(): Float {
        viewMatrix.getValues(values)
        return values[Matrix.MSCALE_X]
    }

    private fun clampMatrix() {
        if (docWidth <= 0f) return
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        viewMatrix.getValues(values)
        val s = values[Matrix.MSCALE_X]
        val contentW = docWidth * s
        val contentH = totalHeight * s

        var x = values[Matrix.MTRANS_X]
        var y = values[Matrix.MTRANS_Y]

        x = if (contentW <= viewW) (viewW - contentW) / 2f else x.coerceIn(viewW - contentW, 0f)
        y = if (contentH + paddingTop + paddingBottom <= viewH) {
            paddingTop
        } else {
            y.coerceIn(viewH - contentH - paddingBottom, paddingTop)
        }

        values[Matrix.MTRANS_X] = x
        values[Matrix.MTRANS_Y] = y
        viewMatrix.setValues(values)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(BACKGROUND)
        val p = provider ?: return
        if (docWidth <= 0f || p.pageCount == 0) return

        viewMatrix.getValues(values)
        val s = values[Matrix.MSCALE_X]
        val ty = values[Matrix.MTRANS_Y]
        val topDoc = (0f - ty) / s
        val bottomDoc = (height.toFloat() - ty) / s

        canvas.save()
        canvas.concat(viewMatrix)

        var firstVisible = -1
        for (i in 0 until p.pageCount) {
            val pTop = pageTops[i]
            val pBottom = pTop + pageHeights[i]
            if (pBottom < topDoc - pageGap) continue
            if (pTop > bottomDoc + pageGap) break
            if (firstVisible == -1) firstVisible = i

            val bmp = p.cachedBitmap(i)
            dst.set(0f, pTop, docWidth, pBottom)
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, dst, paint)
            } else {
                canvas.drawRect(dst, placeholderPaint)
                if (pendingRequests.add(i)) {
                    p.requestBitmap(i, docWidth.toInt())
                }
            }
        }
        canvas.restore()

        if (firstVisible != -1 && firstVisible != lastReportedPage) {
            lastReportedPage = firstVisible
            p.onVisiblePageChanged(firstVisible)
        }
    }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }

        override fun onScale(d: ScaleGestureDetector): Boolean {
            val s = currentScale()
            val target = (s * d.scaleFactor).coerceIn(minScale, maxScale)
            if (target != s) {
                val ratio = target / s
                viewMatrix.postScale(ratio, ratio, d.focusX, d.focusY)
                clampMatrix()
                invalidate()
            }
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            performClick()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val target = if (currentScale() < 2f) 3f else minScale
            animateScale(target, e.x, e.y)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val viewW = width.toFloat()
            val viewH = height.toFloat()
            viewMatrix.getValues(values)
            val s = values[Matrix.MSCALE_X]
            val contentW = docWidth * s
            val contentH = totalHeight * s

            val minX = min(0f, viewW - contentW)
            val maxX = max(0f, (viewW - contentW) / 2f)
            val fitsY = contentH + paddingTop + paddingBottom <= viewH
            val minY = if (fitsY) paddingTop else viewH - contentH - paddingBottom
            val maxY = if (fitsY) paddingTop else paddingTop

            scroller.fling(
                values[Matrix.MTRANS_X].toInt(), values[Matrix.MTRANS_Y].toInt(),
                velocityX.toInt(), velocityY.toInt(),
                minX.toInt(), maxX.toInt(),
                minY.toInt(), maxY.toInt(),
                0, 0
            )
            isFlinging = true
            postOnAnimation(flingRunnable)
            return true
        }
    })

    private val flingRunnable = object : Runnable {
        override fun run() {
            if (scroller.computeScrollOffset()) {
                viewMatrix.getValues(values)
                values[Matrix.MTRANS_X] = scroller.currX.toFloat()
                values[Matrix.MTRANS_Y] = scroller.currY.toFloat()
                viewMatrix.setValues(values)
                invalidate()
                postOnAnimation(this)
            } else {
                isFlinging = false
            }
        }
    }

    private fun animateScale(targetScale: Float, focusX: Float, focusY: Float) {
        zoomAnimator?.cancel()
        val startScale = currentScale()
        val startMatrix = Matrix(viewMatrix)
        zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener { anim ->
                val t = anim.animatedFraction
                val curScale = startScale + (targetScale - startScale) * t
                val ratio = curScale / startScale
                viewMatrix.set(startMatrix)
                viewMatrix.postScale(ratio, ratio, focusX, focusY)
                clampMatrix()
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = false
                isFlinging = false
                scroller.forceFinished(true)
                savedMatrix.set(viewMatrix)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = event.findPointerIndex(activePointerId)
                if (pointerIndex == -1) return true
                val x = event.getX(pointerIndex)
                val y = event.getY(pointerIndex)
                val dx = x - lastTouchX
                val dy = y - lastTouchY
                if (!isDragging && (dx * dx + dy * dy) > touchSlop * touchSlop) {
                    isDragging = true
                }
                if (isDragging && !scaleDetector.isInProgress) {
                    viewMatrix.postTranslate(dx, dy)
                    clampMatrix()
                    invalidate()
                }
                lastTouchX = x
                lastTouchY = y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointerId = -1
                isDragging = false
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val pointerIndex = event.actionIndex
                if (event.getPointerId(pointerIndex) == activePointerId) {
                    val newIndex = if (pointerIndex == 0) 1 else 0
                    activePointerId = event.getPointerId(newIndex)
                    lastTouchX = event.getX(newIndex)
                    lastTouchY = event.getY(newIndex)
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        zoomAnimator?.cancel()
        scroller.forceFinished(true)
    }

    private companion object {
        const val BACKGROUND = 0xFFEDEDED.toInt()
    }
}
