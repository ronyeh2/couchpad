package io.github.ronyeh2.couchpad.adb

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AdbMessage(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray = ByteArray(0)) {
    fun write(out: OutputStream) {
        val b = ByteBuffer.allocate(HEADER + data.size).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(command).putInt(arg0).putInt(arg1).putInt(data.size).putInt(data.sumOf { it.toInt() and 255 }).putInt(command.inv()).put(data)
        out.write(b.array()); out.flush()
    }

    companion object {
        const val CNXN = 0x4e584e43; const val AUTH = 0x48545541; const val OPEN = 0x4e45504f
        const val OKAY = 0x59414b4f; const val CLSE = 0x45534c43; const val WRTE = 0x45545257
        private const val HEADER = 24; private const val MAX = 1 shl 20

        fun read(input: InputStream): AdbMessage {
            val d = DataInputStream(input); val h = ByteArray(HEADER); d.readFully(h)
            val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN); val command = b.getInt(0); val size = b.getInt(12)
            if (b.getInt(20) != command.inv() || size !in 0..MAX) throw IOException("not an adb message")
            return AdbMessage(command, b.getInt(4), b.getInt(8), ByteArray(size).also { d.readFully(it) })
        }
    }
}
