package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.profile.Action
import io.github.ronyeh2.couchpad.profile.Button

/** What every button does, for the game or for one gamepad. */
class ButtonsActivity : Activity() {
    private var at = 0
    override fun onResume() { super.onResume(); show() }

    private fun show() {
        val app = intent.getStringExtra("app") ?: return finish(); val padId = intent.getStringExtra("padId"); val padName = intent.getStringExtra("padName") ?: ""; val games = Games.profiles(this); val profile = games.get(app)
        val own = profile.pads.find { it.id == padId }?.actions.orEmpty(); val page = page(getString(R.string.list_for, if (padId == null) Games.label(this, app) else padName), width = 720)
        fun words(a: Action?) = when (a) { is Action.Spot -> getString(R.string.does_spot, a.name); is Action.Key -> getString(R.string.does_key, a.name.lowercase().replaceFirstChar { it.uppercase() }); else -> getString(R.string.does_nothing) }
        fun add(title: String, detail: String?, click: () -> Unit) { val n = page.childCount; page.addView(row(title, detail) { at = n; click() }) }
        if (padId != null) {
            add(getString(R.string.edit_buttons), null) { startActivity(Intent(this, EditActivity::class.java).putExtras(intent)) }
            if (own.isNotEmpty()) add(getString(R.string.use_standard), null) { games.save(profile.copy(pads = profile.pads.filter { it.id != padId })); at = 0; show() }
        }
        for (b in Button.entries) add(b.label, if (padId != null && b !in own) getString(R.string.same_as_standard, words(profile.action(b))) else words(profile.action(b, padId))) {
            val choices = listOfNotNull<Pair<String, Action?>>(if (padId != null) getString(R.string.as_standard) to null else null, getString(R.string.does_nothing) to if (padId != null) Action.None else null) +
                profile.spots.map { it.name }.distinct().map { Action.Spot(it) }.map { words(it) to it } + Action.KEYS.map { Action.Key(it) }.map { words(it) to it }
            AlertDialog.Builder(this).setTitle(b.label).setItems(choices.map { it.first }.toTypedArray()) { _, i -> games.save(profile.bind(b, choices[i].second, padId, padName)); show() }.show()
        }
        page.getChildAt(at.coerceAtMost(page.childCount - 1)).focusSoon()
    }
}
