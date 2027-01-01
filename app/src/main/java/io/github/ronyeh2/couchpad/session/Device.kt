package io.github.ronyeh2.couchpad.session

import android.content.Context
import io.github.ronyeh2.couchpad.App
import io.github.ronyeh2.couchpad.adb.AdbConnection
import io.github.ronyeh2.couchpad.adb.AdbException
import io.github.ronyeh2.couchpad.adb.AdbKey
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

data class Pad(val id: String, val name: String)

/** This TV, reached through its own network debugging. Everything here blocks, so call it from a background thread. */
object Device {
    private const val PORT = 5555
    private const val APPROVAL_MS = 60_000
    private var connection: AdbConnection? = null
    @Volatile private var attempt: Closeable? = null
    @Volatile private var asking = false
    @Volatile private var unseen = false

    /** With [askMs] 0 it only looks whether CouchPad is already approved, and never opens the approval window. */
    @Synchronized fun connect(context: Context, askMs: Int = APPROVAL_MS, onApproval: () -> Unit = {}): AdbConnection {
        connection?.takeIf { it.isOpen }?.let { return it }
        unseen = false
        try {
            val key = AdbKey.load(context.filesDir); App.note("login with ${if (key.isNew) "a new key" else "the key"} ${key.fingerprint}" + (key.problem?.let { ", the saved one was unusable: $it" } ?: ""))
            return AdbConnection.connect("127.0.0.1", PORT, key, askMs, { attempt = it }) { asking = true; onApproval() }.also { connection = it; App.note("logged in") }
        } catch (e: IOException) {
            throw (if (unseen) AdbException(AdbException.Reason.UNSEEN, e) else e as? AdbException ?: AdbException(AdbException.Reason.LOST, e)).also { App.note("not logged in: ${it.reason} ${e.cause ?: ""}") }
        } finally { asking = false }
    }
    /** Call when the approval window hasn't come up. Android shows one at a time, and skips this one while another is unanswered. */
    fun approvalUnseen() { if (asking) { unseen = true; giveUp() } }
    fun giveUp() { attempt?.let { a -> thread { a.close() } } }
    /** Call when the approval window has closed without an approval. */
    fun approvalClosed() { if (asking) giveUp() }
    fun helper(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libcouchpad.so").path
    fun run(context: Context, command: String): ByteArray = connect(context).open("exec:$command").use { it.input.readBytes() }
    fun pads(context: Context): List<Pad> = run(context, helper(context) + " pads").decodeToString().lines().mapNotNull(::pad)
    fun pad(line: String): Pad? = line.split(" ", limit = 3).takeIf { it.size == 3 && it[0] == "pad" }?.let { Pad(it[1], it[2]) }
}
