package dev.e9.ui

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import life.furrer.nine.core.settings.openNineSettings
import life.furrer.nine.core.ui.Dimens
import life.furrer.nine.core.ui.HintBar
import life.furrer.nine.core.ui.LongPressKey
import life.furrer.nine.core.ui.MenuItem
import life.furrer.nine.core.ui.MenuSheet
import life.furrer.nine.core.ui.NineActivity
import life.furrer.nine.core.ui.Palette
import life.furrer.nine.core.ui.RowBinder
import life.furrer.nine.core.ui.RowListView
import life.furrer.nine.core.ui.applyRowSelectionStyle
import life.furrer.nine.core.ui.dp

/** One row of an E9 list: a title (a subject, a mailbox) and a line under it. [key]
 *  keeps the selection on the same thing when the rows are built again. */
data class Row(
    val title: String,
    val detail: String = "",
    val key: Any? = null,
    val dim: Boolean = false,
    val big: Boolean = false,
)

/** The shape of every E9 list screen (W9's), as in the other Nine apps: a heading, one column of rows
 *  on black, the hint bar, the numbered `*` menu (hold `*`: Settings). Up/Down move, Left/Right
 *  page, OK opens, Back leaves; a screen adds its own digits, `#` and the Clear key. */
abstract class ListScreen : NineActivity() {

    protected var rows: List<Row> = emptyList()
        private set
    protected lateinit var rowList: RowListView
    protected lateinit var hintBar: HintBar
    protected lateinit var menuSheet: MenuSheet
    private lateinit var status: TextView
    /** The screen's frame: an overlay (a permission screen) goes on top of it. */
    protected lateinit var root: FrameLayout
    private val handler = Handler(Looper.getMainLooper())
    private val starKey = LongPressKey(::openMenu) { openNineSettings() }
    private val storeListener: () -> Unit = { refresh() }

    protected val selectedRow: Row? get() = rows.getOrNull(rowList.selectedIndex)

    /** Builds the heading; the default is a small grey title. */
    protected open fun createHeader(): View = TextView(this).apply {
        text = screenTitle
        textSize = 13f
        setTextColor(Palette.GRAY_MUTED)
        setPadding(dp(Dimens.SIDE_PADDING_DP), dp(12), dp(Dimens.SIDE_PADDING_DP), dp(6))
    }

    abstract val screenTitle: String
    abstract fun buildRows(): List<Row>
    abstract fun hint(row: Row?): String
    abstract fun menuItems(row: Row?): List<MenuItem>
    protected open fun emptyText(): String = ""
    protected open fun onOpen(row: Row) {}
    /** OK: opens the selected row; a screen whose OK means something else overrides it. */
    protected open fun onOk(row: Row?) { row?.let(::onOpen) }
    protected open fun onSelectionChanged(row: Row?) {}
    protected open fun onDigit(digit: Int, row: Row?) {}
    protected open fun onHash(row: Row?) {}
    protected open fun onClear(row: Row?) {}

    /** How often the rows are built again while the screen is shown (0: only on changes). */
    protected open val tickMs: Long = 0L

    /** Called while resumed so the screen follows its store. */
    protected open fun listen(listener: () -> Unit) {}
    protected open fun unlisten(listener: () -> Unit) {}
    protected open fun onTick() {}

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            refresh()
            handler.postDelayed(this, tickMs - System.currentTimeMillis() % tickMs)
        }
    }

    private val binder = object : RowBinder {
        override fun rowCount(): Int = rows.size
        override fun createRowView(context: Context): View = RowView(context)
        override fun bind(view: View, index: Int, selected: Boolean) = (view as RowView).bind(rows[index], selected)
        override fun rowHeight(index: Int): Int = rows[index].let { if (it.big) 62 else if (it.detail.isEmpty()) 40 else 54 }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rowList = RowListView(this).apply { setBinder(binder) }
        status = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Palette.GRAY_DIM)
            setPadding(dp(24), 0, dp(24), 0)
            visibility = View.GONE
        }
        hintBar = HintBar(this)
        menuSheet = MenuSheet(this)
        val listArea = FrameLayout(this).apply {
            addView(rowList, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(createHeader())
            addView(listArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(hintBar)
        }
        root = FrameLayout(this).apply {
            setBackgroundColor(Palette.BLACK)
            addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(menuSheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        listen(storeListener)
        refresh()
        if (tickMs > 0) handler.postDelayed(tick, tickMs - System.currentTimeMillis() % tickMs)
    }

    override fun onPause() {
        super.onPause()
        unlisten(storeListener)
        handler.removeCallbacks(tick)
        starKey.reset()
    }

    /** Builds the rows again, keeping the selection on the same [Row.key]. */
    protected fun refresh() {
        val keep = selectedRow?.key
        rows = buildRows()
        rowList.notifyDataChanged()
        if (keep != null) {
            val index = rows.indexOfFirst { it.key == keep }
            if (index >= 0 && index != rowList.selectedIndex) rowList.setSelectedIndex(index)
        }
        val empty = emptyText()
        status.text = empty
        status.visibility = if (rows.isEmpty() && empty.isNotEmpty()) View.VISIBLE else View.GONE
        hintBar.setText(hint(selectedRow))
    }

    protected fun select(key: Any?) {
        val index = rows.indexOfFirst { it.key == key }
        if (index >= 0) rowList.setSelectedIndex(index)
        hintBar.setText(hint(selectedRow))
    }

    private fun openMenu() {
        menuSheet.show(menuItems(selectedRow) + MenuItem("Settings") { openNineSettings() })
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (menuSheet.interceptKeyEvent(event)) return true
        if (event.keyCode == KeyEvent.KEYCODE_STAR) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> starKey.onDown(event.repeatCount)
                KeyEvent.ACTION_UP -> starKey.onUp()
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_UP) {
            return if (handles(event.keyCode)) true else super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN || !handles(event.keyCode)) return super.dispatchKeyEvent(event)
        val first = event.repeatCount == 0
        val before = rowList.selectedIndex
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> rowList.moveSelection(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> rowList.moveSelection(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> repeat(PAGE_ROWS) { rowList.moveSelection(-1) }
            KeyEvent.KEYCODE_DPAD_RIGHT -> repeat(PAGE_ROWS) { rowList.moveSelection(1) }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) onOk(selectedRow)
            KeyEvent.KEYCODE_BACK -> if (first) finish()
            KeyEvent.KEYCODE_POUND -> if (first) onHash(selectedRow)
            KeyEvent.KEYCODE_DEL -> if (first) onClear(selectedRow)
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> if (first) onDigit(event.keyCode - KeyEvent.KEYCODE_0, selectedRow)
        }
        if (rowList.selectedIndex != before) onSelectionChanged(selectedRow)
        hintBar.setText(hint(selectedRow))
        return true
    }

    private fun handles(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_POUND,
        KeyEvent.KEYCODE_DEL, in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> true
        else -> false
    }

    private class RowView(context: Context) : LinearLayout(context) {
        private val title = TextView(context).apply { maxLines = 1 }
        private val detail = TextView(context).apply {
            textSize = 13f
            maxLines = 1
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Dimens.SIDE_PADDING_DP), 0, dp(Dimens.SIDE_PADDING_DP), 0)
            addView(title)
            addView(detail)
        }

        fun bind(row: Row, selected: Boolean) {
            title.text = row.title
            title.textSize = if (row.big) 26f else 18f
            title.applyRowSelectionStyle(selected)
            if (row.dim && !selected) title.setTextColor(Palette.GRAY_FAINT)
            detail.text = row.detail
            detail.visibility = if (row.detail.isEmpty()) GONE else VISIBLE
            detail.setTextColor(if (row.dim && !selected) Palette.GRAY_FAINT else Palette.GRAY_DIM)
        }
    }

    companion object {
        const val PAGE_ROWS = 5
    }
}
