package io.github.ronyeh2.couchpad.ui

import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.Settings

/** Choices for CouchPad as a whole. */
class SettingsActivity : Screen() {
    private var at = 0
    override fun onResume() { super.onResume(); show() }

    private fun show() {
        val s = Settings(this); val page = page(getString(R.string.settings), width = 720)
        fun <T> option(title: Int, now: T, all: List<T>, text: (T) -> Int, set: (T) -> Unit) { val n = page.childCount; page.addView(row(getString(title), getString(text(now))) { at = n; choose(getString(title), null, all.map { v -> getString(text(v)) to { set(v); show() } }, all.indexOf(now)) }) }
        option(R.string.on_press, s.press, Settings.Press.entries, { it.text }) { s.press = it }
        option(R.string.order, s.order, Settings.Order.entries, { it.text }) { s.order = it }
        option(R.string.size, s.size, Settings.Size.entries, { it.text }) { s.size = it }
        option(R.string.accent, s.accent, Settings.Accent.entries, { it.text }) { s.accent = it; recreate() }
        option(R.string.language, s.language, Settings.Language.entries, { it.text }) { s.language = it; recreate() }
        option(R.string.reminder, s.reminder, Settings.Reminder.entries, { it.text }) { s.reminder = it }
        page.addView(label(getString(R.string.version, packageManager.getPackageInfo(packageName, 0).versionName), 14f, R.color.quiet).apply { setPadding(0, dp(12), 0, 0) }); page.getChildAt(at).focusSoon()
    }
}
