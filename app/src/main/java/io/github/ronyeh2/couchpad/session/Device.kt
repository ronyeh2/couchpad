package io.github.ronyeh2.couchpad.session

import android.content.Context
import io.github.ronyeh2.couchpad.adb.AdbConnection
import io.github.ronyeh2.couchpad.adb.AdbKey
import java.io.File

data class Pad(val id: String, val name: String)

/** This TV, reached through its own network debugging. Everything here blocks, so call it from a background thread. */
object Device {
    private const val PORT = 5555
    private const val APPROVAL_MS = 60_000
    private var connection: AdbConnection? = null

    /** With [askMs] 0 it only looks whether CouchPad is already approved, and never opens the approval window. */
    @Synchronized fun connect(context: Context, askMs: Int = APPROVAL_MS, onApproval: () -> Unit = {}): AdbConnection {
        connection?.takeIf { it.isOpen }?.let { return it }
        return AdbConnection.connect("127.0.0.1", PORT, AdbKey.load(context.filesDir), askMs, onApproval).also { connection = it }
    }
    fun helper(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libcouchpad.so").path
    fun run(context: Context, command: String): ByteArray = connect(context).open("exec:$command").use { it.input.readBytes() }
    fun pads(context: Context): List<Pad> = run(context, helper(context) + " pads").decodeToString().lines().mapNotNull(::pad)
    fun pad(line: String): Pad? = line.split(" ", limit = 3).takeIf { it.size == 3 && it[0] == "pad" }?.let { Pad(it[1], it[2]) }
}
