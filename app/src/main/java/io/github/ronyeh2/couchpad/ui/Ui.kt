package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.ronyeh2.couchpad.R

fun Context.dp(n: Int) = (n * resources.displayMetrics.density).toInt()

fun Context.label(text: CharSequence, size: Float = 16f, color: Int = R.color.cream, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = size; setTextColor(getColor(color)); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setLineSpacing(0f, 1.15f)
}

/** What the gamepad or remote is on gets an orange outline; nothing else on screen uses that colour. */
fun Context.panel(): StateListDrawable {
    fun shape(focused: Boolean) = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(getColor(R.color.panel)); setStroke(dp(3), getColor(if (focused) R.color.orange else R.color.panel)) }
    return StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_focused), shape(true)); addState(intArrayOf(), shape(false)) }
}

/** After a game's pointer or touches, Android hides focus until the D-pad is used. This keeps it, so that A works at once. */
fun View.alwaysFocusable() { isFocusable = true; isFocusableInTouchMode = true; isClickable = true }

/** A pop-up with choices. */
fun Activity.choose(title: CharSequence?, message: CharSequence?, choices: List<Pair<CharSequence, () -> Unit>>) {
    lateinit var dialog: AlertDialog
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(12)) }
    if (title != null) column.addView(label(title, 20f, bold = true).apply { setPadding(0, 0, 0, dp(12)) }); if (message != null) column.addView(label(message).apply { setPadding(0, 0, 0, dp(16)) })
    val rows = choices.map { (name, pick) -> row(name) { dialog.dismiss(); pick() } }; rows.forEach(column::addView)
    dialog = AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(column) }).create(); dialog.show(); dialog.window?.setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(getColor(R.color.night)); setStroke(dp(1), getColor(R.color.quiet)) }); rows.firstOrNull()?.focusSoon()
}

fun Context.row(title: CharSequence, detail: CharSequence? = null, onClick: () -> Unit) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = panel(); alwaysFocusable(); setPadding(dp(18), dp(12), dp(18), dp(12)); minimumHeight = dp(52)
    addView(label(title, 17f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); if (detail != null) addView(label(detail, 15f, R.color.quiet)); setOnClickListener { onClick() }
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) }
}

/** A page: a title, a line under it, and a column of rows that scrolls. Returns the column. */
fun Activity.page(title: CharSequence, note: CharSequence? = null, width: Int = 560): LinearLayout {
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(48), dp(27), dp(48), 0)
        addView(label(title, 28f, bold = true)); if (note != null) addView(label(note, 15f, R.color.quiet), LinearLayout.LayoutParams(dp(640), WRAP_CONTENT).apply { topMargin = dp(4) })
        addView(ScrollView(context).apply { clipToPadding = false; setPadding(0, 0, 0, dp(27)); isVerticalScrollBarEnabled = false; addView(column, ViewGroup.LayoutParams(dp(width), WRAP_CONTENT)) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = dp(20) })
    }
    setContentView(root); return column
}
fun View.focusSoon() = post { requestFocus() }
