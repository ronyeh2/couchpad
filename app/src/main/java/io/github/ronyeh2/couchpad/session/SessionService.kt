package io.github.ronyeh2.couchpad.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.adb.AdbConnection
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.ui.MainActivity
import kotlin.concurrent.thread

/** Keeps the helper running for one game, from Play until the game has been left. */
class SessionService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var run: Run? = null

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("play", getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        val app = intent?.getStringExtra("app")
        startForeground(1, Notification.Builder(this, "play").setSmallIcon(R.drawable.ic_pad).setContentTitle(getString(R.string.mapping_on, app?.let { Games.label(this, it) } ?: "")).build())
        run?.end(); run = null
        if (app == null) stopSelf() else run = Run(app).also { it.start() }
        return START_NOT_STICKY
    }
    override fun onDestroy() { run?.end(); run = null; super.onDestroy() }

    private inner class Run(val app: String) {
        @Volatile private var ended = false
        @Volatile private var helper: AdbConnection.AdbStream? = null

        fun start() = thread(name = "session") {
            try {
                report(State.Connecting)
                val stream = Device.connect(this@SessionService) { report(State.NeedsApproval) }.open("exec:" + Device.helper(this@SessionService) + " session")
                helper = stream; if (ended) { stream.close(); return@thread }
                stream.output.write((Games.profiles(this@SessionService).get(app).text() + "end\n").toByteArray())
                stream.input.bufferedReader().forEachLine { line -> if (!ended) hear(line) }
                if (!ended && state !is State.Failed) report(State.Idle)
            } catch (e: AdbException) { if (!ended) report(State.Failed(e.reason, null)) }
            main.post { if (run === this) { run = null; stopSelf() } }
        }
        fun end() { ended = true; thread { helper?.close() } }

        private fun hear(line: String) {
            Log.i("CouchPad", line)
            when (line.substringBefore(' ')) {
                "ready" -> main.post { if (!ended) { report(State.Playing(app)); startActivity(Games.launchIntent(this@SessionService, app) ?: return@post) } }
                "picture" -> thread { takePicture() }
                "error" -> if (state !is State.Playing) report(State.Failed(null, line.substringAfter(' ')))
            }
        }
        private fun takePicture() = runCatching {
            val png = Device.run(this@SessionService, "screencap -p"); if (png.size < 1000) return@runCatching
            Games.picture(this@SessionService, app).apply { parentFile!!.mkdirs() }.writeBytes(png)
            Device.run(this@SessionService, "am start -n $packageName/${MainActivity::class.java.name} --es edit $app")   // only the adb shell user may open a screen over a game
        }
    }

    sealed interface State {
        data object Idle : State
        data object Connecting : State
        data object NeedsApproval : State
        data class Playing(val app: String) : State
        data class Failed(val reason: AdbException.Reason?, val text: String?) : State
    }

    companion object {
        private val ui = Handler(Looper.getMainLooper())
        @Volatile var state: State = State.Idle; private set
        var listener: ((State) -> Unit)? = null
        private fun report(s: State) { state = s; ui.post { listener?.invoke(s) } }
        fun start(context: Context, app: String) { state = State.Connecting; context.startForegroundService(Intent(context, SessionService::class.java).putExtra("app", app)) }
    }
}
