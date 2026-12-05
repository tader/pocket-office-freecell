package nl.tader.freecell

import android.graphics.*
import android.os.Bundle
import android.view.*
import android.view.accessibility.*
import nl.tader.toolkit.*
import kotlin.math.*

/** A compact, scrollable card table with virtual accessibility targets for each exposed card. */
internal class FreeCellBoard(private val workspace: FreeCellWorkspace) : View(workspace.context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    private data class Target(val position: Position, val bounds: RectF)
    private val targets = mutableListOf<Target>()
    private var cardWidth = 1f
    private var cardHeight = 1f
    private var spacing = 1f
    private var gap = 1f
    private var tableY = 1f
    private var step = 1f
    private var down: Target? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var hover = -1
    private var accessibilityFocus = -1
    init {
        isFocusable = true; isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "FreeCell"
        UiStyle.watch(this, "freecell-board") { invalidate() }
    }
    private fun geometry(width: Int, available: Int): Int {
        gap = 5 * d
        spacing = (width - gap * 2) / 8f
        cardWidth = (spacing - gap).coerceAtLeast(18 * d)
        val rows = workspace.game.state.columns.maxOf { it.size }.coerceAtLeast(7)
        cardHeight = min(min(68 * d, cardWidth * 1.35f), max(42 * d, available - 86 * d - 16 * d * (rows - 1)))
        tableY = min(46 * d, cardHeight * .8f) + 32 * d
        step = ((available - tableY - cardHeight - 8 * d) / (rows - 1)).coerceIn(16 * d, 25 * d)
        return ceil(tableY + step * (rows - 1) + cardHeight + 8 * d).toInt()
    }
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val viewport = (parent as? View)?.height?.takeIf { it > 0 } ?: (260 * d).toInt()
        val desired = geometry(width, viewport)
        setMeasuredDimension(width, resolveSize(max(desired, suggestedMinimumHeight), heightSpec))
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || oldh == 0) post { requestLayout() }
    }
    private fun x(column: Int) = gap + column * spacing
    private fun topBounds(index: Int) = RectF(x(index), 20 * d, x(index) + cardWidth, tableY - 12 * d)
    private fun cardBounds(column: Int, row: Int) = RectF(x(column), tableY + row * step, x(column) + cardWidth, tableY + row * step + cardHeight)
    private fun fill(c: Canvas, rect: RectF, colour: Int) { paint.style = Paint.Style.FILL; paint.color = colour; c.drawRoundRect(rect, 3 * d, 3 * d, paint) }
    private fun outline(c: Canvas, rect: RectF, colour: Int, weight: Float = d) { paint.style = Paint.Style.STROKE; paint.strokeWidth = weight; paint.color = colour; c.drawRoundRect(rect, 3 * d, 3 * d, paint) }
    private fun label(c: Canvas, value: String, x: Float, y: Float, size: Float, colour: Int, centred: Boolean = false) {
        type.textSize = size; type.color = colour; type.textAlign = if (centred) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(value, x, y, type)
    }
    override fun onDraw(canvas: Canvas) {
        val s = UiStyle.current(); val game = workspace.game; val state = game.state
        canvas.drawColor(s.paper); targets.clear()
        label(canvas, workspace.t("VRIJE VAKKEN", "FREE CELLS"), gap, 14 * d, 10 * d, s.ink)
        label(canvas, workspace.t("SPEELSTAPELS", "FOUNDATIONS") + " ${state.foundations.sum()}/52", x(4), 14 * d, 10 * d, s.ink)
        for (i in 0..7) {
            val p = if (i < 4) Position(Area.CELL, i) else Position(Area.FOUNDATION, i - 4)
            val bounds = topBounds(i)
            val card = if (i < 4) state.cells[i] else state.foundations[i - 4].takeIf { it > 0 }?.let { (i - 4) * 13 + it - 1 }
            fill(canvas, bounds, s.surface); outline(canvas, bounds, s.border)
            if (card != null) drawCard(canvas, bounds, card, p, true) else {
                val value = if (i < 4) ('A'.code + i).toChar().toString() else Cards.suitLabel(i - 4)
                label(canvas, value, bounds.centerX(), bounds.centerY() + 6 * d, 20 * d, s.ink, true)
            }
            targets.add(Target(p, bounds))
        }
        for (column in 0..7) {
            val cards = state.columns[column]
            val empty = cardBounds(column, 0)
            label(canvas, (column + 1).toString(), empty.centerX(), tableY - 4 * d, 10 * d, s.ink, true)
            if (cards.isEmpty()) {
                fill(canvas, empty, s.surface); outline(canvas, empty, s.border)
                targets.add(Target(Position(Area.COLUMN, column, 0), empty))
            }
            cards.forEachIndexed { row, card ->
                val p = Position(Area.COLUMN, column, row)
                val rect = cardBounds(column, row)
                drawCard(canvas, rect, card, p, row == cards.lastIndex)
                val hit = RectF(rect); if (row < cards.lastIndex) hit.bottom = hit.top + step
                targets.add(Target(p, hit))
            }
        }
        val cursor = workspace.cursor
        targets.firstOrNull { it.position == cursor }?.let { if (isFocused) { val r = RectF(it.bounds); r.inset(-d, -d); outline(canvas, r, s.accent, 2 * d) } }
        workspace.suggested?.let { hint ->
            for (p in listOf(hint.from, hint.to)) {
                val t = targets.lastOrNull { it.position.area == p.area && it.position.index == p.index && (p.area != Area.COLUMN || it.position.row == if (p == hint.from) p.row else state.columns[p.index].lastIndex.coerceAtLeast(0)) }
                t?.let { outline(canvas, it.bounds, s.accent, 3 * d) }
            }
        }
    }
    private fun drawCard(c: Canvas, rect: RectF, card: Int, position: Position, face: Boolean) {
        val selected = workspace.selected?.let { it.area == position.area && it.index == position.index && (position.area != Area.COLUMN || position.row >= it.row) } ?: false
        fill(c, rect, if (selected) Color.rgb(255, 241, 199) else Color.rgb(253, 253, 248))
        outline(c, rect, if (selected) Color.rgb(0, 83, 92) else Color.rgb(112, 121, 127), if (selected) 2 * d else d)
        val ink = if (Cards.red(card)) Color.rgb(163, 30, 43) else Color.rgb(23, 33, 43)
        val size = min(14 * d, max(11 * d, cardWidth * .25f))
        label(c, Cards.label(card), rect.left + 4 * d, rect.top + 13 * d, size, ink)
        if (face) label(c, Cards.suitLabel(Cards.suit(card)), rect.centerX(), rect.centerY() + 13 * d, min(30 * d, cardWidth * .6f), ink, true)
    }
    private fun hit(x: Float, y: Float) = targets.lastOrNull { it.bounds.contains(x, y) }
    internal fun revealCursor() {
        targets.firstOrNull { it.position == workspace.cursor }?.let { target -> val rect = Rect(); target.bounds.roundOut(rect); requestRectangleOnScreen(rect, true) }
    }
    override fun onKeyDown(code: Int, event: KeyEvent) = workspace.key(code, event) || super.onKeyDown(code, event)
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount > 1) { down = null; dragging = false; parent.requestDisallowInterceptTouchEvent(false); return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { down = hit(event.x, event.y); downX = event.x; downY = event.y; dragging = false; requestFocus(); parent.requestDisallowInterceptTouchEvent(down != null); return down != null }
            MotionEvent.ACTION_MOVE -> if (!dragging && hypot(event.x - downX, event.y - downY) > ViewConfiguration.get(context).scaledTouchSlop) {
                dragging = down?.let { workspace.pick(it.position) } ?: false
                if (!dragging) parent.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_UP -> {
                val target = hit(event.x, event.y)
                if (dragging) { target?.let { workspace.activate(it.position) } } else if (target == down) { performClick(); target?.let { workspace.activate(it.position) } }
                down = null; dragging = false; parent.requestDisallowInterceptTouchEvent(false); return true
            }
            MotionEvent.ACTION_CANCEL -> { down = null; dragging = false; parent.requestDisallowInterceptTouchEvent(false); return true }
        }
        return down != null
    }
    private fun sendVirtualEvent(id: Int, kind: Int) {
        if (!context.getSystemService(AccessibilityManager::class.java).isEnabled) return
        val target = targets.getOrNull(id) ?: return
        val e = AccessibilityEvent.obtain(kind)
        e.packageName = context.packageName; e.className = "android.widget.Button"; e.setSource(this, id); e.contentDescription = workspace.describe(target.position)
        parent?.requestSendAccessibilityEvent(this, e)
    }
    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        if (!manager.isTouchExplorationEnabled) return super.dispatchHoverEvent(event)
        val id = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) -1 else targets.indexOf(hit(event.x, event.y))
        if (id != hover) { if (hover >= 0) sendVirtualEvent(hover, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT); hover = id; if (id >= 0) sendVirtualEvent(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }
        return id >= 0
    }
    private val nodes = object : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
            if (id == View.NO_ID) return AccessibilityNodeInfo.obtain(this@FreeCellBoard).apply { onInitializeAccessibilityNodeInfo(this); targets.indices.forEach { addChild(this@FreeCellBoard, it) } }
            val target = targets.getOrNull(id) ?: return null
            return AccessibilityNodeInfo.obtain().apply {
                setSource(this@FreeCellBoard, id); setParent(this@FreeCellBoard)
                packageName = context.packageName; className = "android.widget.Button"; contentDescription = workspace.describe(target.position)
                isEnabled = true; isFocusable = true; isClickable = true; isVisibleToUser = isShown
                isSelected = workspace.selected == target.position; isAccessibilityFocused = accessibilityFocus == id
                val rect = Rect(); target.bounds.roundOut(rect); setBoundsInParent(rect)
                val origin = IntArray(2); getLocationOnScreen(origin); rect.offset(origin[0], origin[1]); setBoundsInScreen(rect)
                val visible = Rect(); isVisibleToUser = getGlobalVisibleRect(visible) && Rect.intersects(rect, visible)
                addAction(AccessibilityNodeInfo.ACTION_CLICK); addAction(if (isAccessibilityFocused) AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS else AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            }
        }
        override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
            val target = targets.getOrNull(id) ?: return false
            return when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> { workspace.activate(target.position); sendVirtualEvent(id, AccessibilityEvent.TYPE_VIEW_CLICKED); true }
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> { accessibilityFocus = id; sendVirtualEvent(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED); val r = Rect(); target.bounds.roundOut(r); requestRectangleOnScreen(r, true); invalidate(); true }
                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { accessibilityFocus = -1; sendVirtualEvent(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); invalidate(); true }
                else -> false
            }
        }
    }
    override fun getAccessibilityNodeProvider() = nodes
}
