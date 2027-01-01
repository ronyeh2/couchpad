package io.github.ronyeh2.couchpad.ui

import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.profile.Profile

/** Choices for one game. */
class OptionsActivity : Screen() {
    private var at = 0
    override fun onResume() { super.onResume(); show() }

    private fun show() {
        val app = intent.getStringExtra("app") ?: return finish(); val games = Games.profiles(this); val p = games.get(app); val page = page(getString(R.string.options_for, Games.label(this, app)), width = 720)
        fun add(title: String, detail: String?, click: () -> Unit) { val n = page.childCount; page.addView(row(title, detail) { at = n; click() }) }
        fun save(new: Profile) { games.save(new); show() }
        /** The first value is what the helper does without being told. */
        fun option(title: Int, name: String, vararg values: Pair<String, Int>) {
            val now = p.option(name) ?: values[0].first; val text = values.find { it.first == now }?.let { getString(it.second) } ?: now
            add(getString(title), text) { choose(getString(title), null, values.map { (v, t) -> getString(t) to { save(p.with(name, v.takeIf { it != values[0].first })) } }, values.indexOfFirst { it.first == now }) }
        }
        if (p.rules.none { it.startsWith("play-when") }) option(R.string.start_with, "start", "menu" to R.string.start_pointer, "play" to R.string.start_buttons)
        option(R.string.pointer_speed, "pointer-speed", "900" to R.string.normal, "500" to R.string.slow, "1500" to R.string.fast, "2300" to R.string.very_fast)
        option(R.string.dpad_in_menus, "menu", "pointer" to R.string.dpad_pointer, "remote" to R.string.dpad_remote)
        option(R.string.b_in_menus, "back", "BACK" to R.string.b_back, "ESC" to R.string.b_esc)
        option(R.string.dead_zone, "dead-zone", "18" to R.string.normal, "8" to R.string.small, "30" to R.string.large)
        val off = "off" to R.string.shortcut_off; val hold = "hold" to R.string.shortcut_hold; val preset = Games.hasPreset(this, app)
        option(R.string.shortcut, "picture", *(if (preset) arrayOf(off, hold) else arrayOf(hold, off)))
        option(R.string.players_option, "players", "each" to R.string.players_each, "one" to R.string.players_one)
        val others = games.all().filter { it != app && games.get(it).run { spots.isNotEmpty() || sticks.isNotEmpty() } }
        if (others.isNotEmpty()) add(getString(R.string.copy_buttons), null) { choose(getString(R.string.copy_buttons), getString(R.string.copy_replaces), others.map { o -> Games.label(this, o) to { save(p.buttonsFrom(games.get(o))) } } + (getString(R.string.cancel) to {})) }
        add(getString(if (preset) R.string.restore_preset else R.string.clear_buttons), null) { choose(null, getString(if (preset) R.string.restore_question else R.string.clear_question), listOf(getString(R.string.cancel) to {}, getString(R.string.start_over) to { games.remove(app); save(games.get(app)) })) }
        page.getChildAt(at.coerceAtMost(page.childCount - 1)).focusSoon()
    }
}
