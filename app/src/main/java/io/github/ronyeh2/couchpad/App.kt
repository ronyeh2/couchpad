package io.github.ronyeh2.couchpad

import android.app.Application
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter

class App : Application() {
    override fun onCreate() {
        super.onCreate(); journal = Journal(File(filesDir, "log")).apply { clean() }
        note("started ${packageManager.getPackageInfo(packageName, 0).versionName}, Android ${Build.VERSION.RELEASE}, ${Build.MODEL}")
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e -> journal.add("crashed\n" + Log.getStackTraceString(e)); system?.uncaughtException(thread, e) }
    }

    companion object {
        private lateinit var journal: Journal
        fun note(text: String) { Log.i("CouchPad", Journal.anonymous(text)); journal.add(text) }
        /** Only the adb shell user can ask for this, with: dumpsys activity io.github.ronyeh2.couchpad */
        fun dump(to: PrintWriter) { to.println("CouchPad log:"); to.print(journal.read()) }
    }
}
