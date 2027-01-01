package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.session.Device
import io.github.ronyeh2.couchpad.session.SessionService
import io.github.ronyeh2.couchpad.session.SessionService.State

/** One game: play it or change its mapping. */
class GameActivity : Activity() {
    private lateinit var app: String
    private lateinit var status: TextView

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); app = intent.getStringExtra("app") ?: return finish() }
    override fun onResume() { super.onResume(); fill(); SessionService.listener = ::show; show(SessionService.state) }

    private fun fill(at: Int = 0) {
        val name = Games.label(this, app); val installed = Games.launchIntent(this, app) != null; val profile = Games.profiles(this).get(app)
        val page = page(name, getString(if (!installed) R.string.not_installed else if (profile.mapped) R.string.players else R.string.unmapped))
        fun open(c: Class<*>) = startActivity(Intent(this, c).putExtra("app", app))
        if (installed) {
            page.addView(row(getString(R.string.play)) { if (profile.mapped) { SessionService.start(this, app); show(SessionService.state) } else openUnmapped() })
            if (profile.mapped) { page.addView(row(getString(R.string.edit_buttons)) { open(EditActivity::class.java) }); page.addView(row(getString(R.string.button_list)) { open(ButtonsActivity::class.java) }); page.addView(row(getString(R.string.gamepads)) { open(PadsActivity::class.java) }) }
            val n = page.childCount; page.addView(row(getString(R.string.mapping), getString(if (profile.mapped) R.string.mapping_is_on else R.string.mapping_is_off)) { Games.profiles(this).save(profile.copy(mapped = !profile.mapped)); fill(if (profile.mapped) 1 else n + 3); show(SessionService.state) })
        }
        page.addView(row(getString(R.string.remove_game)) { choose(null, getString(if (installed) R.string.remove_question else R.string.remove_missing, name), listOf(getString(R.string.cancel) to {}, getString(R.string.remove) to { Games.profiles(this).remove(app); Games.picture(this, app).delete(); finish() })) })
        status = label("", 15f, R.color.quiet).apply { setPadding(0, dp(12), 0, 0) }; page.addView(status); page.getChildAt(at).focusSoon()
    }
    /** Opens the game and leaves the gamepads to it. */
    private fun openUnmapped() { SessionService.stop(this); if (!Games.open(this, app)) choose(null, getString(Games.notOpened(this, app)), listOf(getString(R.string.ok) to { fill() })) }

    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) Device.approvalClosed() }
    override fun onPause() { super.onPause(); SessionService.listener = null }

    private fun show(s: State) {
        val profile = Games.profiles(this).get(app)
        val hints = if (!profile.mapped || Games.launchIntent(this, app) == null) "" else listOfNotNull(getString(R.string.switch_hint).takeIf { profile.rules.none { it.startsWith("play-when") } }, getString(R.string.picture_hint)).joinToString("\n")
        status.text = when {
            s is State.Connecting -> getString(R.string.connecting); s is State.NeedsApproval -> getString(R.string.approve); s is State.Playing && s.app == app -> getString(R.string.playing)
            s is State.Failed && s.app == app -> { if (s !== told) { told = s; explain(s) }; s.text }
            else -> hints
        }
    }
    private fun explain(s: State.Failed) = choose(null, s.text, listOfNotNull(
        if (s.setup) getString(R.string.set_up) to { startActivity(Intent(this, SetupActivity::class.java)) } else null,
        if (s.openAnyway) getString(R.string.open_unmapped) to { openUnmapped() } else null,
        if (s.openAnyway) getString(R.string.cancel) to {} else getString(R.string.ok) to { fill() },
    ))

    private companion object { var told: State.Failed? = null }
}
