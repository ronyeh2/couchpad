package io.github.ronyeh2.couchpad.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import kotlin.concurrent.thread

/** Installed apps that aren't registered yet. */
class AddGameActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); val page = page(getString(R.string.add_game))
        thread {
            val games = Games.profiles(this); val apps = Games.installed(this).filter { it.id !in games.all() }.sortedByDescending { Games.hasPreset(this, it.id) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread; if (apps.isEmpty()) page.addView(label(getString(R.string.nothing_to_add)))
                for (app in apps) page.addView(row(app.label, if (Games.hasPreset(this, app.id)) getString(R.string.ready_made) else null) { games.save(games.get(app.id)); startActivity(Intent(this, GameActivity::class.java).putExtra("app", app.id)); finish() })
                page.getChildAt(0)?.focusSoon()
            }
        }
    }
}
