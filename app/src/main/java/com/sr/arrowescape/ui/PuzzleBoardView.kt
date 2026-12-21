package com.sr.arrowescape.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.sr.arrowescape.model.ArrowPiece
import com.sr.arrowescape.model.BoardTheme
import com.sr.arrowescape.model.Direction
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class PuzzleBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onArrowTapped: ((ArrowPiece) -> Unit)? = null
    var onZoomChanged: ((Float) -> Unit)? = null

    private var gridRows: Int = 5
    private var gridCols: Int = 5
    private var rowDotCounts: List<Int>? = null
    private var activeArrows: List<ArrowPiece> = emptyList()

    private var hintedArrowId: Int? = null
    private var solutionPreviewArrowId: Int? = null
    private var blockedArrowId: Int? = null
    private var blockingTargetId: Int? = null

    private var escapingArrow: ArrowPiece? = null
    private var escapeProgress: Float = 0f
    private var shakeProgress: Float = 0f
    private var hintPulsePhase: Float = 0f

    var isInputLocked: Boolean = false
        private set

    private var escapeAnimator: ValueAnimator? = null
    private var shakeAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null
    private var rippleAnimator: ValueAnimator? = null
    private var popInAnimator: ValueAnimator? = null
    private var confettiAnimator: ValueAnimator? = null
    private var zoomAnimator: ValueAnimator? = null
    private var entryAnimator: ValueAnimator? = null
    private var entryProgress: Float = 1f

    private data class ConfettiParticle(
        val startX: Float,
        val startY: Float,
        val vx: Float,
        val vy: Float,
        val size: Float,
        val color: Int
    )
    private var confettiParticles: List<ConfettiParticle> = emptyList()
    private var confettiProgress: Float = 0f

    private var tapRow: Int = -1
    private var tapCol: Int = -1
    private var tapRippleProgress: Float = 0f
    private var popInArrowId: Int? = null
    private var popInScale: Float = 1f

    // Base geometry cache (unzoomed)
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardWidthPx = 0f
    private var boardHeightPx = 0f
    private var cellSizePx = 0f
    private var dotPoints: FloatArray = FloatArray(0)

    // Zoom & Pan state
    private var zoomScale: Float = 1f
    private var panX: Float = 0f
    private var panY: Float = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var isDragging = false
    private var wasPinching = false

    private val doubleTapDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isInputLocked) return false
                if (zoomScale > 1.15f) {
                    resetZoom()
                } else {
                    val target = min(computeMaxZoom(), 2.5f)
                    animateZoomTo(target, e.x, e.y)
                }
                return true
            }
        }
    )

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val maxZoom = computeMaxZoom()
                val oldScale = zoomScale
                val newScale = (oldScale * detector.scaleFactor).coerceIn(1f, maxZoom)
                if (newScale != oldScale) {
                    val focusX = detector.focusX
                    val focusY = detector.focusY
                    val ratio = newScale / oldScale
                    panX = focusX - (focusX - panX) * ratio
                    panY = focusY - (focusY - panY) * ratio
                    zoomScale = newScale
                    clampPan()
                    onZoomChanged?.invoke(zoomScale)
                    invalidate()
                }
                return true
            }
        }
    )

    // Reusable Paints
    private val boardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val boardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arrowHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val arrowGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0EA5E9")
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
    }
    private val confettiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val floatingTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textSize = 36f
        setShadowLayer(4f, 0f, 2f, Color.argb(60, 15, 23, 42))
    }

    private data class FloatingPopup(
        val text: String,
        val screenX: Float,
        val screenY: Float,
        val color: Int,
        var progress: Float = 0f
    )
    private val floatingPopups = ArrayList<FloatingPopup>()

    fun showFloatingText(row: Int, col: Int, text: String, color: Int) {
        val sx = panX + cellCenterX(col) * zoomScale
        val sy = panY + cellCenterY(row) * zoomScale
        val popup = FloatingPopup(text, sx, sy, color)
        floatingPopups.add(popup)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 680L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                popup.progress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    floatingPopups.remove(popup)
                    invalidate()
                }
            })
            start()
        }
    }

    private val reusableRect = RectF()
    private val reusablePath = Path()

    private var colorDefaultArrow = Color.parseColor("#0F172A")
    private val colorLightBlue = Color.parseColor("#0EA5E9")
    private val colorSolutionBlue = Color.parseColor("#0284C7")
    private val colorBlockedRed = Color.parseColor("#EF4444")
    private val colorBlockerAmber = Color.parseColor("#F59E0B")

    fun setBoardTheme(theme: BoardTheme) {
        when (theme) {
            BoardTheme.CLASSIC_LIGHT -> {
                boardBgPaint.color = Color.WHITE
                boardBorderPaint.color = Color.parseColor("#E2E8F0")
                dotPaint.color = Color.parseColor("#CBD5E1")
                colorDefaultArrow = Color.parseColor("#0F172A")
            }
            BoardTheme.MIDNIGHT_NAVY -> {
                boardBgPaint.color = Color.parseColor("#0F172A")
                boardBorderPaint.color = Color.parseColor("#334155")
                dotPaint.color = Color.parseColor("#334155")
                colorDefaultArrow = Color.parseColor("#F8FAFC")
            }
            BoardTheme.SKY_BLUEPRINT -> {
                boardBgPaint.color = Color.parseColor("#F0F9FF")
                boardBorderPaint.color = Color.parseColor("#BAE6FD")
                dotPaint.color = Color.parseColor("#7DD3FC")
                colorDefaultArrow = Color.parseColor("#0369A1")
            }
        }
        invalidate()
    }

    fun triggerCelebrationBurst() {
        confettiAnimator?.cancel()
        val cx = width / 2f
        val cy = height / 2f
        val palette = intArrayOf(
            Color.parseColor("#0EA5E9"),
            Color.parseColor("#38BDF8"),
            Color.parseColor("#10B981"),
            Color.parseColor("#F59E0B"),
            colorDefaultArrow
        )
        val rng = Random(System.nanoTime())
        confettiParticles = List(36) { i ->
            val angle = rng.nextDouble() * Math.PI * 2.0
            val speed = (180f + rng.nextFloat() * 340f)
            ConfettiParticle(
                startX = cx,
                startY = cy,
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed - 140f).toFloat(),
                size = 6f + rng.nextFloat() * 8f,
                color = palette[i % palette.size]
            )
        }
        confettiProgress = 0f
        confettiAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 950L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                confettiProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    confettiParticles = emptyList()
                    invalidate()
                }
            })
            start()
        }
    }

    fun setPuzzleState(
        gridRows: Int,
        gridCols: Int,
        arrows: List<ArrowPiece>,
        rowDotCounts: List<Int>? = null
    ) {
        cancelAnimations()
        this.gridRows = gridRows.coerceAtLeast(2)
        this.gridCols = gridCols.coerceAtLeast(2)
        this.rowDotCounts = rowDotCounts
        this.activeArrows = arrows
        this.hintedArrowId = null
        this.solutionPreviewArrowId = null
        this.blockedArrowId = null
        this.blockingTargetId = null
        this.escapingArrow = null
        this.escapeProgress = 0f
        this.isInputLocked = false
        resetZoomInternal()
        recomputeGeometry()
        startEntryAnimation()
        invalidate()
    }

    private fun startEntryAnimation() {
        entryAnimator?.cancel()
        entryProgress = 0f
        entryAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                entryProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun updateArrows(arrows: List<ArrowPiece>) {
        this.activeArrows = arrows
        invalidate()
    }

    fun zoomIn() {
        val maxZoom = computeMaxZoom()
        animateZoomTo((zoomScale * 1.5f).coerceAtMost(maxZoom), width / 2f, height / 2f)
    }

    fun zoomOut() {
        animateZoomTo((zoomScale / 1.5f).coerceAtLeast(1f), width / 2f, height / 2f)
    }

    fun resetZoom() {
        animateZoomTo(1f, width / 2f, height / 2f)
    }

    fun getZoomScale(): Float = zoomScale

    private fun computeMaxZoom(): Float = maxOf(4f, maxOf(gridRows, gridCols) / 5f)

    private fun animateZoomTo(targetScale: Float, focusX: Float, focusY: Float) {
        zoomAnimator?.cancel()
        val startScale = zoomScale
        val startPanX = panX
        val startPanY = panY
        val ratio = targetScale / startScale
        val rawEndPanX = if (targetScale <= 1.01f) 0f else focusX - (focusX - startPanX) * ratio
        val rawEndPanY = if (targetScale <= 1.01f) 0f else focusY - (focusY - startPanY) * ratio
        val (endPanX, endPanY) = if (targetScale <= 1.01f) {
            0f to 0f
        } else {
            computeClampedPan(rawEndPanX, rawEndPanY, targetScale)
        }

        zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                zoomScale = startScale + (targetScale - startScale) * t
                panX = startPanX + (endPanX - startPanX) * t
                panY = startPanY + (endPanY - startPanY) * t
                clampPan()
                onZoomChanged?.invoke(zoomScale)
                invalidate()
            }
            start()
        }
    }

    private fun resetZoomInternal() {
        zoomScale = 1f
        panX = 0f
        panY = 0f
    }

    private fun computeClampedPan(rawX: Float, rawY: Float, scale: Float): Pair<Float, Float> {
        if (scale <= 1.01f || boardWidthPx <= 0f || boardHeightPx <= 0f) {
            return 0f to 0f
        }
        val bLeft = boardLeft * scale
        val bRight = (boardLeft + boardWidthPx) * scale
        val bTop = boardTop * scale
        val bBottom = (boardTop + boardHeightPx) * scale
        val scaledBoardW = bRight - bLeft
        val scaledBoardH = bBottom - bTop

        val clampedX = if (scaledBoardW <= width) {
            (width - scaledBoardW) / 2f - bLeft
        } else {
            val minX = width - bRight
            val maxX = -bLeft
            rawX.coerceIn(minX, maxX)
        }
        val clampedY = if (scaledBoardH <= height) {
            (height - scaledBoardH) / 2f - bTop
        } else {
            val minY = height - bBottom
            val maxY = -bTop
            rawY.coerceIn(minY, maxY)
        }
        return clampedX to clampedY
    }

    private fun clampPan() {
        val (cx, cy) = computeClampedPan(panX, panY, zoomScale)
        panX = cx
        panY = cy
    }

    fun panToCellIfZoomed(row: Int, col: Int) {
        if (zoomScale <= 1.05f) return
        val targetX = width / 2f - cellCenterX(col) * zoomScale
        val targetY = height / 2f - cellCenterY(row) * zoomScale
        val (cx, cy) = computeClampedPan(targetX, targetY, zoomScale)
        panX = cx
        panY = cy
        invalidate()
    }

    fun highlightHint(arrowId: Int?) {
        this.hintedArrowId = arrowId
        this.solutionPreviewArrowId = null
        startOrStopPulse(arrowId != null)
        if (arrowId != null) {
            activeArrows.firstOrNull { it.id == arrowId }?.let {
                panToCellIfZoomed(it.head.row, it.head.col)
            }
        }
        invalidate()
    }

    fun highlightSolutionStep(arrowId: Int?) {
        this.solutionPreviewArrowId = arrowId
        this.hintedArrowId = null
        startOrStopPulse(arrowId != null)
        if (arrowId != null) {
            activeArrows.firstOrNull { it.id == arrowId }?.let {
                panToCellIfZoomed(it.head.row, it.head.col)
            }
        }
        invalidate()
    }

    fun clearHighlights() {
        hintedArrowId = null
        solutionPreviewArrowId = null
        blockedArrowId = null
        blockingTargetId = null
        startOrStopPulse(false)
        invalidate()
    }

    fun animateEscape(arrow: ArrowPiece, onComplete: () -> Unit) {
        escapeAnimator?.cancel()
        shakeAnimator?.cancel()
        popInAnimator?.cancel()
        isInputLocked = true
        escapingArrow = arrow
        escapeProgress = 0f
        hintedArrowId = null
        solutionPreviewArrowId = null
        blockedArrowId = null
        blockingTargetId = null
        startOrStopPulse(false)

        escapeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            interpolator = AccelerateInterpolator(1.35f)
            addUpdateListener { anim ->
                escapeProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    escapingArrow = null
                    escapeProgress = 0f
                    isInputLocked = false
                    onComplete()
                    invalidate()
                }
            })
            start()
        }
    }

    fun animateBlocked(arrow: ArrowPiece, blocker: ArrowPiece?) {
        if (isInputLocked) return
        shakeAnimator?.cancel()
        blockedArrowId = arrow.id
        blockingTargetId = blocker?.id
        shakeProgress = 0f

        shakeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 340L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                shakeProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    blockedArrowId = null
                    blockingTargetId = null
                    shakeProgress = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    fun animateUndoRestore(arrowId: Int) {
        popInAnimator?.cancel()
        popInArrowId = arrowId
        popInScale = 0.4f
        popInAnimator = ValueAnimator.ofFloat(0.4f, 1f).apply {
            duration = 260L
            interpolator = OvershootInterpolator(1.8f)
            addUpdateListener { anim ->
                popInScale = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    popInArrowId = null
                    popInScale = 1f
                    invalidate()
                }
            })
            start()
        }
    }

    private fun triggerTapRipple(row: Int, col: Int) {
        rippleAnimator?.cancel()
        tapRow = row
        tapCol = col
        tapRippleProgress = 0f
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                tapRippleProgress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    tapRow = -1
                    tapCol = -1
                    tapRippleProgress = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    private fun startOrStopPulse(active: Boolean) {
        if (!active) {
            pulseAnimator?.cancel()
            pulseAnimator = null
            hintPulsePhase = 0f
            return
        }
        if (pulseAnimator?.isRunning == true) return
        pulseAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                hintPulsePhase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun cancelAnimations() {
        escapeAnimator?.cancel()
        shakeAnimator?.cancel()
        pulseAnimator?.cancel()
        rippleAnimator?.cancel()
        popInAnimator?.cancel()
        confettiAnimator?.cancel()
        zoomAnimator?.cancel()
        entryAnimator?.cancel()
        escapeAnimator = null
        shakeAnimator = null
        pulseAnimator = null
        rippleAnimator = null
        popInAnimator = null
        confettiAnimator = null
        zoomAnimator = null
        entryAnimator = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAnimations()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeGeometry()
        clampPan()
    }

    private fun recomputeGeometry() {
        val availW = (width - paddingLeft - paddingRight).toFloat().coerceAtLeast(1f)
        val availH = (height - paddingTop - paddingBottom).toFloat().coerceAtLeast(1f)
        val margin = min(availW, availH) * 0.025f
        val usableW = availW - margin * 2f
        val usableH = availH - margin * 2f

        cellSizePx = min(usableW / gridCols.toFloat(), usableH / gridRows.toFloat())
        boardWidthPx = cellSizePx * gridCols
        boardHeightPx = cellSizePx * gridRows
        boardLeft = paddingLeft + (availW - boardWidthPx) / 2f
        boardTop = paddingTop + (availH - boardHeightPx) / 2f

        // Precompute dot coordinates for active cells only
        val counts = rowDotCounts
        val totalDots = if (counts != null) {
            counts.sumOf { it.coerceIn(1, gridCols) }
        } else {
            gridRows * gridCols
        }
        dotPoints = FloatArray(totalDots * 2)
        var idx = 0
        for (r in 0 until gridRows) {
            val cy = cellCenterY(r)
            val count = counts?.getOrNull(r)?.coerceIn(1, gridCols) ?: gridCols
            val startCol = (gridCols - count) / 2
            for (c in startCol until (startCol + count)) {
                dotPoints[idx++] = cellCenterX(c)
                dotPoints[idx++] = cy
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (boardWidthPx <= 0f || boardHeightPx <= 0f) return

        canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(zoomScale, zoomScale)

        val cornerRadius = (cellSizePx * 0.24f).coerceIn(8f, 28f)
        reusableRect.set(boardLeft, boardTop, boardLeft + boardWidthPx, boardTop + boardHeightPx)
        canvas.drawRoundRect(reusableRect, cornerRadius, cornerRadius, boardBgPaint)
        boardBorderPaint.strokeWidth = (3f / zoomScale).coerceAtLeast(0.8f)
        canvas.drawRoundRect(reusableRect, cornerRadius, cornerRadius, boardBorderPaint)

        // Draw minimalist grid dots instead of boxes
        val dotSize = (cellSizePx * 0.10f).coerceIn(0.4f, 7f)
        dotPaint.strokeWidth = dotSize
        if (dotPoints.isNotEmpty()) {
            canvas.drawPoints(dotPoints, dotPaint)
        }

        val visLeft = (0f - panX) / zoomScale - cellSizePx
        val visTop = (0f - panY) / zoomScale - cellSizePx
        val visRight = (width - panX) / zoomScale + cellSizePx
        val visBottom = (height - panY) / zoomScale + cellSizePx

        for (arrow in activeArrows) {
            if (escapingArrow?.id == arrow.id) continue
            if (zoomScale > 1.05f &&
                arrow.id != hintedArrowId &&
                arrow.id != solutionPreviewArrowId &&
                arrow.id != blockedArrowId &&
                arrow.id != blockingTargetId
            ) {
                var inView = false
                for (c in arrow.cells) {
                    val cx = cellCenterX(c.col)
                    val cy = cellCenterY(c.row)
                    if (cx in visLeft..visRight && cy in visTop..visBottom) {
                        inView = true
                        break
                    }
                }
                if (!inView) continue
            }
            if (popInArrowId == arrow.id) {
                canvas.save()
                val px = cellCenterX(arrow.head.col)
                val py = cellCenterY(arrow.head.row)
                canvas.scale(popInScale, popInScale, px, py)
                drawArrow(canvas, arrow)
                canvas.restore()
            } else {
                drawArrow(canvas, arrow)
            }
        }

        if (tapRow in 0 until gridRows && tapCol in 0 until gridCols) {
            val rx = cellCenterX(tapCol)
            val ry = cellCenterY(tapRow)
            val radius = cellSizePx * (0.18f + 0.34f * tapRippleProgress)
            ripplePaint.strokeWidth = (3.5f / zoomScale).coerceAtLeast(1f)
            ripplePaint.alpha = ((1f - tapRippleProgress) * 140f).toInt().coerceIn(0, 255)
            canvas.drawCircle(rx, ry, radius, ripplePaint)
        }

        val escaping = escapingArrow
        if (escaping != null) {
            drawEscapingArrowOnTrack(canvas, escaping, escapeProgress)
        }

        canvas.restore()

        if (confettiParticles.isNotEmpty()) {
            val t = confettiProgress
            val gravity = 480f
            val alpha = ((1f - t) * 255f).toInt().coerceIn(0, 255)
            for (p in confettiParticles) {
                val px = p.startX + p.vx * t
                val py = p.startY + p.vy * t + 0.5f * gravity * t * t
                confettiPaint.color = p.color
                confettiPaint.alpha = alpha
                canvas.drawCircle(px, py, p.size * (1f - t * 0.3f), confettiPaint)
            }
        }

        if (floatingPopups.isNotEmpty()) {
            for (popup in floatingPopups) {
                val p = popup.progress
                val alpha = ((1f - p * p) * 255f).toInt().coerceIn(0, 255)
                floatingTextPaint.color = popup.color
                floatingTextPaint.alpha = alpha
                floatingTextPaint.textSize = (32f + 10f * (1f - p))
                canvas.drawText(popup.text, popup.screenX, popup.screenY - p * 84f, floatingTextPaint)
            }
        }
    }

    private fun cellCenterX(col: Int): Float = boardLeft + (col + 0.5f) * cellSizePx
    private fun cellCenterY(row: Int): Float = boardTop + (row + 0.5f) * cellSizePx

    private fun drawArrow(canvas: Canvas, arrow: ArrowPiece) {
        var shakeDx = 0f
        var shakeDy = 0f
        if (blockedArrowId == arrow.id) {
            val amp = cellSizePx * 0.11f * (1f - shakeProgress)
            val wave = sin(shakeProgress * Math.PI * 6.0).toFloat()
            if (arrow.direction == Direction.LEFT || arrow.direction == Direction.RIGHT) {
                shakeDx = wave * amp
            } else {
                shakeDy = wave * amp
            }
        }

        val isHint = hintedArrowId == arrow.id
        val isSolution = solutionPreviewArrowId == arrow.id
        val isBlocked = blockedArrowId == arrow.id
        val isBlocker = blockingTargetId == arrow.id

        val mainColor = when {
            isBlocked -> colorBlockedRed
            isBlocker -> colorBlockerAmber
            isSolution -> colorSolutionBlue
            isHint -> colorLightBlue
            else -> colorDefaultArrow
        }

        val strokeW = computeArrowStrokeWidth()

        if (isBlocked && blockingTargetId != null) {
            val blocker = activeArrows.firstOrNull { it.id == blockingTargetId }
            val hitCell = blocker?.cells
                ?.filter { cell ->
                    if (arrow.direction.dr != 0) {
                        cell.col == arrow.head.col && (cell.row - arrow.head.row) * arrow.direction.dr > 0
                    } else {
                        cell.row == arrow.head.row && (cell.col - arrow.head.col) * arrow.direction.dc > 0
                    }
                }
                ?.minByOrNull { cell ->
                    kotlin.math.abs(cell.row - arrow.head.row) + kotlin.math.abs(cell.col - arrow.head.col)
                }
            if (hitCell != null) {
                guidePaint.color = colorBlockedRed
                guidePaint.alpha = ((1f - shakeProgress * 0.4f) * 180f).toInt().coerceIn(0, 255)
                guidePaint.strokeWidth = (strokeW * 0.6f).coerceAtLeast(1.8f)
                canvas.drawLine(
                    cellCenterX(arrow.head.col),
                    cellCenterY(arrow.head.row),
                    cellCenterX(hitCell.col),
                    cellCenterY(hitCell.row),
                    guidePaint
                )
            }
        }

        if (isHint || isSolution) {
            // Subtle dashed exit trajectory guide
            val hx = cellCenterX(arrow.head.col)
            val hy = cellCenterY(arrow.head.row)
            val endX = if (arrow.direction.dc > 0) boardLeft + boardWidthPx else if (arrow.direction.dc < 0) boardLeft else hx
            val endY = if (arrow.direction.dr > 0) boardTop + boardHeightPx else if (arrow.direction.dr < 0) boardTop else hy
            guidePaint.color = mainColor
            guidePaint.alpha = 110
            guidePaint.strokeWidth = (strokeW * 0.55f).coerceAtLeast(1.5f)
            canvas.drawLine(hx, hy, endX, endY, guidePaint)
        }

        if (isHint || isSolution || isBlocker) {
            val pulseScale = 1f + 0.18f * (0.5f + 0.5f * sin(hintPulsePhase.toDouble()).toFloat())
            arrowGlowPaint.color = mainColor
            arrowGlowPaint.alpha = 65
            arrowGlowPaint.strokeWidth = strokeW * 1.9f * pulseScale
            drawArrowStem(canvas, arrow, shakeDx, shakeDy, arrowGlowPaint)
        }

        val entryAlpha = (entryProgress * 255f).toInt().coerceIn(0, 255)
        arrowBodyPaint.color = mainColor
        arrowBodyPaint.alpha = entryAlpha
        arrowBodyPaint.strokeWidth = strokeW

        arrowHeadPaint.color = mainColor
        arrowHeadPaint.alpha = entryAlpha

        drawArrowStem(canvas, arrow, shakeDx, shakeDy, arrowBodyPaint)

        val headCenterX = cellCenterX(arrow.head.col) + shakeDx
        val headCenterY = cellCenterY(arrow.head.row) + shakeDy
        drawArrowHead(canvas, headCenterX, headCenterY, arrow.direction, arrowHeadPaint)
    }

    private fun drawEscapingArrowOnTrack(canvas: Canvas, arrow: ArrowPiece, progress: Float) {
        val track = ArrayList<PointF>(arrow.cells.size + 2)
        if (arrow.cells.size == 1) {
            val hx = cellCenterX(arrow.head.col)
            val hy = cellCenterY(arrow.head.row)
            val tailOffset = cellSizePx * 0.20f
            track.add(
                PointF(
                    hx - arrow.direction.dc * tailOffset,
                    hy - arrow.direction.dr * tailOffset
                )
            )
            track.add(PointF(hx, hy))
        } else {
            for (cell in arrow.cells) {
                track.add(PointF(cellCenterX(cell.col), cellCenterY(cell.row)))
            }
        }

        var bodyLength = 0f
        for (i in 0 until track.size - 1) {
            bodyLength += hypot(track[i + 1].x - track[i].x, track[i + 1].y - track[i].y)
        }

        val maxBoardDim = maxOf(boardWidthPx, boardHeightPx)
        val exitDist = maxBoardDim + bodyLength + cellSizePx * 2f
        val headPt = track.last()
        track.add(
            PointF(
                headPt.x + arrow.direction.dc * exitDist,
                headPt.y + arrow.direction.dr * exitDist
            )
        )

        val travel = progress * (maxBoardDim + bodyLength * 0.5f + cellSizePx)
        val sTail = travel
        val sHead = travel + bodyLength

        val alpha = ((1f - progress * 0.85f) * 255f).toInt().coerceIn(0, 255)
        val strokeW = computeArrowStrokeWidth()

        arrowBodyPaint.color = colorLightBlue
        arrowBodyPaint.alpha = alpha
        arrowBodyPaint.strokeWidth = strokeW

        arrowHeadPaint.color = colorLightBlue
        arrowHeadPaint.alpha = alpha

        val subPoints = extractSubPolyline(track, sTail, sHead)
        if (subPoints.size >= 2) {
            reusablePath.reset()
            reusablePath.moveTo(subPoints[0].x, subPoints[0].y)
            for (i in 1 until subPoints.size) {
                reusablePath.lineTo(subPoints[i].x, subPoints[i].y)
            }
            canvas.drawPath(reusablePath, arrowBodyPaint)
        }

        val currentHead = subPoints.lastOrNull() ?: headPt
        drawArrowHead(canvas, currentHead.x, currentHead.y, arrow.direction, arrowHeadPaint)

        val tailPt = subPoints.firstOrNull()
        if (tailPt != null && progress > 0.05f) {
            for (k in 1..3) {
                val lag = k * cellSizePx * 0.22f
                val tx = tailPt.x - arrow.direction.dc * lag
                val ty = tailPt.y - arrow.direction.dr * lag
                trailPaint.alpha = (alpha * (0.45f - k * 0.11f)).toInt().coerceIn(0, 255)
                val dotR = (strokeW * (0.55f - k * 0.10f)).coerceAtLeast(1.5f)
                canvas.drawCircle(tx, ty, dotR, trailPaint)
            }
        }
    }

    private fun extractSubPolyline(
        track: List<PointF>,
        sStart: Float,
        sEnd: Float
    ): List<PointF> {
        val result = ArrayList<PointF>()
        var accumulated = 0f

        for (i in 0 until track.size - 1) {
            val a = track[i]
            val b = track[i + 1]
            val segLen = hypot(b.x - a.x, b.y - a.y)
            if (segLen <= 0.0001f) continue

            val segStart = accumulated
            val segEnd = accumulated + segLen

            if (segEnd >= sStart && segStart <= sEnd) {
                if (sStart >= segStart && sStart <= segEnd) {
                    val t = (sStart - segStart) / segLen
                    result.add(PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
                } else if (result.isEmpty()) {
                    result.add(PointF(a.x, a.y))
                }

                if (sEnd <= segEnd) {
                    val t = (sEnd - segStart) / segLen
                    result.add(PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
                    break
                } else {
                    result.add(PointF(b.x, b.y))
                }
            }
            accumulated = segEnd
        }
        return result
    }

    private fun drawArrowStem(
        canvas: Canvas,
        arrow: ArrowPiece,
        dx: Float,
        dy: Float,
        paint: Paint
    ) {
        reusablePath.reset()
        if (arrow.cells.size == 1) {
            val cx = cellCenterX(arrow.head.col) + dx
            val cy = cellCenterY(arrow.head.row) + dy
            val tailLen = cellSizePx * 0.20f
            reusablePath.moveTo(
                cx - arrow.direction.dc * tailLen,
                cy - arrow.direction.dr * tailLen
            )
            reusablePath.lineTo(cx, cy)
        } else {
            val first = arrow.cells.first()
            reusablePath.moveTo(
                cellCenterX(first.col) + dx,
                cellCenterY(first.row) + dy
            )
            for (i in 1 until arrow.cells.size) {
                val cell = arrow.cells[i]
                reusablePath.lineTo(
                    cellCenterX(cell.col) + dx,
                    cellCenterY(cell.row) + dy
                )
            }
        }
        canvas.drawPath(reusablePath, paint)
    }

    private fun computeArrowStrokeWidth(): Float =
        (cellSizePx * 0.085f).coerceIn(0.55f, 7.5f)

    private fun drawArrowHead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        dir: Direction,
        paint: Paint
    ) {
        val tipOffset = (cellSizePx * 0.21f).coerceIn(1.0f, 18f)
        val backOffset = (cellSizePx * 0.05f).coerceIn(0.25f, 5f)
        val halfWidth = (cellSizePx * 0.125f).coerceIn(0.6f, 11f)
        paint.strokeWidth = (cellSizePx * 0.02f).coerceIn(0.2f, 1.8f)

        val tipX = cx + dir.dc * tipOffset
        val tipY = cy + dir.dr * tipOffset
        val baseX = cx - dir.dc * backOffset
        val baseY = cy - dir.dr * backOffset

        val perpX = -dir.dr.toFloat()
        val perpY = dir.dc.toFloat()

        reusablePath.reset()
        reusablePath.moveTo(tipX, tipY)
        reusablePath.lineTo(baseX + perpX * halfWidth, baseY + perpY * halfWidth)
        reusablePath.lineTo(baseX - perpX * halfWidth, baseY - perpY * halfWidth)
        reusablePath.close()
        canvas.drawPath(reusablePath, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (doubleTapDetector.onTouchEvent(event)) {
            return true
        }
        scaleDetector.onTouchEvent(event)
        if (scaleDetector.isInProgress) {
            wasPinching = true
            isDragging = true
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = false
                wasPinching = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (wasPinching) return true
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                if (!isDragging && hypot(event.x - downX, event.y - downY) > touchSlop) {
                    isDragging = true
                }
                if (isDragging && zoomScale > 1.01f) {
                    panX += dx
                    panY += dy
                    clampPan()
                    invalidate()
                }
                lastTouchX = event.x
                lastTouchY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging && !wasPinching && !isInputLocked && boardWidthPx > 0f) {
                    val hit = findTappedArrow(event.x, event.y)
                    if (hit != null) {
                        triggerTapRipple(hit.second.row, hit.second.col)
                        onArrowTapped?.invoke(hit.first)
                    }
                }
                isDragging = false
                wasPinching = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                wasPinching = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun findTappedArrow(screenX: Float, screenY: Float): Pair<ArrowPiece, com.sr.arrowescape.model.GridCell>? {
        val boardX = (screenX - panX) / zoomScale
        val boardY = (screenY - panY) / zoomScale
        val col = ((boardX - boardLeft) / cellSizePx).toInt()
        val row = ((boardY - boardTop) / cellSizePx).toInt()

        if (row in 0 until gridRows && col in 0 until gridCols) {
            val exact = activeArrows.firstOrNull { arrow ->
                arrow.cells.any { it.row == row && it.col == col }
            }
            if (exact != null) {
                return exact to com.sr.arrowescape.model.GridCell(row, col)
            }
        }

        // Nearest-cell fallback for high-density or zoomed-out boards
        val maxDist = cellSizePx * 0.68f
        var bestArrow: ArrowPiece? = null
        var bestCell: com.sr.arrowescape.model.GridCell? = null
        var bestDist = maxDist
        for (arrow in activeArrows) {
            for (cell in arrow.cells) {
                val d = hypot(boardX - cellCenterX(cell.col), boardY - cellCenterY(cell.row))
                if (d < bestDist) {
                    bestDist = d
                    bestArrow = arrow
                    bestCell = cell
                }
            }
        }
        return if (bestArrow != null && bestCell != null) bestArrow to bestCell else null
    }
}
