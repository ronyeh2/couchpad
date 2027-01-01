package io.github.ronyeh2.couchpad.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.session.Device
import kotlin.concurrent.thread

/** Gets CouchPad approved by this TV's network debugging. */
class SetupActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var again: View
    private lateinit var options: View
    private lateinit var done: View
    private var busy = false
    private var asked = false

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); val page = page(getString(R.string.setup_title), getString(R.string.setup_why), 640)
        status = label("", 18f).apply { minLines = 4 }; page.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        again = row(getString(R.string.try_again)) { check() }; options = row(getString(R.string.developer_options)) { try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) } }; done = row(getString(R.string.done)) { finish() }
        for (v in listOf(done, again, options)) page.addView(v); page.addView(label(getString(R.string.setup_risk), 14f, R.color.quiet).apply { setPadding(0, dp(12), 0, 0) })
    }
    override fun onResume() { super.onResume(); check() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) Device.approvalClosed() }

    private fun check() {
        if (busy) return; busy = true; show(R.string.setup_checking)
        thread {
            val text = try { Device.connect(this) { runOnUiThread { show(R.string.setup_waiting) } }; R.string.setup_done } catch (e: AdbException) { if (e.reason == AdbException.Reason.OFF) R.string.setup_off else R.string.setup_refused }
            runOnUiThread { busy = false; if (!isDestroyed) show(text) }
        }
    }
    private fun show(text: Int) {
        status.setText(text); val finished = text == R.string.setup_done; val waiting = text == R.string.setup_checking || text == R.string.setup_waiting
        done.visibility = if (finished) View.VISIBLE else View.GONE; again.visibility = if (finished || waiting) View.GONE else View.VISIBLE; options.visibility = if (text == R.string.setup_off) View.VISIBLE else View.GONE
        if (finished && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !asked) { asked = true; requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }   // for messages over a game
        (if (finished) done else if (text == R.string.setup_off) options else again).focusSoon()
    }
}
