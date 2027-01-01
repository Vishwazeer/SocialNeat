package app.socialneat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import android.widget.TextView

/** One area of Instagram to cover, with what to say on it. */
data class Block(val rect: Rect, @param:DrawableRes val icon: Int, val title: String, val subtitle: String?, val hint: String?)

private fun Context.dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

// Same tokens as Theme.kt, as Android colour ints for the View-based overlays.
private val CANVAS = Color.rgb(14, 14, 16)
private val SURFACE2 = Color.rgb(31, 31, 35)
private val HAIRLINE = Color.rgb(42, 42, 47)
private val INK = Color.rgb(244, 244, 245)
private val INK_MUTED = Color.rgb(161, 161, 170)
private val LICHEN = Color.rgb(156, 196, 169)
private val EMBER = Color.rgb(229, 130, 110)

/** Outfit is one variable font file; without an explicit weight Android draws it at its thinnest. */
private fun Context.outfit(weight: Int): Typeface {
    val sized = Paint().apply {
        typeface = ResourcesCompat.getFont(this@outfit, R.font.outfit) ?: Typeface.DEFAULT
        fontVariationSettings = "'wght' $weight"
    }
    return sized.typeface
}

private fun Context.mono(): Typeface = ResourcesCompat.getFont(this, R.font.geist_mono_bold) ?: Typeface.MONOSPACE

/**
 * Draws accessibility overlays over Instagram: opaque panels that hide (and swallow taps on)
 * the switched-off sections, plus a small countdown pill.
 */
class Overlays(private val context: Context, private val onHomeSwipe: () -> Unit) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var pill: PillView? = null
    private var pillAdded = false

    private fun baseParams(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // By default overlays are kept clear of the status and navigation bars, which shifted every
        // panel down by the status bar's height. Place them at the exact screen coordinates instead.
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private fun paramsFor(r: Rect) = baseParams(touchable = true).apply {
        x = r.left; y = r.top; width = r.width(); height = r.height()
    }

    private fun text(s: String, sp: Float, color: Int, weight: Int = 400) = TextView(context).apply {
        text = s
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = context.outfit(weight)
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.15f)
    }

    private fun icon(@DrawableRes res: Int, sizeDp: Float, tint: Int) = ImageView(context).apply {
        setImageDrawable(ContextCompat.getDrawable(context, res)?.mutate()?.apply { setTint(tint) })
        layoutParams = LinearLayout.LayoutParams(context.dp(sizeDp).toInt(), context.dp(sizeDp).toInt())
    }

    private fun makePanel(block: Block): View {
        val compact = block.rect.height() < context.dp(200f)
        return LinearLayout(context).apply {
            setBackgroundColor(CANVAS)
            gravity = Gravity.CENTER
            isClickable = true // swallow taps so the hidden part can't be used
            if (compact) {
                orientation = LinearLayout.HORIZONTAL
                addView(icon(block.icon, 18f, INK_MUTED))
                addView(text("   ${block.title}", 15f, INK_MUTED, 500))
                return@apply
            }
            orientation = LinearLayout.VERTICAL
            val pad = context.dp(32f).toInt()
            setPadding(pad, pad, pad, pad)
            // Icon in a soft tile, like the toggle rows on the purpose screen.
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = context.dp(18f); setColor(SURFACE2) }
                addView(icon(block.icon, 28f, LICHEN))
            }, LinearLayout.LayoutParams(context.dp(64f).toInt(), context.dp(64f).toInt()))
            addView(text(block.title, 22f, INK, 600).apply { setPadding(0, context.dp(20f).toInt(), 0, 0) })
            block.subtitle?.let { addView(text(it, 15f, INK_MUTED).apply { setPadding(0, context.dp(6f).toInt(), 0, 0) }) }
            block.hint?.let {
                addView(text(it, 13f, INK_MUTED, 500).apply {
                    val h = context.dp(16f).toInt(); val v = context.dp(10f).toInt()
                    setPadding(h, v, h, v)
                    background = GradientDrawable().apply {
                        cornerRadius = context.dp(14f)
                        setColor(Color.rgb(23, 23, 26))
                        setStroke(context.dp(1f).toInt(), HAIRLINE)
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = context.dp(24f).toInt() })
            }
        }
    }

    /**
     * Overlay windows stay added, at their size and already drawn, for the whole session. Hiding one only makes it
     * fully transparent and lets touches through, so showing it again needs no new surface and no redraw.
     */
    private class Pane(val view: View, var rect: Rect, var shown: Boolean)

    private fun paneParams(rect: Rect, shown: Boolean) = paramsFor(rect).apply {
        if (!shown) {
            alpha = 0f
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
    }

    private fun addPane(view: View, rect: Rect, shown: Boolean): Pane? {
        if (runCatching { wm.addView(view, paneParams(rect, shown)) }.isFailure) return null
        return Pane(view, Rect(rect), shown)
    }

    /** Move a pane to [rect] and show it, or hide it where it is when [rect] is null. */
    private fun place(pane: Pane, rect: Rect?) {
        if (if (rect == null) !pane.shown else pane.shown && pane.rect == rect) return
        if (rect != null) pane.rect = Rect(rect)
        pane.shown = rect != null
        runCatching { wm.updateViewLayout(pane.view, paneParams(pane.rect, pane.shown)) }
    }

    private fun placeAll(panes: MutableList<Pane>, rects: List<Rect>, make: () -> View) {
        panes.forEachIndexed { i, p -> place(p, rects.getOrNull(i)) }
        for (i in panes.size until rects.size) panes += addPane(make(), rects[i], shown = true) ?: return
    }

    private val panels = mutableMapOf<Block, Pane>()

    private fun key(b: Block) = b.copy(rect = Rect())

    /** Build panels ahead of time, hidden, so showing them later is instant. */
    fun prewarm(blocks: List<Block>) {
        for (b in blocks) {
            val k = key(b)
            if (k !in panels) addPane(makePanel(b), b.rect, shown = false)?.let { panels[k] = it }
        }
    }

    /** Show exactly these blocks. */
    fun show(blocks: List<Block>) {
        val wanted = blocks.associateBy(::key)
        // New covers go up before old ones come down, so nothing shows through in between.
        for ((k, b) in wanted) {
            val pane = panels[k]
            if (pane != null) place(pane, b.rect) else addPane(makePanel(b), b.rect, shown = true)?.let { panels[k] = it }
        }
        for ((k, pane) in panels) if (k !in wanted) place(pane, null)
    }

    // ---- tab locks: invisible tap-catchers over switched-off tabs, so Instagram never opens them ----

    private val locks = mutableListOf<Pane>()

    fun showTabLocks(rects: List<Rect>) = placeAll(locks, rects) { TabLockView(context) }

    // ---- skirt: plain cover around Instagram's floating tab bar, leaving only the tab buttons open ----

    private val skirts = mutableListOf<Pane>()

    fun showSkirt(rects: List<Rect>) = placeAll(skirts, rects, ::makeSkirt)

    /**
     * The strip along the bottom edge is also where the swipe to the home screen starts. When Android takes that
     * touch over for its own gesture, the strip gets a cancel: the earliest sign that Instagram is being left.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun makeSkirt() = View(context).apply {
        setBackgroundColor(CANVAS)
        isClickable = true
        var fromBottomEdge = false
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    fromBottomEdge = v.width >= resources.displayMetrics.widthPixels && e.y > v.height - context.dp(48f)
                MotionEvent.ACTION_CANCEL -> if (fromBottomEdge) onHomeSwipe()
            }
            false
        }
    }

    /**
     * Build the tab bar's covers and locks ahead of time, hidden. Makes one per call, so the purpose screen
     * stays responsive; returns whether there is more to do.
     */
    fun prewarmTabBar(skirtRects: List<Rect>, lockRects: List<Rect>): Boolean {
        val (panes, view, rect) = when {
            skirts.size < skirtRects.size -> Triple(skirts, makeSkirt(), skirtRects[skirts.size])
            locks.size < lockRects.size -> Triple(locks, TabLockView(context), lockRects[locks.size])
            else -> return false
        }
        panes += addPane(view, rect, shown = false) ?: return false
        return true
    }

    // ---- reel guard: catches swipes over a single opened reel so you can't scroll on to the next ----

    private var guard: Pane? = null

    fun showReelGuard(rect: Rect?, onTap: () -> Unit) {
        val g = guard
        if (g != null) return place(g, rect)
        if (rect != null) guard = addPane(ReelGuardView(context).also { it.onTap = onTap }, rect, shown = true)
    }

    private fun removeAllPanels() {
        (panels.values + locks + skirts + listOfNotNull(guard)).forEach { runCatching { wm.removeView(it.view) } }
        panels.clear(); locks.clear(); skirts.clear()
        guard = null
    }

    fun showPill(@DrawableRes icon: Int, time: String, progress: Float, urgent: Boolean) {
        val p = pill ?: PillView(context).also { pill = it }
        p.update(icon, time, progress, urgent)
        if (!pillAdded) {
            val params = baseParams(touchable = false).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                width = WindowManager.LayoutParams.WRAP_CONTENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                y = statusBarHeight() + context.dp(6f).toInt()
            }
            pillAdded = runCatching { wm.addView(p, params) }.isSuccess
        }
    }

    fun hidePill() {
        if (pillAdded) pill?.let { runCatching { wm.removeView(it) } }
        pillAdded = false
    }

    fun clearBlocks() {
        show(emptyList())
        showTabLocks(emptyList())
        showSkirt(emptyList())
        showReelGuard(null) {}
    }

    /** Session over: make everything vanish at once, then remove the windows. */
    fun clearAll() {
        clearBlocks()
        removeAllPanels()
        hidePill()
    }

    private fun statusBarHeight(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else context.dp(24f).toInt()
    }
}

/** Countdown pill: a ring that empties as time runs out, the purpose's icon inside, and the time left. */
private class PillView(context: Context) : View(context) {
    private val d = context.resources.displayMetrics.density
    private var iconRes = 0
    private var iconDrawable: android.graphics.drawable.Drawable? = null
    private var time = ""
    private var progress = 0f
    private var urgent = false

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * d; color = HAIRLINE }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.2f * d; color = HAIRLINE }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.2f * d; strokeCap = Paint.Cap.ROUND }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13.5f * d; typeface = context.mono() }

    fun update(@DrawableRes icon: Int, time: String, progress: Float, urgent: Boolean) {
        if (icon != iconRes) {
            iconRes = icon
            iconDrawable = ContextCompat.getDrawable(context, icon)?.mutate()
        }
        val resize = time.length != this.time.length
        this.time = time; this.progress = progress; this.urgent = urgent
        if (resize) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (6 + 26 + 8) * d + timePaint.measureText(time) + 14 * d
        setMeasuredDimension(w.toInt(), (38 * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val accent = if (urgent) EMBER else LICHEN
        bg.color = Color.argb(240, 23, 23, 26)
        val box = RectF(0.5f * d, 0.5f * d, width - 0.5f * d, h - 0.5f * d)
        canvas.drawRoundRect(box, h / 2, h / 2, bg)
        canvas.drawRoundRect(box, h / 2, h / 2, edge)
        val cx = (6 + 13) * d
        val cy = h / 2
        val r = 11f * d
        canvas.drawCircle(cx, cy, r, track)
        ring.color = accent
        canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -90f, 360f * (1f - progress), false, ring)
        iconDrawable?.let {
            val half = (6.5f * d).toInt()
            it.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
            it.setTint(accent)
            it.draw(canvas)
        }
        timePaint.color = if (urgent) EMBER else INK
        canvas.drawText(time, (6 + 26 + 8) * d, cy - (timePaint.descent() + timePaint.ascent()) / 2, timePaint)
    }
}

/** Sits over a switched-off tab icon: swallows the tap with a small shake, and shows a lock badge. */
private class TabLockView(context: Context) : View(context) {
    private val d = context.resources.displayMetrics.density
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(31, 31, 35) }
    private val badgeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * d; color = HAIRLINE }
    private val lock = ContextCompat.getDrawable(context, R.drawable.ic_lock)?.mutate()?.apply { setTint(LICHEN) }

    init {
        isClickable = true
        setOnClickListener {
            performHapticFeedback(android.view.HapticFeedbackConstants.REJECT)
            animate().translationX(10f * d).setDuration(50).withEndAction {
                animate().translationX(-8f * d).setDuration(70).withEndAction {
                    animate().translationX(0f).setDuration(60).start()
                }.start()
            }.start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f + 14f * d
        val cy = height / 2f - 13f * d
        val r = 9.5f * d
        canvas.drawCircle(cx, cy, r, badge)
        canvas.drawCircle(cx, cy, r, badgeEdge)
        lock?.let {
            val half = (5.5f * d).toInt()
            it.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
            it.draw(canvas)
        }
    }
}

/**
 * Transparent layer over a single reel. A tap is passed on (play/pause); any swipe is swallowed,
 * with a short "One reel at a time" note so it's clear why nothing moved.
 */
private class ReelGuardView(context: Context) : View(context) {
    var onTap: () -> Unit = {}
    private val d = context.resources.displayMetrics.density
    private val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var noteAlpha = 0f

    private val chip = Paint(Paint.ANTI_ALIAS_FLAG)
    private val chipText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14f * d; textAlign = Paint.Align.CENTER; typeface = context.outfit(500)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; moved = false }
            android.view.MotionEvent.ACTION_MOVE ->
                if (!moved && (kotlin.math.abs(e.x - downX) > slop || kotlin.math.abs(e.y - downY) > slop)) {
                    moved = true
                    flashNote()
                }
            android.view.MotionEvent.ACTION_UP -> if (!moved) onTap()
        }
        return true
    }

    private fun flashNote() {
        performHapticFeedback(android.view.HapticFeedbackConstants.REJECT)
        android.animation.ValueAnimator.ofFloat(1f, 1f, 0f).apply {
            duration = 1400
            addUpdateListener { noteAlpha = it.animatedValue as Float; invalidate() }
        }.start()
    }

    override fun onDraw(canvas: Canvas) {
        if (noteAlpha <= 0f) return
        val text = "One reel at a time"
        val w = chipText.measureText(text) + 36 * d
        val h = 40 * d
        val cx = width / 2f
        val cy = height * 0.5f
        chip.color = Color.argb((230 * noteAlpha).toInt(), 23, 23, 26)
        canvas.drawRoundRect(RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), h / 2, h / 2, chip)
        chipText.color = Color.argb((255 * noteAlpha).toInt(), 244, 244, 245)
        canvas.drawText(text, cx, cy - (chipText.descent() + chipText.ascent()) / 2, chipText)
    }
}
