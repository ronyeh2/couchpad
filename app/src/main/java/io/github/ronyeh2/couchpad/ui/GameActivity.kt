package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.session.Device
import io.github.ronyeh2.couchpad.session.SessionService
import io.github.ronyeh2.couchpad.session.SessionService.State

/** One game: play it or change its mapping. */
class GameActivity : Activity() {
    private lateinit var app: String
    private lateinit var status: TextView

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); app = intent.getStringExtra("app") ?: return finish() }
    override fun onResume() {
        super.onResume(); val name = Games.label(this, app); val installed = Games.launchIntent(this, app) != null; val page = page(name, getString(if (installed) R.string.players else R.string.not_installed))
        fun open(c: Class<*>) = startActivity(Intent(this, c).putExtra("app", app))
        if (installed) {
            page.addView(row(getString(R.string.play)) { SessionService.start(this, app); show(SessionService.state) })
            page.addView(row(getString(R.string.edit_buttons)) { open(EditActivity::class.java) }); page.addView(row(getString(R.string.button_list)) { open(ButtonsActivity::class.java) }); page.addView(row(getString(R.string.gamepads)) { open(PadsActivity::class.java) })
        }
        page.addView(row(getString(R.string.remove_game)) { choose(null, getString(if (installed) R.string.remove_question else R.string.remove_missing, name), listOf(getString(R.string.cancel) to {}, getString(R.string.remove) to { Games.profiles(this).remove(app); Games.picture(this, app).delete(); finish() })) })
        status = label("", 15f, R.color.quiet).apply { setPadding(0, dp(12), 0, 0) }; page.addView(status); page.getChildAt(0).focusSoon()
        SessionService.listener = ::show; show(SessionService.state)
    }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) Device.approvalClosed() }
    override fun onPause() { super.onPause(); SessionService.listener = null }

    private fun show(s: State) {
        val hints = if (Games.launchIntent(this, app) == null) "" else listOfNotNull(getString(R.string.switch_hint).takeIf { Games.profiles(this).get(app).rules.none { it.startsWith("play-when") } }, getString(R.string.picture_hint)).joinToString("\n")
        status.text = when (s) {
            State.Idle -> hints; State.Connecting -> getString(R.string.connecting); State.NeedsApproval -> getString(R.string.approve); is State.Playing -> getString(R.string.playing)
            is State.Failed -> when (s.reason) { AdbException.Reason.OFF -> getString(R.string.failed_off); AdbException.Reason.REFUSED -> getString(R.string.failed_refused); AdbException.Reason.LOST -> getString(R.string.failed_lost); null -> getString(R.string.failed_helper, s.text) }
        }
    }
}
