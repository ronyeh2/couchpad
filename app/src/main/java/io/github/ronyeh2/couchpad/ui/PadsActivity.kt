package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Intent
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.session.Device
import io.github.ronyeh2.couchpad.session.Pad
import kotlin.concurrent.thread

/** Connected gamepads and the ones that have their own buttons for this game. */
class PadsActivity : Activity() {
    override fun onResume() {
        super.onResume(); val app = intent.getStringExtra("app") ?: return finish(); val page = page(getString(R.string.gamepads), getString(R.string.pads_help), 720); val status = label(getString(R.string.pads_loading), 15f, R.color.quiet); page.addView(status)
        thread {
            val found = try { Device.connect(this, askMs = 0); Device.pads(this) } catch (e: AdbException) { null }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread; val own = Games.profiles(this).get(app).pads; val away = own.filter { o -> found.orEmpty().none { it.id == o.id } }
                status.text = when { found == null -> getString(R.string.failed_refused); found.isEmpty() -> getString(R.string.pads_none); else -> "" }
                fun add(p: Pad, name: String) = page.addView(row(name, getString(if (own.any { it.id == p.id }) R.string.own_mapping else R.string.standard_mapping)) { startActivity(Intent(this, ButtonsActivity::class.java).putExtra("app", app).putExtra("padId", p.id).putExtra("padName", p.name)) }, page.childCount - 1)
                found.orEmpty().forEach { add(it, it.name) }; away.forEach { add(Pad(it.id, it.name), getString(R.string.not_connected, it.name)) }; page.getChildAt(0).focusSoon()
            }
        }
    }
}
