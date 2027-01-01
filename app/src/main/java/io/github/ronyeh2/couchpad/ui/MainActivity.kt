package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.session.Device
import kotlin.concurrent.thread

/** The games. */
class MainActivity : Activity() {
    private var needsSetup = false
    private var focused: String? = null

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); if (saved == null) openEditor(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openEditor(intent) }
    /** The session asks for this after taking a picture. Closing the editor leads to the game's own page. */
    private fun openEditor(intent: Intent) { intent.getStringExtra("edit")?.takeIf { it in Games.profiles(this).all() }?.let { startActivities(arrayOf(Intent(this, GameActivity::class.java).putExtra("app", it), Intent(this, EditActivity::class.java).putExtra("app", it))) } }

    override fun onResume() {
        super.onResume(); show()
        thread {
            // Looks without asking: a first approval belongs on the setup screen, which explains it.
            val missing = try { Device.connect(this, askMs = 0); false } catch (_: AdbException) { true }
            runOnUiThread { if (!isDestroyed && missing != needsSetup) { needsSetup = missing; focused = null; show() } }
        }
    }

    private fun show() {
        if (needsSetup && focused == null) focused = "setup"
        val page = page(getString(R.string.app_name), getString(R.string.games_hint), 864); val grid = GridLayout(this).apply { columnCount = 4 }; page.addView(grid)
        if (needsSetup) tile(grid, "setup", getString(R.string.set_up), getString(R.string.set_up_first)) { startActivity(Intent(this, SetupActivity::class.java)) }
        for (id in Games.profiles(this).all()) {
            val app = Games.app(this, id); val profile = Games.profiles(this).get(id)
            val state = when { app == null -> R.string.not_installed; !profile.mapped -> R.string.not_mapped; profile.spots.isEmpty() -> R.string.no_buttons; else -> R.string.ready }
            tile(grid, id, app?.label ?: id, getString(state), app?.picture) { startActivity(Intent(this, GameActivity::class.java).putExtra("app", id)) }
        }
        tile(grid, "add", getString(R.string.add_game), "") { startActivity(Intent(this, AddGameActivity::class.java)) }
        ((0 until grid.childCount).map { grid.getChildAt(it) }.find { it.tag == focused } ?: grid.getChildAt(0)).focusSoon()
    }

    private fun tile(grid: GridLayout, id: String, title: String, detail: String, picture: android.graphics.drawable.Drawable? = null, open: () -> Unit) {
        grid.addView(LinearLayout(this).apply {
            tag = id; orientation = LinearLayout.VERTICAL; background = panel(); alwaysFocusable(); setPadding(dp(12), dp(12), dp(12), dp(12)); setOnClickListener { open() }
            onFocusChangeListener = View.OnFocusChangeListener { _, has -> if (has) focused = id }
            addView(if (picture != null) ImageView(context).apply { setImageDrawable(picture); scaleType = ImageView.ScaleType.FIT_CENTER } else if (id == "add") label("+", 40f, R.color.quiet).apply { gravity = Gravity.CENTER } else ImageView(context).apply { setImageResource(if (id == "setup") R.drawable.ic_pad else 0); setColorFilter(getColor(R.color.quiet)); setPadding(0, dp(18), 0, dp(18)) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(84)))
            addView(label(title, 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }); addView(label(detail, 13f, R.color.quiet).apply { maxLines = 1 })
        }, GridLayout.LayoutParams().apply { width = dp(204); height = WRAP_CONTENT; setMargins(0, 0, dp(12), dp(12)) })
    }
}
