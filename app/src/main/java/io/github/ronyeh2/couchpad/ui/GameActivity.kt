package io.github.ronyeh2.couchpad.ui

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import io.github.ronyeh2.couchpad.App
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.Settings
import io.github.ronyeh2.couchpad.session.SessionService
import io.github.ronyeh2.couchpad.session.SessionService.State

/** One game: play it or change its mapping. */
class GameActivity : Screen() {
    private lateinit var app: String
    private lateinit var status: TextView

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); app = intent.getStringExtra("app") ?: return finish() }
    override fun onResume() { super.onResume(); fill(); SessionService.listener = ::show; show(SessionService.state); if (intent.getBooleanExtra("play", false)) { intent.removeExtra("play"); play() } }

    private fun fill(at: Int = 0) {
        val name = Games.label(this, app); val installed = Games.launchIntent(this, app) != null; val profile = Games.profiles(this).get(app)
        val page = page(name, getString(if (!installed) R.string.not_installed else if (profile.mapped) R.string.players else R.string.unmapped))
        fun open(c: Class<*>) = startActivity(Intent(this, c).putExtra("app", app))
        if (installed) {
            page.addView(row(getString(R.string.play)) { play() })
            if (profile.mapped) { page.addView(row(getString(R.string.edit_buttons)) { open(EditActivity::class.java) }); page.addView(row(getString(R.string.button_list)) { open(ButtonsActivity::class.java) }); page.addView(row(getString(R.string.gamepads)) { open(PadsActivity::class.java) }); page.addView(row(getString(R.string.options)) { open(OptionsActivity::class.java) }) }
            val n = page.childCount; page.addView(row(getString(R.string.mapping), getString(if (profile.mapped) R.string.mapping_is_on else R.string.mapping_is_off)) { Games.profiles(this).save(profile.copy(mapped = !profile.mapped)); fill(if (profile.mapped) 1 else n + 4); show(SessionService.state) })
        }
        page.addView(row(getString(R.string.remove_game)) { choose(null, getString(if (installed) R.string.remove_question else R.string.remove_missing, name), listOf(getString(R.string.cancel) to {}, getString(R.string.remove) to { Games.profiles(this).remove(app); Games.picture(this, app).delete(); Settings(this).forget(app); finish() })) })
        status = label("", 15f, R.color.quiet).apply { setPadding(0, dp(12), 0, 0) }; page.addView(status); page.getChildAt(at).focusSoon()
    }
    private fun play() { if (Games.profiles(this).get(app).mapped) { SessionService.start(this, app); show(SessionService.state) } else openUnmapped() }
    /** Opens the game and leaves the gamepads to it. */
    private fun openUnmapped() { SessionService.stop(this); App.note("opening $app without mapping"); if (!Games.open(this, app)) choose(null, getString(Games.notOpened(this, app)), listOf(getString(R.string.ok) to { fill() })) }

    override fun onPause() { super.onPause(); SessionService.listener = null; progress?.close(); progress = null }

    private var progress: Progress? = null

    private fun show(s: State) {
        val profile = Games.profiles(this).get(app)
        val hints = if (!profile.mapped || Games.launchIntent(this, app) == null) "" else listOfNotNull(getString(R.string.switch_hint).takeIf { profile.rules.none { it.startsWith("play-when") } }, getString(R.string.picture_hint).takeIf { Games.takesPictures(this, app) }).joinToString("\n")
        status.text = when {
            s is State.Playing && s.app == app -> getString(R.string.playing)
            s is State.Failed && s.app == app -> { if (s !== told) { told = s; explain(s) }; s.text }
            else -> hints
        }
        val doing = when (s) { State.Connecting -> R.string.connecting; State.NeedsApproval -> R.string.approve; else -> 0 }
        if (doing == 0) { progress?.close(); progress = null } else (progress ?: progress(getString(R.string.opening, Games.label(this, app))) { SessionService.stop(this) }.also { progress = it }).say(getString(doing))
        waitForApproval(s == State.NeedsApproval)
    }
    private fun explain(s: State.Failed) = choose(null, s.text, listOfNotNull(
        if (s.setup) getString(R.string.set_up) to { startActivity(Intent(this, SetupActivity::class.java)) } else null,
        if (s.openAnyway) getString(R.string.open_unmapped) to { openUnmapped() } else null,
        if (s.openAnyway) getString(R.string.cancel) to {} else getString(R.string.ok) to { fill() },
    ))

    private companion object { var told: State.Failed? = null }
}
