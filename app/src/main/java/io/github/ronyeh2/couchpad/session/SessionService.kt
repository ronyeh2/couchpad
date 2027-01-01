package io.github.ronyeh2.couchpad.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import io.github.ronyeh2.couchpad.App
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.Settings
import io.github.ronyeh2.couchpad.inChosenLanguage
import io.github.ronyeh2.couchpad.adb.AdbConnection
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.ui.MainActivity
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Keeps the helper running for one game, from Play until the game has been left. */
class SessionService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var run: Run? = null

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inChosenLanguage())
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("play", getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        val app = intent?.getStringExtra("app")
        startForeground(1, Notification.Builder(this, "play").setSmallIcon(R.drawable.ic_pad).setContentTitle(getString(R.string.mapping_on, app?.let { Games.label(this, it) } ?: "")).build())
        val before = run; before?.end(); run = null
        if (app == null) stopSelf() else run = Run(app, before).also { it.start() }
        return START_NOT_STICKY
    }
    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) = App.dump(writer)
    override fun onDestroy() { run?.end(); if (run != null) report(State.Idle); run = null; super.onDestroy() }

    private inner class Run(val app: String, private var before: Run?) {
        @Volatile private var ended = false
        @Volatile private var helper: AdbConnection.AdbStream? = null
        private val over = CountDownLatch(1)
        private var ready = false; private var left = false; private var last: String? = null

        fun start() = thread(name = "session") {
            try {
                report(State.Connecting); before?.over?.await(HELPER_MS + 500, TimeUnit.MILLISECONDS); before = null   // two helpers would fight over the gamepads
                val stream = Device.connect(this@SessionService) { App.note("asking for approval"); report(State.NeedsApproval) }.open("exec:" + Device.helper(this@SessionService) + " session")
                helper = stream; if (ended) { stream.close(); return@thread }
                stream.output.write(Games.profiles(this@SessionService).get(app).forHelper(Games.processes(this@SessionService, app), Games.outside(this@SessionService), Games.hasPreset(this@SessionService, app)).toByteArray())
                stream.input.bufferedReader().forEachLine { line -> if (!ended) hear(line) }
                if (!ended) main.post { stopped() }
            } catch (e: AdbException) { if (!ended) fail(when (e.reason) { AdbException.Reason.OFF -> R.string.failed_off; AdbException.Reason.REFUSED -> R.string.failed_refused; AdbException.Reason.UNSEEN -> R.string.failed_unseen; AdbException.Reason.LOST -> R.string.failed_lost }, setup = e.reason != AdbException.Reason.LOST)
            } finally { over.countDown(); main.post { if (run === this) { run = null; stopSelf() } } }
        }
        fun end() { ended = true; if (helper == null) Device.giveUp(); thread { helper?.endWith("stop\n", HELPER_MS) } }

        private fun hear(line: String) {
            App.note(line)
            when (line.substringBefore(' ')) {
                "ready" -> { ready = true; main.post { open() } }
                "picture" -> thread { takePicture() }
                "gone" -> left = true
                "error" -> { last = problem(line.substringAfter(' ')); if (ready) main.post { tell(getString(R.string.problem, last)) } }
                else -> if (!ready) last = line
            }
        }
        private fun problem(text: String): String {
            val detail = text.substringAfter(' ')
            return when (text.substringBefore(' ')) { "busy" -> getString(R.string.pad_busy, detail); "touchscreen" -> getString(R.string.no_touchscreen, detail); "log" -> getString(R.string.no_game_log); else -> text }
        }
        /** The helper has ended without being asked to. */
        private fun stopped() { if (!ready) fail(R.string.failed_helper, last ?: "") else { if (!left) tell(getString(R.string.stopped)); if (state is State.Playing) report(State.Idle) } }

        /** The helper's touchscreen changes the device's configuration, which makes some apps start over. So the game opens after that. */
        private fun open(tries: Int = 30) {
            if (ended) return
            if (tries > 0 && resources.configuration.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH && packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)) { main.postDelayed({ open(tries - 1) }, 50); return }
            App.note("opening $app"); if (Games.open(this@SessionService, app)) { report(State.Playing(app)); remind() } else { fail(Games.notOpened(this@SessionService, app), openAnyway = false); end() }
        }
        private fun remind() { if (Settings(this@SessionService).reminder == Settings.Reminder.ON && Games.profiles(this@SessionService).get(app).rules.none { it.startsWith("play-when") }) tell(listOfNotNull(getString(R.string.reminder_text), getString(R.string.picture_hint).takeIf { Games.takesPictures(this@SessionService, app) }).joinToString(" ")) }
        private fun fail(message: Int, detail: String = "", setup: Boolean = false, openAnyway: Boolean = true) { App.note("failed: " + resources.getResourceEntryName(message) + " " + detail); report(State.Failed(app, getString(message, detail), setup, openAnyway)) }
        private fun tell(text: String) = Toast.makeText(this@SessionService, text, Toast.LENGTH_LONG).show()

        private fun takePicture() = runCatching {
            val png = Device.run(this@SessionService, "screencap -p"); if (png.size < 1000) return@runCatching
            Games.picture(this@SessionService, app).apply { parentFile!!.mkdirs() }.writeBytes(png)
            Device.run(this@SessionService, "am start -n $packageName/${MainActivity.EDITOR} --es edit $app")   // only the adb shell user may open a screen over a game
        }
    }

    sealed interface State {
        data object Idle : State
        data object Connecting : State
        data object NeedsApproval : State
        data class Playing(val app: String) : State
        /** [setup]: the setup screen helps. [openAnyway]: the game itself can still be opened. Not a data class: each failure is a new one. */
        class Failed(val app: String, val text: String, val setup: Boolean, val openAnyway: Boolean) : State
    }

    companion object {
        private const val HELPER_MS = 2500L
        private val ui = Handler(Looper.getMainLooper())
        @Volatile var state: State = State.Idle; private set
        var listener: ((State) -> Unit)? = null
        private fun report(s: State) { state = s; ui.post { listener?.invoke(s) } }
        fun stop(context: Context) { context.stopService(Intent(context, SessionService::class.java)) }
        fun start(context: Context, app: String) { state = State.Connecting; context.startForegroundService(Intent(context, SessionService::class.java).putExtra("app", app)) }
    }
}
