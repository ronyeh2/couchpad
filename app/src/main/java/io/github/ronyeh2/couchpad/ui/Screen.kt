package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Context
import io.github.ronyeh2.couchpad.Settings
import io.github.ronyeh2.couchpad.inChosenLanguage
import io.github.ronyeh2.couchpad.session.Device

/** A screen in the language and colour chosen in the settings. It starts over when they have changed. */
abstract class Screen : Activity() {
    private var look: Any? = null
    private fun look() = Settings(this).run { language to accent }
    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inChosenLanguage())
    override fun onResume() { super.onResume(); val now = look(); if (look != null && look != now) recreate(); look = now; if (covered) window.decorView.postDelayed(closed, 1500) }   // Android doesn't report a refusal; an approval arrives sooner than this

    // Android's approval window covers this screen. That tells when it has been answered, and when it never came up.
    private var asked = false; private var covered = false
    private val unseen = Runnable { Device.approvalUnseen() }
    private val closed = Runnable { Device.approvalClosed() }
    /** Call when an approval is being waited for, and when it no longer is. */
    protected fun waitForApproval(waiting: Boolean) {
        if (waiting == asked) return
        asked = waiting; covered = false; window.decorView.apply { removeCallbacks(unseen); removeCallbacks(closed); if (waiting) postDelayed(unseen, 4000) }
    }
    override fun onPause() { super.onPause(); if (asked) { covered = true; window.decorView.removeCallbacks(unseen); window.decorView.removeCallbacks(closed) } }
}
