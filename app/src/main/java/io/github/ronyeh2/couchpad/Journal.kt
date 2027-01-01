package io.github.ronyeh2.couchpad

import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/** A short record of what happened, for finding out later why something went wrong. It looks after itself: at most two files of [limit] bytes, gone after two weeks without use. */
class Journal(private val dir: File, private val limit: Int = 64 * 1024, private val now: () -> Long = System::currentTimeMillis) {
    private val newer = File(dir, "log.txt"); private val older = File(dir, "log.old.txt")
    private val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT)

    @Synchronized fun add(text: String) = quietly {
        dir.mkdirs(); val line = "${time.format(now())} ${anonymous(text)}\n".toByteArray()
        if (newer.length() + line.size > limit) { older.delete(); newer.renameTo(older) }
        newer.appendBytes(line)
    }
    @Synchronized fun read(): String { var t = ""; quietly { t = listOf(older, newer).filter { it.exists() }.joinToString("") { it.readText() } }; return t }
    @Synchronized fun clean() = quietly { for (f in listOf(older, newer)) if (f.exists() && now() - f.lastModified() > TimeUnit.DAYS.toMillis(14)) f.delete() }

    private fun quietly(work: () -> Unit) { try { work() } catch (_: IOException) { } }

    companion object {
        private val PAD = Regex("\\b([0-9a-f]{4}:[0-9a-f]{4}):\\S+")
        /** Leaves out the address of a gamepad, which would identify it. */
        fun anonymous(text: String) = text.replace(PAD, "$1")
    }
}
