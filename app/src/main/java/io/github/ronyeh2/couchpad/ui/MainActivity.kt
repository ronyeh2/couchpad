package io.github.ronyeh2.couchpad.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import io.github.ronyeh2.couchpad.App
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.Settings
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.session.Device
import java.io.FileDescriptor
import java.io.PrintWriter
import kotlin.concurrent.thread

/** The games. */
class MainActivity : Screen() {
    private var needsSetup = false
    private var focused: String? = null

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); if (saved == null) openEditor(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openEditor(intent) }
    /** The session asks for this after taking a picture, under a name that only the adb shell user may open. Closing the editor leads to the game's own page. */
    private fun openEditor(intent: Intent) { if (intent.component?.className == EDITOR) intent.getStringExtra("edit")?.takeIf { it in Games.profiles(this).all() }?.let { startActivities(arrayOf(Intent(this, GameActivity::class.java).putExtra("app", it), Intent(this, EditActivity::class.java).putExtra("app", it))) } }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) { super.dump(prefix, fd, writer, args); App.dump(writer) }

    override fun onResume() {
        super.onResume(); show()
        thread {
            // Looks without asking: a first approval belongs on the setup screen, which explains it.
            val missing = try { Device.connect(this, askMs = 0); false } catch (_: AdbException) { true }
            runOnUiThread { if (!isDestroyed && missing != needsSetup) { needsSetup = missing; focused = null; show() } }
        }
    }

    private fun show() {
        val settings = Settings(this)
        if (needsSetup && focused == null) focused = "setup"
        val page = page(getString(R.string.app_name), getString(if (settings.press == Settings.Press.PLAY) R.string.games_hint_play else R.string.games_hint), 864); val grid = GridLayout(this).apply { columnCount = settings.size.columns }; page.addView(grid)
        if (needsSetup) tile(grid, "setup", getString(R.string.set_up), getString(R.string.set_up_first)) { startActivity(Intent(this, SetupActivity::class.java)) }
        val ids = Games.profiles(this).all().map { it to Games.label(this, it).lowercase() }.sortedWith(if (settings.order == Settings.Order.RECENT) compareByDescending<Pair<String, String>> { settings.played(it.first) }.thenBy { it.second } else compareBy { it.second }).map { it.first }
        for (id in ids) {
            val app = Games.app(this, id); val profile = Games.profiles(this).get(id)
            val state = when { app == null -> R.string.not_installed; !profile.mapped -> R.string.not_mapped; profile.spots.isEmpty() -> R.string.no_buttons; else -> R.string.ready }
            tile(grid, id, app?.label ?: id, getString(state), app?.id, { startActivity(Intent(this, GameActivity::class.java).putExtra("app", id)) }) { startActivity(Intent(this, GameActivity::class.java).putExtra("app", id).putExtra("play", app != null && settings.press == Settings.Press.PLAY)) }
        }
        tile(grid, "add", getString(R.string.add_game), "") { startActivity(Intent(this, AddGameActivity::class.java)) }
        tile(grid, "settings", getString(R.string.settings), "") { startActivity(Intent(this, SettingsActivity::class.java)) }
        ((0 until grid.childCount).map { grid.getChildAt(it) }.find { it.tag == focused } ?: grid.getChildAt(0)).focusSoon()
    }

    private fun tile(grid: GridLayout, id: String, title: String, detail: String, app: String? = null, hold: (() -> Unit)? = null, open: () -> Unit) {
        val columns = Settings(this).size.columns; val width = (864 - 12 * columns) / columns; val art = app?.let { Games.art(this, it, dp(width - 24), dp(width * 84 / 204)) }
        grid.addView(LinearLayout(this).apply {
            tag = id; orientation = LinearLayout.VERTICAL; background = panel(); alwaysFocusable(); setPadding(dp(12), dp(12), dp(12), dp(12)); setOnClickListener { open() }; if (hold != null) setOnLongClickListener { hold(); true }
            onFocusChangeListener = View.OnFocusChangeListener { _, has -> if (has) focused = id }
            addView(if (art != null) ImageView(context).apply { setImageBitmap(art); scaleType = ImageView.ScaleType.FIT_CENTER } else if (id == "add") label("+", 40f, R.color.quiet).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_GRAVITY } else ImageView(context).apply { setImageResource(if (id == "setup") R.drawable.ic_pad else R.drawable.ic_gear); setColorFilter(getColor(R.color.quiet)); setPadding(0, dp(18), 0, dp(18)) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(width * 84 / 204)))
            addView(label(title, 16f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }); addView(label(detail, 13f, R.color.quiet).apply { maxLines = 1 })
        }, GridLayout.LayoutParams().apply { this.width = dp(width); height = WRAP_CONTENT; setMargins(0, 0, dp(12), dp(12)) })
    }

    companion object { const val EDITOR = "io.github.ronyeh2.couchpad.ui.OpenEditor" }
}
