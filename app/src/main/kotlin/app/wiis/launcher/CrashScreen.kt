@file:SuppressLint("SetTextI18n") // Wii-S isn't translated; its other text lives in Compose.

package app.wiis.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.system.exitProcess

/**
 * Shown on the top screen after a crash: what went wrong, and ways to send it. Plain Android views
 * with no theme, fonts or app state, so it can't fail the way the launcher did.
 */
object CrashScreen {
    private const val BACKGROUND = 0xFF17151F.toInt()
    private const val TEXT = 0xFFF4F2FA.toInt()
    private const val MUTED = 0xFFB9B6C6.toInt()
    private const val BUTTON = 0xFF34323F.toInt()
    private const val CARD = 0xFF211F2B.toInt()
    private const val MAIN = 0xFFF4F2FA.toInt()
    private const val MAIN_TEXT = 0xFF23212D.toInt()
    private const val FOCUS = 0xFF3FD39A.toInt()
    private const val BOTTOM_BACKGROUND = 0xFF15141C.toInt()
    private const val BOTTOM_MUTED = 0xFFA9A5B9.toInt()

    /** Narrower than this (dp), the report goes under the buttons in one scrolling column. */
    private const val ONE_COLUMN_BELOW = 600
    private const val CARD_WIDTH = 400
    private const val CARD_SHARE = 0.45f
    /** The report card's height in one column. */
    private const val STACKED_CARD_HEIGHT = 320
    /** How far one press of Up or Down scrolls the report. */
    private const val SCROLL_STEP = 60

    /** Ends this process once the new start is asked for; a test stands in for it. */
    internal var endProcess: () -> Unit = { exitProcess(0) }

    fun show(activity: Activity, report: String) {
        val metrics = activity.resources.displayMetrics
        val dp = metrics.density
        fun px(v: Int) = (v * dp).toInt()
        fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, metrics).toInt()
        val width = activity.resources.configuration.screenWidthDp
        val stacked = width < ONE_COLUMN_BELOW

        fun words(value: String, size: Float, colour: Int, weight: Int = 400, lines: Float = 0f) = TextView(activity).apply {
            text = value
            setTextColor(colour)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            typeface = Typeface.create(Typeface.DEFAULT, weight, false)
            if (lines > 0f) lineHeight = sp(size * lines)
        }
        fun column(build: LinearLayout.() -> Unit) = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            build()
        }
        fun rounded(colour: Int, radius: Int) = GradientDrawable().apply { cornerRadius = px(radius).toFloat(); setColor(colour) }

        /** A pill [height] dp tall (its text may make it taller), in a touch area of at least 44 dp. */
        fun button(label: String, height: Int, size: Float, main: Boolean = false, onClick: () -> Unit) = Button(activity).apply {
            val inset = px(maxOf(0, 44 - height) / 2)
            id = View.generateViewId()
            text = label
            isAllCaps = false
            setTextColor(if (main) MAIN_TEXT else TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            minHeight = px(maxOf(height, 44))
            minimumHeight = minHeight
            minWidth = 0
            minimumWidth = 0
            background = InsetDrawable(rounded(if (main) MAIN else BUTTON, height), 0, inset, 0, inset)
            setPadding(px(8), inset + px(2), px(8), inset + px(2))
            stateListAnimator = null
            isFocusable = true
            val ring = Ring(dp, inset, height / 2)
            foreground = ring
            setOnFocusChangeListener { _, focused -> ring.on = focused }
            setOnClickListener { onClick() }
            // The controller's A button presses the highlighted button, as everywhere else in Wii-S.
            setOnKeyListener { v, code, event ->
                if (code != KeyEvent.KEYCODE_BUTTON_A) return@setOnKeyListener false
                if (event.action == KeyEvent.ACTION_UP) v.performClick()
                true
            }
        }

        val start = button("Start Wii-S", 56, 16f, main = true) { restart(activity) }
        val topOnly = button("Start with the top screen only", 48, 16f) { CrashLog.pauseBottomScreen(activity); restart(activity) }
        val share = button("Share", 40, 14f) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Wii-S crash report")
                .putExtra(Intent.EXTRA_TEXT, report)
            runCatching { activity.startActivity(Intent.createChooser(send, "Send the report")) }
                .onFailure { toast(activity, "No app here can share text. Try Copy or Save instead.") }
        }
        val copy = button("Copy", 40, 14f) {
            activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Wii-S crash report", report))
            toast(activity, "Copied")
        }
        val save = button("Save", 40, 14f) {
            runCatching { CrashLog.saveToDownloads(activity, report) }
                .onSuccess { toast(activity, "Saved to Downloads as \"$it\"") }
                .onFailure { toast(activity, "Couldn't save: ${it.message}") }
        }

        // The report scrolls under the controller: Up and Down move it, and past its end Down goes on to Share.
        val trace = words(report, 12f, MUTED, lines = 1.55f).apply {
            typeface = Typeface.MONOSPACE
            setPadding(px(4), 0, px(4), 0)
        }
        val scroll = ScrollView(activity).apply {
            id = View.generateViewId()
            isFocusable = true
            // A line cut by the foot (or the top) of the box fades out rather than showing sliced.
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(px(28))
            addView(trace)
        }
        // The report's ring is drawn round a frame about it: the frame keeps the text inside, the ring shows outside.
        val framed = FrameLayout(activity).apply {
            val ring = Ring(dp, 0, 8)
            foreground = ring
            scroll.setOnFocusChangeListener { _, focused -> ring.on = focused }
            addView(scroll)
        }

        val head = column {
            addView(words("Wii-S stopped", 32f, TEXT, 700, lines = 1.15f))
            addView(words("Something went wrong last time. Start it again, and share the report if it keeps happening.", 16f, MUTED, lines = 1.5f).apply { setPadding(0, px(10), 0, 0) })
        }
        fun LinearLayout.add(view: View, height: Int = LinearLayout.LayoutParams.WRAP_CONTENT, weight: Float = 0f, top: Int = 0) =
            addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height, weight).apply { topMargin = px(top) })
        val actions = column {
            add(start)
            add(topOnly, top = 12)
            add(words("Leaves the bottom screen off until the next update.", 13f, MUTED).apply { gravity = Gravity.CENTER_HORIZONTAL }, top = 10)
        }
        val card = column {
            background = rounded(CARD, 24)
            setPadding(px(16), px(16), px(16), px(14))
            add(words("Report", 16f, TEXT, 600).apply { setPadding(px(4), 0, px(4), 0) })
            add(framed, 0, 1f, top = 12)
            val three = LinearLayout(activity).apply { clipChildren = false }
            listOf(share, copy, save).forEachIndexed { i, b ->
                three.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = if (i == 0) 0 else px(8) })
            }
            add(three, top = 10)
        }

        start.nextFocusUpId = start.id
        start.nextFocusDownId = topOnly.id
        topOnly.nextFocusUpId = start.id
        topOnly.nextFocusDownId = if (stacked) scroll.id else topOnly.id
        for (b in listOf(start, topOnly)) { b.nextFocusLeftId = b.id; b.nextFocusRightId = share.id }
        listOf(share, copy, save).forEach { it.nextFocusUpId = scroll.id; it.nextFocusDownId = it.id }
        share.nextFocusLeftId = start.id
        share.nextFocusRightId = copy.id
        copy.nextFocusLeftId = share.id
        copy.nextFocusRightId = save.id
        save.nextFocusLeftId = copy.id
        save.nextFocusRightId = save.id
        scroll.setOnKeyListener { v, code, event ->
            val down = code == KeyEvent.KEYCODE_DPAD_DOWN
            val to = when {
                down || code == KeyEvent.KEYCODE_DPAD_UP ->
                    if (v.canScrollVertically(if (down) 1 else -1)) null else if (down) share else if (stacked) topOnly else v
                code == KeyEvent.KEYCODE_DPAD_LEFT -> start
                code == KeyEvent.KEYCODE_DPAD_RIGHT -> v
                else -> return@setOnKeyListener false
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (to == null) v.scrollBy(0, if (down) px(SCROLL_STEP) else -px(SCROLL_STEP)) else to.requestFocus()
            }
            true
        }

        val root: View = if (stacked) {
            ScrollView(activity).apply {
                setBackgroundColor(BACKGROUND)
                isFocusable = false
                addView(column {
                    setPadding(px(32), px(32), px(32), px(32))
                    add(head)
                    add(actions, top = 20)
                    add(card, px(STACKED_CARD_HEIGHT), top = 20)
                })
            }
        } else {
            LinearLayout(activity).apply {
                setBackgroundColor(BACKGROUND)
                setPadding(px(32), px(32), px(32), px(32))
                // The left side reaches 6 dp into the padding, for the focus ring: don't clip it off.
                clipToPadding = false
                // Each side keeps its scrolled text to itself (clipChildren stays on here).
                val left = object : ScrollView(activity) {
                    // Scrolls a focused button on with room for its ring, not just to its edge.
                    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int =
                        super.computeScrollDeltaToGetChildRectOnScreen(Rect(rect).apply { inset(0, -px(6)) })
                }.apply {
                    // Only its buttons take focus; with large text it scrolls to the one in use.
                    isFocusable = false
                    isFillViewport = true
                    clipToPadding = false
                    // The ring is drawn outside the column of buttons: it must not be clipped to it.
                    clipChildren = false
                    // Room for the focus ring round the buttons, also at the edges it is scrolled to.
                    setPadding(px(6), px(6), px(6), px(6))
                    addView(column {
                        add(head)
                        add(View(activity), 0, 1f)
                        add(actions, top = 16)
                    })
                }
                addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = -px(6); marginEnd = px(28) - px(6); topMargin = -px(6); bottomMargin = -px(6) })
                addView(card, LinearLayout.LayoutParams(px(minOf(CARD_WIDTH, (width * CARD_SHARE).toInt())), LinearLayout.LayoutParams.MATCH_PARENT))
            }
        }

        activity.setContentView(root)
        // The first D-pad press lands on Start Wii-S even when the screen was last touched.
        start.isFocusedByDefault = true
        start.requestFocus()
    }

    /** The focus ring, 1 dp outside the pill (which sits [inset] px inside its view). */
    private class Ring(private val density: Float, private val inset: Int, private val radius: Int) : Drawable() {
        var on = false
            set(value) {
                field = value
                invalidateSelf()
            }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = FOCUS; strokeWidth = 3 * density }

        override fun draw(canvas: Canvas) {
            if (!on) return
            // 1 dp clear of the edge, then the 3 dp line.
            val out = 2.5f * density
            val r = radius * density + out
            canvas.drawRoundRect(bounds.left - out, bounds.top + inset - out, bounds.right + out, bounds.bottom - inset + out, r, r, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Dismisses the report and starts the launcher in a fresh process. */
    private fun restart(activity: Activity) {
        CrashLog.clear(activity)
        val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (intent != null) activity.startActivity(intent)
        activity.finishAffinity()
        endProcess()
    }

    private fun toast(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    /** The bottom screen's note while the report is up. */
    fun showOnBottom(activity: Activity) {
        val dp = activity.resources.displayMetrics.density
        activity.setContentView(TextView(activity).apply {
            text = "Wii-S stopped last time.\nThe details are on the top screen."
            setTextColor(BOTTOM_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            setBackgroundColor(BOTTOM_BACKGROUND)
            setPadding((24 * dp).toInt(), 0, (24 * dp).toInt(), 0)
        })
    }
}
