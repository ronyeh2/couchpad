package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.Settings
import io.github.ronyeh2.couchpad.profile.Button

private val BUTTONS = mapOf(
    Button.L3 to R.string.button_l3, Button.R3 to R.string.button_r3, Button.START to R.string.button_start, Button.SELECT to R.string.button_select,
    Button.UP to R.string.button_up, Button.DOWN to R.string.button_down, Button.LEFT to R.string.button_left, Button.RIGHT to R.string.button_right,
    Button.STICK_UP to R.string.stick_up, Button.STICK_DOWN to R.string.stick_down, Button.STICK_LEFT to R.string.stick_left, Button.STICK_RIGHT to R.string.stick_right,
)
fun Context.name(b: Button): String = BUTTONS[b]?.let(::getString) ?: b.name

private val DIRECTIONS = mapOf("up" to R.string.up, "down" to R.string.down, "left" to R.string.left, "right" to R.string.right)
/** What to call an on-screen button. Profiles name it after its direction or its gamepad button, with a number when there are more. */
fun Context.spotName(spot: String): String {
    val base = spot.trimEnd { it.isDigit() }; DIRECTIONS[base]?.let { return (getString(it) + " " + spot.removePrefix(base)).trim() }
    return if (Button.entries.any { spot.startsWith(it.name.lowercase()) }) spot.uppercase() else spot
}

fun Context.dp(n: Int) = (n * resources.displayMetrics.density).toInt()

fun Context.label(text: CharSequence, size: Float = 16f, color: Int = R.color.cream, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = size; setTextColor(getColor(color)); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setLineSpacing(0f, 1.15f)
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START   // a Latin name also belongs on the right of a Hebrew screen
}

fun Context.accent() = getColor(Settings(this).accent.color)

/** What the gamepad or remote is on gets an outline in the accent colour; nothing else on screen uses it. */
fun Context.panel(): StateListDrawable {
    fun shape(focused: Boolean) = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(getColor(R.color.panel)); setStroke(dp(3), if (focused) accent() else getColor(R.color.panel)) }
    return StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_focused), shape(true)); addState(intArrayOf(), shape(false)) }
}

/** After a game's pointer or touches, Android hides focus until the D-pad is used. This keeps it, so that A works at once. */
fun View.alwaysFocusable() { isFocusable = true; isFocusableInTouchMode = true; isClickable = true }

/** A pop-up with choices. */
fun Activity.choose(title: CharSequence?, message: CharSequence?, choices: List<Pair<CharSequence, () -> Unit>>, at: Int = 0) {
    lateinit var dialog: AlertDialog
    val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(12)) }
    if (title != null) column.addView(label(title, 20f, bold = true).apply { setPadding(0, 0, 0, dp(12)) }); if (message != null) column.addView(label(message).apply { setPadding(0, 0, 0, dp(16)) })
    val rows = choices.map { (name, pick) -> row(name) { dialog.dismiss(); pick() } }; rows.forEach(column::addView)
    dialog = popup(ScrollView(this).apply { addView(column) }); rows.getOrNull(at.coerceAtLeast(0))?.focusSoon()
}

/** A pop-up that says what is going on, until it is closed. Back or Cancel gives up. */
class Progress(private val dialog: AlertDialog, private val line: TextView) {
    fun say(text: CharSequence) { line.text = text }
    fun close() = dialog.dismiss()
}
fun Activity.progress(title: CharSequence, onCancel: () -> Unit): Progress {
    val line = label("", 16f, R.color.quiet); lateinit var dialog: AlertDialog; val cancel = row(getString(R.string.cancel)) { dialog.cancel() }
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(12)); addView(label(title, 20f, bold = true))
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(16)); addView(ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(accent()) }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(14) }); addView(line, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }); addView(cancel)
    }
    dialog = popup(column); dialog.setOnCancelListener { onCancel() }; cancel.focusSoon(); return Progress(dialog, line)
}

private fun Activity.popup(content: View): AlertDialog = AlertDialog.Builder(this).setView(content).create().apply {
    show(); window?.setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(getColor(R.color.night)); setStroke(dp(1), getColor(R.color.quiet)) })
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
