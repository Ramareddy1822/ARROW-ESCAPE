package com.sr.arrowescape.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.sr.arrowescape.model.DifficultyTier
import com.sr.arrowescape.model.TierPerformanceStats
import kotlin.math.max
import kotlin.math.min

object UiColors {
    var BG_WHITE = Color.parseColor("#FFFFFF")
    var BG_SOFT = Color.parseColor("#F8FAFC")
    var CARD_BG = Color.parseColor("#F1F5F9")
    var BORDER_LIGHT = Color.parseColor("#E2E8F0")
    var NAVY = Color.parseColor("#0F172A")
    var NAVY_SOFT = Color.parseColor("#334155")
    var MUTED = Color.parseColor("#64748B")
    var LIGHT_BLUE = Color.parseColor("#0EA5E9")
    var LIGHT_BLUE_SOFT = Color.parseColor("#E0F2FE")
    var SUCCESS_GREEN = Color.parseColor("#10B981")
    var SUCCESS_BG = Color.parseColor("#ECFDF5")
    var ERROR_RED = Color.parseColor("#EF4444")
    var ERROR_BG = Color.parseColor("#FEF2F2")
    var AMBER = Color.parseColor("#D97706")
    var AMBER_BG = Color.parseColor("#FFFBEB")
    var PRIMARY_BTN_TEXT = Color.WHITE

    fun applyDarkMode(dark: Boolean) {
        if (dark) {
            BG_WHITE = Color.parseColor("#0B1120")
            BG_SOFT = Color.parseColor("#111827")
            CARD_BG = Color.parseColor("#1E293B")
            BORDER_LIGHT = Color.parseColor("#334155")
            NAVY = Color.parseColor("#F8FAFC")
            NAVY_SOFT = Color.parseColor("#CBD5E1")
            MUTED = Color.parseColor("#94A3B8")
            LIGHT_BLUE = Color.parseColor("#38BDF8")
            LIGHT_BLUE_SOFT = Color.parseColor("#0C4A6E")
            SUCCESS_GREEN = Color.parseColor("#34D399")
            SUCCESS_BG = Color.parseColor("#064E3B")
            ERROR_RED = Color.parseColor("#F87171")
            ERROR_BG = Color.parseColor("#450A0A")
            AMBER = Color.parseColor("#FBBF24")
            AMBER_BG = Color.parseColor("#451A03")
            PRIMARY_BTN_TEXT = Color.parseColor("#0F172A")
        } else {
            BG_WHITE = Color.parseColor("#FFFFFF")
            BG_SOFT = Color.parseColor("#F8FAFC")
            CARD_BG = Color.parseColor("#F1F5F9")
            BORDER_LIGHT = Color.parseColor("#E2E8F0")
            NAVY = Color.parseColor("#0F172A")
            NAVY_SOFT = Color.parseColor("#334155")
            MUTED = Color.parseColor("#64748B")
            LIGHT_BLUE = Color.parseColor("#0EA5E9")
            LIGHT_BLUE_SOFT = Color.parseColor("#E0F2FE")
            SUCCESS_GREEN = Color.parseColor("#10B981")
            SUCCESS_BG = Color.parseColor("#ECFDF5")
            ERROR_RED = Color.parseColor("#EF4444")
            ERROR_BG = Color.parseColor("#FEF2F2")
            AMBER = Color.parseColor("#D97706")
            AMBER_BG = Color.parseColor("#FFFBEB")
            PRIMARY_BTN_TEXT = Color.WHITE
        }
    }
}

fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

fun makeRoundedBg(
    fillColor: Int,
    radiusDp: Int,
    strokeColor: Int? = null,
    strokeWidthPx: Int = 2,
    context: Context
): GradientDrawable {
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dp(radiusDp).toFloat()
        setColor(fillColor)
        if (strokeColor != null) {
            setStroke(strokeWidthPx, strokeColor)
        }
    }
}

fun makeRippleBg(
    fillColor: Int,
    radiusDp: Int,
    strokeColor: Int? = null,
    strokeWidthPx: Int = 2,
    rippleColor: Int = Color.parseColor("#1A0F172A"),
    context: Context
): Drawable {
    val content = makeRoundedBg(fillColor, radiusDp, strokeColor, strokeWidthPx, context = context)
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, null)
}

fun attachSpringTouch(view: View) {
    view.setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(75L).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(160L)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
            }
        }
        false
    }
}

fun pulseView(view: View, scale: Float = 1.10f) {
    view.animate().cancel()
    view.scaleX = 1f
    view.scaleY = 1f
    view.animate()
        .scaleX(scale)
        .scaleY(scale)
        .setDuration(100L)
        .withEndAction {
            view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .setInterpolator(OvershootInterpolator(1.5f))
                .start()
        }
        .start()
}

fun shakeView(view: View) {
    ObjectAnimator.ofFloat(view, "translationX", 0f, -10f, 10f, -6f, 6f, -3f, 0f).apply {
        duration = 280L
        start()
    }
}

fun spinView(view: View, degrees: Float = 360f) {
    view.animate().cancel()
    view.rotation = 0f
    view.animate()
        .rotation(degrees)
        .setDuration(300L)
        .setInterpolator(OvershootInterpolator(1.1f))
        .withEndAction { view.rotation = 0f }
        .start()
}

fun makePrimaryButton(
    context: Context,
    text: String,
    fillColor: Int = UiColors.NAVY,
    textColor: Int = UiColors.PRIMARY_BTN_TEXT,
    onClick: () -> Unit
): TextView {
    return TextView(context).apply {
        this.text = text
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER
        background = makeRippleBg(
            fillColor = fillColor,
            radiusDp = 14,
            rippleColor = Color.parseColor("#2AFFFFFF"),
            context = context
        )
        elevation = context.dp(1).toFloat()
        setPadding(context.dp(18), context.dp(13), context.dp(18), context.dp(13))
        isClickable = true
        isFocusable = true
        attachSpringTouch(this)
        setOnClickListener { onClick() }
    }
}

fun makeSecondaryButton(
    context: Context,
    text: String,
    fillColor: Int = UiColors.BG_SOFT,
    textColor: Int = UiColors.NAVY,
    strokeColor: Int? = UiColors.BORDER_LIGHT,
    onClick: () -> Unit
): TextView {
    return TextView(context).apply {
        this.text = text
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER
        background = makeRippleBg(
            fillColor = fillColor,
            radiusDp = 12,
            strokeColor = strokeColor,
            strokeWidthPx = 2,
            context = context
        )
        setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
        isClickable = true
        isFocusable = true
        attachSpringTouch(this)
        setOnClickListener { onClick() }
    }
}

enum class IconType {
    LOGO_ARROW, HINT, UNDO, RESTART, SOLVE, CHECK, PAUSE, SETTINGS, BACK, CHEVRON_RIGHT, MINUS, PLUS, BADGE_TROPHY
}

class VectorIconView(
    context: Context,
    private val iconType: IconType,
    private var iconColor: Int = UiColors.NAVY,
    private val strokeDp: Float = 2f
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = iconColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = iconColor
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val arcRect = RectF()

    fun setIconColor(color: Int) {
        iconColor = color
        paint.color = color
        fillPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val s = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = s * 0.34f
        paint.strokeWidth = context.dp(1) * strokeDp

        path.reset()
        when (iconType) {
            IconType.LOGO_ARROW -> {
                // Sleek rounded arrow pointing right
                path.moveTo(cx - r * 0.9f, cy)
                path.lineTo(cx + r * 0.7f, cy)
                path.moveTo(cx + r * 0.2f, cy - r * 0.55f)
                path.lineTo(cx + r * 0.8f, cy)
                path.lineTo(cx + r * 0.2f, cy + r * 0.55f)
                canvas.drawPath(path, paint)
            }
            IconType.PAUSE -> {
                val dx = r * 0.36f
                val dy = r * 0.68f
                canvas.drawLine(cx - dx, cy - dy, cx - dx, cy + dy, paint)
                canvas.drawLine(cx + dx, cy - dy, cx + dx, cy + dy, paint)
            }
            IconType.SETTINGS -> {
                // Minimal 3-slider icon (clean & modern)
                val y1 = cy - r * 0.55f
                val y2 = cy
                val y3 = cy + r * 0.55f
                canvas.drawLine(cx - r, y1, cx + r, y1, paint)
                canvas.drawLine(cx - r, y2, cx + r, y2, paint)
                canvas.drawLine(cx - r, y3, cx + r, y3, paint)
                canvas.drawCircle(cx - r * 0.35f, y1, s * 0.08f, fillPaint)
                canvas.drawCircle(cx + r * 0.35f, y2, s * 0.08f, fillPaint)
                canvas.drawCircle(cx - r * 0.20f, y3, s * 0.08f, fillPaint)
            }
            IconType.HINT -> {
                // Clean 4-point sparkle + dot
                path.moveTo(cx, cy - r)
                path.quadTo(cx, cy, cx + r, cy)
                path.quadTo(cx, cy, cx, cy + r)
                path.quadTo(cx, cy, cx - r, cy)
                path.quadTo(cx, cy, cx, cy - r)
                canvas.drawPath(path, paint)
            }
            IconType.UNDO -> {
                // Classic curved return-left arrow
                path.moveTo(cx - r * 0.72f, cy - r * 0.15f)
                path.lineTo(cx + r * 0.22f, cy - r * 0.15f)
                arcRect.set(cx - r * 0.25f, cy - r * 0.15f, cx + r * 0.75f, cy + r * 0.72f)
                path.addArc(arcRect, -90f, 180f)
                path.lineTo(cx - r * 0.30f, cy + r * 0.72f)
                canvas.drawPath(path, paint)

                // Bold left-pointing chevron head
                path.reset()
                path.moveTo(cx - r * 0.28f, cy - r * 0.58f)
                path.lineTo(cx - r * 0.78f, cy - r * 0.15f)
                path.lineTo(cx - r * 0.28f, cy + r * 0.28f)
                canvas.drawPath(path, paint)
            }
            IconType.RESTART -> {
                // Crisp 285-degree clockwise refresh loop
                arcRect.set(cx - r * 0.80f, cy - r * 0.80f, cx + r * 0.80f, cy + r * 0.80f)
                path.addArc(arcRect, -35f, 285f)
                canvas.drawPath(path, paint)

                // Crisp clockwise arrowhead at top-right
                path.reset()
                val ax = cx + r * 0.66f
                val ay = cy - r * 0.46f
                path.moveTo(ax - r * 0.44f, ay - r * 0.04f)
                path.lineTo(ax, ay)
                path.lineTo(ax + r * 0.04f, ay - r * 0.44f)
                canvas.drawPath(path, paint)
            }
            IconType.SOLVE -> {
                // Concentric target ring + center dot
                canvas.drawCircle(cx, cy, r * 0.85f, paint)
                canvas.drawCircle(cx, cy, r * 0.30f, fillPaint)
            }
            IconType.CHECK -> {
                path.moveTo(cx - r * 0.78f, cy + r * 0.05f)
                path.lineTo(cx - r * 0.18f, cy + r * 0.62f)
                path.lineTo(cx + r * 0.82f, cy - r * 0.55f)
                canvas.drawPath(path, paint)
            }
            IconType.BACK -> {
                path.moveTo(cx + r * 0.70f, cy)
                path.lineTo(cx - r * 0.65f, cy)
                path.moveTo(cx - r * 0.10f, cy - r * 0.55f)
                path.lineTo(cx - r * 0.70f, cy)
                path.lineTo(cx - r * 0.10f, cy + r * 0.55f)
                canvas.drawPath(path, paint)
            }
            IconType.CHEVRON_RIGHT -> {
                path.moveTo(cx - r * 0.28f, cy - r * 0.58f)
                path.lineTo(cx + r * 0.34f, cy)
                path.lineTo(cx - r * 0.28f, cy + r * 0.58f)
                canvas.drawPath(path, paint)
            }
            IconType.MINUS -> {
                canvas.drawLine(cx - r * 0.70f, cy, cx + r * 0.70f, cy, paint)
            }
            IconType.PLUS -> {
                canvas.drawLine(cx - r * 0.70f, cy, cx + r * 0.70f, cy, paint)
                canvas.drawLine(cx, cy - r * 0.70f, cx, cy + r * 0.70f, paint)
            }
            IconType.BADGE_TROPHY -> {
                // Minimalist trophy cup + base
                arcRect.set(cx - r * 0.56f, cy - r * 0.72f, cx + r * 0.56f, cy + r * 0.24f)
                canvas.drawArc(arcRect, 0f, 180f, false, paint)
                canvas.drawLine(cx - r * 0.56f, cy - r * 0.24f, cx - r * 0.56f, cy - r * 0.65f, paint)
                canvas.drawLine(cx + r * 0.56f, cy - r * 0.24f, cx + r * 0.56f, cy - r * 0.65f, paint)
                canvas.drawLine(cx - r * 0.56f, cy - r * 0.65f, cx + r * 0.56f, cy - r * 0.65f, paint)
                canvas.drawLine(cx, cy + r * 0.24f, cx, cy + r * 0.66f, paint)
                canvas.drawLine(cx - r * 0.42f, cy + r * 0.66f, cx + r * 0.42f, cy + r * 0.66f, paint)
            }
        }
    }
}

fun makeCircleIconButton(
    context: Context,
    iconType: IconType,
    fillColor: Int = UiColors.BG_SOFT,
    iconColor: Int = UiColors.NAVY,
    onClick: () -> Unit
): android.widget.FrameLayout {
    val size = context.dp(38)
    return android.widget.FrameLayout(context).apply {
        background = makeRippleBg(
            fillColor = fillColor,
            radiusDp = 19,
            strokeColor = UiColors.BORDER_LIGHT,
            strokeWidthPx = 2,
            context = context
        )
        layoutParams = LinearLayout.LayoutParams(size, size)
        isClickable = true
        isFocusable = true
        attachSpringTouch(this)
        setOnClickListener { onClick() }

        addView(VectorIconView(context, iconType, iconColor, strokeDp = 2f).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        })
    }
}

fun makeDockActionItem(
    context: Context,
    iconType: IconType,
    labelText: String,
    highlight: Boolean = false,
    onClick: () -> Unit
): LinearLayout {
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = makeRippleBg(
            fillColor = if (highlight) UiColors.LIGHT_BLUE_SOFT else Color.TRANSPARENT,
            radiusDp = 12,
            context = context
        )
        setPadding(context.dp(4), context.dp(8), context.dp(4), context.dp(8))
        isClickable = true
        isFocusable = true
        attachSpringTouch(this)
        setOnClickListener { onClick() }

        addView(VectorIconView(
            context,
            iconType,
            iconColor = if (highlight) UiColors.LIGHT_BLUE else UiColors.NAVY,
            strokeDp = 1.9f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(22), context.dp(22))
        })
        addView(TextView(context).apply {
            text = labelText
            setTextColor(if (highlight) UiColors.NAVY else UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, context.dp(3), 0, 0)
        })
    }
}

fun makeModeCard(
    context: Context,
    title: String,
    subtitle: String,
    accentColor: Int,
    onClick: () -> Unit
): LinearLayout {
    return LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = makeRippleBg(
            fillColor = UiColors.BG_WHITE,
            radiusDp = 16,
            strokeColor = UiColors.BORDER_LIGHT,
            strokeWidthPx = 2,
            context = context
        )
        elevation = context.dp(1).toFloat()
        setPadding(context.dp(16), context.dp(14), context.dp(14), context.dp(14))
        isClickable = true
        isFocusable = true
        attachSpringTouch(this)
        setOnClickListener { onClick() }

        val accentBar = View(context).apply {
            background = makeRoundedBg(accentColor, 4, context = context)
            layoutParams = LinearLayout.LayoutParams(context.dp(4), context.dp(32)).apply {
                marginEnd = context.dp(14)
            }
        }
        addView(accentBar)

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(context).apply {
            text = title
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        textCol.addView(TextView(context).apply {
            text = subtitle
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, context.dp(2), 0, 0)
        })
        addView(textCol)

        addView(VectorIconView(context, IconType.CHEVRON_RIGHT, UiColors.MUTED, strokeDp = 1.9f).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(20), context.dp(20))
        })
    }
}

fun makeStyledInput(context: Context, hintText: String, initialText: String = ""): EditText {
    return EditText(context).apply {
        hint = hintText
        setText(initialText)
        setTextColor(UiColors.NAVY)
        setHintTextColor(UiColors.MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        background = makeRoundedBg(UiColors.BG_SOFT, 12, UiColors.BORDER_LIGHT, 2, context)
        setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
    }
}

fun makeStatRow(context: Context, label: String, value: String): LinearLayout {
    return LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
        background = makeRoundedBg(UiColors.BG_SOFT, 10, UiColors.BORDER_LIGHT, 1, context = context)

        val labelView = TextView(context).apply {
            text = label
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueView = TextView(context).apply {
            text = value
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        addView(labelView)
        addView(valueView)
    }
}

class SleekProgressView(context: Context) : View(context) {
    private var progressPct: Float = 0f
    private var animator: ObjectAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.BORDER_LIGHT
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.LIGHT_BLUE
        style = Paint.Style.FILL
    }
    private val rect = RectF()

    fun setProgressSmooth(targetPct: Int) {
        val clamped = targetPct.coerceIn(0, 100).toFloat()
        animator?.cancel()
        animator = ObjectAnimator.ofFloat(this, "animatedProgress", progressPct, clamped).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            start()
        }
    }

    @Suppress("unused")
    fun setAnimatedProgress(value: Float) {
        progressPct = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val w = width.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (progressPct > 0f) {
            val fillW = (w * (progressPct / 100f)).coerceAtLeast(h)
            rect.set(0f, 0f, fillW.coerceAtMost(w), h)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }
}

fun formatDuration(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format("%02d:%02d", mins, secs)
}

class ToggleSwitchView(
    context: Context,
    initialChecked: Boolean,
    private val onToggle: (Boolean) -> Unit
) : View(context) {

    private var checked: Boolean = initialChecked
    private var thumbPos: Float = if (initialChecked) 1f else 0f
    private var animator: ObjectAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val trackBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#330F172A")
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private val trackRect = RectF()

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            checked = !checked
            animateThumb(if (checked) 1f else 0f)
            onToggle(checked)
        }
    }

    private fun animateThumb(target: Float) {
        animator?.cancel()
        animator = ObjectAnimator.ofFloat(this, "thumbProgress", thumbPos, target).apply {
            duration = 170L
            interpolator = DecelerateInterpolator()
            start()
        }
    }

    @Suppress("unused")
    fun setThumbProgress(value: Float) {
        thumbPos = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val r = h / 2f
        trackRect.set(0f, 0f, w, h)
        trackPaint.color = if (thumbPos > 0.5f) UiColors.LIGHT_BLUE else Color.parseColor("#94A3B8")
        trackBorderPaint.color = if (thumbPos > 0.5f) UiColors.LIGHT_BLUE else Color.parseColor("#64748B")
        canvas.drawRoundRect(trackRect, r, r, trackPaint)
        canvas.drawRoundRect(trackRect, r, r, trackBorderPaint)

        val pad = context.dp(3).toFloat()
        val thumbRadius = (h - pad * 2f) / 2f
        val minCx = pad + thumbRadius
        val maxCx = w - pad - thumbRadius
        val cx = minCx + (maxCx - minCx) * thumbPos
        val cy = h / 2f

        canvas.drawCircle(cx, cy, thumbRadius, thumbPaint)
        canvas.drawCircle(cx, cy, thumbRadius, thumbBorderPaint)
    }
}

class TierPerformanceChartView(
    context: Context,
    private val tierStats: Map<DifficultyTier, TierPerformanceStats>
) : View(context) {

    private val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.CARD_BG
        style = Paint.Style.FILL
    }
    private val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.LIGHT_BLUE
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.NAVY_SOFT
        textSize = context.dp(11).toFloat()
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiColors.NAVY
        textSize = context.dp(11).toFloat()
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.RIGHT
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val tiers = DifficultyTier.entries
        val rowHeight = h / tiers.size.toFloat()
        val maxCompleted = max(1, tiers.maxOf { tierStats[it]?.completed ?: 0 })

        val labelWidth = w * 0.34f
        val valueWidth = w * 0.24f
        val barLeft = labelWidth + context.dp(6)
        val barRight = w - valueWidth - context.dp(6)
        val barMaxW = (barRight - barLeft).coerceAtLeast(10f)
        val barH = (rowHeight * 0.42f).coerceIn(context.dp(6).toFloat(), context.dp(14).toFloat())

        for (i in tiers.indices) {
            val tier = tiers[i]
            val st = tierStats[tier]
            val count = st?.completed ?: 0
            val avgSec = ((st?.averageTimeMillis ?: 0L) / 1000L)
            val centerY = rowHeight * (i + 0.5f)
            val textY = centerY + context.dp(4)

            canvas.drawText(tier.title, 0f, textY, labelPaint)

            val barTop = centerY - barH / 2f
            rect.set(barLeft, barTop, barRight, barTop + barH)
            canvas.drawRoundRect(rect, barH / 2f, barH / 2f, barTrackPaint)

            if (count > 0) {
                val fillW = (barMaxW * (count.toFloat() / maxCompleted.toFloat())).coerceAtLeast(barH)
                rect.set(barLeft, barTop, (barLeft + fillW).coerceAtMost(barRight), barTop + barH)
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, barFillPaint)
            }

            val summaryText = if (count > 0) "$count (${avgSec}s)" else "0"
            canvas.drawText(summaryText, w, textY, valuePaint)
        }
    }
}

class TierPromotionEmblemView(
    context: Context,
    private val accentColor: Int = UiColors.LIGHT_BLUE
) : View(context) {

    private var spinAngle = 0f
    private var pulsePhase = 0f
    private var revealScale = 0.2f

    private val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(3).toFloat()
        color = Color.WHITE
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()

    private val spinAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener {
            spinAngle = it.animatedValue as Float
            invalidate()
        }
    }

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    private val revealAnimator = ValueAnimator.ofFloat(0.2f, 1f).apply {
        duration = 550L
        interpolator = android.view.animation.OvershootInterpolator(1.9f)
        addUpdateListener {
            revealScale = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        spinAnimator.start()
        pulseAnimator.start()
        revealAnimator.start()
    }

    override fun onDetachedFromWindow() {
        spinAnimator.cancel()
        pulseAnimator.cancel()
        revealAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(cx, cy) * 0.92f
        if (maxR <= 0f) return

        // 1. Rotating sunburst rays
        canvas.save()
        canvas.rotate(spinAngle, cx, cy)
        val rayCount = 12
        rayPaint.color = accentColor
        for (i in 0 until rayCount) {
            val a1 = Math.toRadians((i * (360.0 / rayCount)))
            val a2 = Math.toRadians((i * (360.0 / rayCount)) + 12.0)
            rayPaint.alpha = if (i % 2 == 0) 42 else 20
            path.reset()
            path.moveTo(cx, cy)
            path.lineTo(cx + (kotlin.math.cos(a1) * maxR).toFloat(), cy + (kotlin.math.sin(a1) * maxR).toFloat())
            path.lineTo(cx + (kotlin.math.cos(a2) * maxR).toFloat(), cy + (kotlin.math.sin(a2) * maxR).toFloat())
            path.close()
            canvas.drawPath(path, rayPaint)
        }
        canvas.restore()

        // 2. Expanding shockwave ring
        val shockR = maxR * (0.48f + 0.48f * pulsePhase)
        ringPaint.color = accentColor
        ringPaint.strokeWidth = context.dp(3).toFloat() * (1f - pulsePhase * 0.6f)
        ringPaint.alpha = ((1f - pulsePhase) * 180f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, shockR, ringPaint)

        // 3. Orbiting celebration sparkles
        val sparkleColors = intArrayOf(UiColors.AMBER, accentColor, UiColors.SUCCESS_GREEN)
        for (i in 0 until 8) {
            val baseAngle = Math.toRadians(i * 45.0 + spinAngle * 1.4)
            val dist = maxR * (0.64f + 0.12f * kotlin.math.sin(pulsePhase * Math.PI * 2 + i).toFloat())
            val sx = cx + (kotlin.math.cos(baseAngle) * dist).toFloat()
            val sy = cy + (kotlin.math.sin(baseAngle) * dist).toFloat()
            val sr = context.dp(3).toFloat() * (0.65f + 0.55f * kotlin.math.abs(kotlin.math.cos(pulsePhase * Math.PI + i)).toFloat())
            sparklePaint.color = sparkleColors[i % sparkleColors.size]
            sparklePaint.alpha = 210
            canvas.drawCircle(sx, sy, sr, sparklePaint)
        }

        // 4. Spring-animated hexagonal crest + double chevron rank emblem
        canvas.save()
        canvas.scale(revealScale, revealScale, cx, cy)
        val crestR = maxR * 0.48f
        path.reset()
        for (i in 0 until 6) {
            val angle = Math.toRadians((i * 60.0) - 90.0)
            val px = cx + (kotlin.math.cos(angle) * crestR).toFloat()
            val py = cy + (kotlin.math.sin(angle) * crestR).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        badgeFillPaint.color = accentColor
        canvas.drawPath(path, badgeFillPaint)
        canvas.drawPath(path, badgeStrokePaint)

        // Inner upward double-chevron (Rank Up icon)
        starPaint.style = Paint.Style.STROKE
        starPaint.strokeWidth = context.dp(4).toFloat()
        starPaint.strokeCap = Paint.Cap.ROUND
        starPaint.strokeJoin = Paint.Join.ROUND
        val chevW = crestR * 0.38f
        val chevH = crestR * 0.24f
        path.reset()
        path.moveTo(cx - chevW, cy - chevH * 0.15f)
        path.lineTo(cx, cy - chevH * 1.15f)
        path.lineTo(cx + chevW, cy - chevH * 0.15f)
        path.moveTo(cx - chevW, cy + chevH * 0.75f)
        path.lineTo(cx, cy - chevH * 0.25f)
        path.lineTo(cx + chevW, cy + chevH * 0.75f)
        canvas.drawPath(path, starPaint)
        canvas.restore()
    }
}

class TierRoadmapView(
    context: Context,
    private val currentLevel: Int
) : View(context) {

    private val currentTier = DifficultyTier.forLevel(currentLevel)
    private var pulsePhase = 0f

    private val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.dp(24).toFloat()
    }
    private val roadEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#334155")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.dp(28).toFloat()
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.dp(2).toFloat()
        pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(context.dp(8).toFloat(), context.dp(8).toFloat()),
            0f
        )
    }
    private val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.dp(3).toFloat()
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(2).toFloat()
    }
    private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = context.dp(12).toFloat()
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = context.dp(13).toFloat()
    }
    private val rangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = context.dp(11).toFloat()
    }
    private val roadPath = Path()
    private val cardRect = RectF()

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1300L
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pulseAnimator.start()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val desiredH = context.dp(660)
        setMeasuredDimension(w, desiredH)
    }

    private fun tierRange(tier: DifficultyTier): String = when (tier) {
        DifficultyTier.BEGINNER -> "Levels 1–10"
        DifficultyTier.EASY -> "Levels 11–30"
        DifficultyTier.NORMAL -> "Levels 31–50"
        DifficultyTier.CHALLENGING -> "Levels 51–80"
        DifficultyTier.ADVANCED -> "Levels 81–120"
        DifficultyTier.EXPERT -> "Levels 121–200"
        DifficultyTier.MASTER -> "Levels 201–350"
        DifficultyTier.GRANDMASTER -> "Levels 351–600"
        DifficultyTier.GENIUS -> "Levels 601–1,000"
        DifficultyTier.INFINITE_MASTER -> "Levels 1,001–∞"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val tiers = DifficultyTier.entries
        val topPad = context.dp(56).toFloat()
        val bottomPad = context.dp(42).toFloat()
        val stepY = (h - topPad - bottomPad) / (tiers.size - 1).coerceAtLeast(1)

        val leftCurveX = w * 0.28f
        val rightCurveX = w * 0.72f
        val roadNodes = ArrayList<Pair<Float, Float>>(tiers.size)

        for (i in tiers.indices) {
            val y = topPad + i * stepY
            val x = if (i % 2 == 0) leftCurveX else rightCurveX
            roadNodes.add(x to y)
        }

        // Build smooth winding S-curve road through all 8 milestone nodes
        roadPath.reset()
        roadPath.moveTo(roadNodes[0].first, roadNodes[0].second)
        for (i in 0 until roadNodes.size - 1) {
            val (x1, y1) = roadNodes[i]
            val (x2, y2) = roadNodes[i + 1]
            val midY = (y1 + y2) / 2f
            roadPath.cubicTo(x1, midY, x2, midY, x2, y2)
        }

        canvas.drawPath(roadPath, roadEdgePaint)
        canvas.drawPath(roadPath, roadPaint)
        canvas.drawPath(roadPath, dashPaint)

        val pinR = context.dp(17).toFloat()
        val stemH = context.dp(24).toFloat()

        for (i in tiers.indices) {
            val tier = tiers[i]
            val (rx, ry) = roadNodes[i]
            val isCurrent = tier == currentTier
            val isReached = tier.ordinal < currentTier.ordinal
            val pinColor = when {
                isCurrent -> Color.parseColor("#F59E0B") // Vibrant Amber/Gold like reference
                isReached -> UiColors.LIGHT_BLUE
                else -> Color.parseColor("#64748B")
            }

            // Road anchor dot
            fillPaint.color = Color.WHITE
            canvas.drawCircle(rx, ry, context.dp(5).toFloat(), fillPaint)
            fillPaint.color = pinColor
            canvas.drawCircle(rx, ry, context.dp(3).toFloat(), fillPaint)

            // Pin circle above road node connected by vertical stem
            val pinCy = ry - stemH - pinR * 0.4f
            stemPaint.color = pinColor
            canvas.drawLine(rx, ry - context.dp(4), rx, pinCy + pinR, stemPaint)

            if (isCurrent) {
                val haloR = pinR * (1.15f + 0.55f * pulsePhase)
                fillPaint.color = pinColor
                fillPaint.alpha = ((1f - pulsePhase) * 120f).toInt().coerceIn(0, 255)
                canvas.drawCircle(rx, pinCy, haloR, fillPaint)
                fillPaint.alpha = 255
            }

            fillPaint.color = pinColor
            canvas.drawCircle(rx, pinCy, pinR, fillPaint)
            borderPaint.color = Color.WHITE
            canvas.drawCircle(rx, pinCy, pinR, borderPaint)

            val numLabel = String.format(java.util.Locale.US, "%02d", i + 1)
            canvas.drawText(numLabel, rx, pinCy + context.dp(4), numPaint)

            // Label card placed neatly opposite the road curve so it never overlaps the road
            val placeOnRight = (i % 2 == 0)
            val cardW = w * 0.46f
            val cardH = context.dp(42).toFloat()
            val cardLeft = if (placeOnRight) {
                (rx + pinR + context.dp(10)).coerceAtMost(w - cardW - context.dp(8))
            } else {
                (rx - pinR - context.dp(10) - cardW).coerceAtLeast(context.dp(8).toFloat())
            }
            val cardTop = pinCy - cardH / 2f
            cardRect.set(cardLeft, cardTop, cardLeft + cardW, cardTop + cardH)

            fillPaint.color = if (isCurrent) UiColors.AMBER_BG else UiColors.BG_WHITE
            canvas.drawRoundRect(cardRect, context.dp(10).toFloat(), context.dp(10).toFloat(), fillPaint)
            borderPaint.color = if (isCurrent) pinColor else UiColors.BORDER_LIGHT
            canvas.drawRoundRect(cardRect, context.dp(10).toFloat(), context.dp(10).toFloat(), borderPaint)

            titlePaint.color = if (isCurrent) pinColor else UiColors.NAVY
            val titleX = cardLeft + context.dp(10)
            canvas.drawText(tier.title.uppercase(), titleX, cardTop + context.dp(17), titlePaint)

            rangePaint.color = if (isCurrent) UiColors.NAVY else UiColors.MUTED
            val subText = if (isCurrent) "${tierRange(tier)} • NOW" else tierRange(tier)
            canvas.drawText(subText, titleX, cardTop + context.dp(33), rangePaint)
        }
    }
}

class LevelMapView(
    context: Context,
    private val startLevel: Int,
    private val endLevel: Int,
    private val currentLevel: Int,
    private val highestUnlocked: Int,
    private val onLevelSelected: (Int) -> Unit
) : View(context) {

    private val cols = 5
    private val totalCount = (endLevel - startLevel + 1).coerceAtLeast(1)
    private val rows = (totalCount + cols - 1) / cols
    private val nodeCenters = ArrayList<Triple<Int, Float, Float>>(totalCount)
    private var pulsePhase = 0f

    private val trackEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#334155")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.dp(14).toFloat()
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.dp(10).toFloat()
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.dp(2).toFloat()
        pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(context.dp(5).toFloat(), context.dp(6).toFloat()),
            0f
        )
    }
    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val nodeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(2).toFloat()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = context.dp(13).toFloat()
    }
    private val subTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = context.dp(9).toFloat()
    }
    private val trackPath = Path()
    private var downX = 0f
    private var downY = 0f

    private val pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        pulseAnimator.start()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rowH = context.dp(74)
        val desiredH = (rows * rowH + context.dp(32)).coerceAtLeast(context.dp(120))
        setMeasuredDimension(w, desiredH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        if (w <= 0f) return

        val padX = context.dp(34).toFloat()
        val usableW = (w - padX * 2f).coerceAtLeast(10f)
        val stepX = usableW / (cols - 1).coerceAtLeast(1)
        val rowH = context.dp(74).toFloat()
        val topY = context.dp(38).toFloat()

        nodeCenters.clear()
        for (idx in 0 until totalCount) {
            val lvl = startLevel + idx
            val row = idx / cols
            val colInRow = idx % cols
            // Snake order: even rows left-to-right, odd rows right-to-left
            val visualCol = if (row % 2 == 0) colInRow else (cols - 1 - colInRow)
            val cx = padX + visualCol * stepX
            val cy = topY + row * rowH
            nodeCenters.add(Triple(lvl, cx, cy))
        }

        if (nodeCenters.size >= 2) {
            trackPath.reset()
            trackPath.moveTo(nodeCenters[0].second, nodeCenters[0].third)
            for (i in 0 until nodeCenters.size - 1) {
                val (_, x1, y1) = nodeCenters[i]
                val (_, x2, y2) = nodeCenters[i + 1]
                if (kotlin.math.abs(y1 - y2) < 1f) {
                    trackPath.lineTo(x2, y2)
                } else {
                    val bulge = if ((i / cols) % 2 == 0) context.dp(24).toFloat() else -context.dp(24).toFloat()
                    trackPath.cubicTo(x1 + bulge, y1, x2 + bulge, y2, x2, y2)
                }
            }
            canvas.drawPath(trackPath, trackEdgePaint)
            canvas.drawPath(trackPath, trackPaint)
            canvas.drawPath(trackPath, dashPaint)
        }

        val nodeR = context.dp(20).toFloat()
        for ((lvl, cx, cy) in nodeCenters) {
            val isCurrent = lvl == currentLevel
            val isUnlocked = lvl <= highestUnlocked
            val isCompleted = lvl < highestUnlocked

            if (isCurrent) {
                val haloR = nodeR * (1.18f + 0.45f * pulsePhase)
                nodeFillPaint.color = UiColors.LIGHT_BLUE
                nodeFillPaint.alpha = ((1f - pulsePhase) * 120f).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, haloR, nodeFillPaint)
                nodeFillPaint.alpha = 255
            }

            nodeFillPaint.color = when {
                isCurrent -> UiColors.LIGHT_BLUE
                isCompleted -> UiColors.SUCCESS_GREEN
                isUnlocked -> UiColors.NAVY
                else -> UiColors.CARD_BG
            }
            canvas.drawCircle(cx, cy, nodeR, nodeFillPaint)

            nodeStrokePaint.color = when {
                isCurrent -> Color.WHITE
                isUnlocked -> Color.WHITE
                else -> UiColors.BORDER_LIGHT
            }
            canvas.drawCircle(cx, cy, nodeR, nodeStrokePaint)

            textPaint.color = if (isUnlocked) Color.WHITE else UiColors.MUTED
            canvas.drawText("$lvl", cx, cy + context.dp(4), textPaint)

            if (isCurrent) {
                subTagPaint.color = UiColors.LIGHT_BLUE
                canvas.drawText("NOW", cx, cy + nodeR + context.dp(12), subTagPaint)
            } else if (isCompleted) {
                // Small emerald checkmark dot at top-right of completed node
                val bx = cx + nodeR * 0.72f
                val by = cy - nodeR * 0.72f
                nodeFillPaint.color = Color.WHITE
                canvas.drawCircle(bx, by, context.dp(7).toFloat(), nodeFillPaint)
                nodeFillPaint.color = UiColors.SUCCESS_GREEN
                canvas.drawCircle(bx, by, context.dp(5).toFloat(), nodeFillPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (kotlin.math.hypot(event.x - downX, event.y - downY) <= context.dp(18)) {
                    val hitRadius = context.dp(26).toFloat()
                    for ((lvl, cx, cy) in nodeCenters) {
                        if (lvl <= highestUnlocked && kotlin.math.hypot(event.x - cx, event.y - cy) <= hitRadius) {
                            onLevelSelected(lvl)
                            return true
                        }
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
