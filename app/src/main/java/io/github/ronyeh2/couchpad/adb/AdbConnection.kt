package io.github.ronyeh2.couchpad.adb

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class AdbException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { /** network debugging is off */ OFF, /** not approved on the screen */ REFUSED, /** asked, but Android showed no window to approve it in */ UNSEEN, /** the connection ended */ LOST }
}

/** A connection to the adb daemon of this device. */
class AdbConnection private constructor(private val socket: Socket, private val maxData: Int) : Closeable {
    private val out = socket.getOutputStream()
    private val streams = ConcurrentHashMap<Int, AdbStream>()
    private val ids = AtomicInteger(1)
    val isOpen get() = !socket.isClosed

    init { thread(isDaemon = true, name = "adb") { receive() } }

    /** Runs a service, such as "exec:ls". */
    fun open(service: String): AdbStream {
        val s = AdbStream(ids.getAndIncrement()); streams[s.id] = s
        send(AdbMessage.OPEN, s.id, 0, (service + "\u0000").toByteArray())
        if (!s.opened.await(OPEN_SECONDS, TimeUnit.SECONDS) || s.remote == 0) { streams.remove(s.id); throw AdbException(AdbException.Reason.LOST) }
        return s
    }

    private fun send(command: Int, a: Int, b: Int, data: ByteArray = ByteArray(0)) {
        try { synchronized(out) { AdbMessage(command, a, b, data).write(out) } } catch (e: IOException) { close(); throw AdbException(AdbException.Reason.LOST, e) }
    }

    private fun receive() {
        try {
            val input = socket.getInputStream()
            while (true) {
                val m = AdbMessage.read(input); val s = streams[m.arg1]
                when (m.command) {
                    AdbMessage.OKAY -> s?.let { it.remote = m.arg0; it.opened.countDown(); it.mayWrite.release() }
                    AdbMessage.WRTE -> if (s != null) { s.received.add(m.data); send(AdbMessage.OKAY, s.id, m.arg0) } else send(AdbMessage.CLSE, 0, m.arg0)
                    AdbMessage.CLSE -> s?.finish()
                }
            }
        } catch (_: IOException) { } finally { close() }
    }

    override fun close() { runCatching { socket.close() }; streams.values.toList().forEach { it.finish() } }

    inner class AdbStream(internal val id: Int) : Closeable {
        @Volatile internal var remote = 0
        @Volatile private var finished = false
        internal val opened = CountDownLatch(1)
        private val ended = CountDownLatch(1)
        internal val mayWrite = Semaphore(0)
        internal val received = LinkedBlockingQueue<ByteArray>()

        val input: InputStream = object : InputStream() {
            private var now = ByteArray(0); private var at = 0
            override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (at == now.size) { val next = received.take(); if (next === END) { received.add(END); return -1 }; now = next; at = 0 }
                val n = minOf(len, now.size - at); now.copyInto(b, off, at, at + n); at += n; return n
            }
        }
        val output: OutputStream = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()))
            override fun write(b: ByteArray, off: Int, len: Int) {
                var at = off
                while (at < off + len) {
                    val n = minOf(maxData, off + len - at); mayWrite.acquire()   // one message at a time, as the protocol asks
                    if (finished) { mayWrite.release(); throw AdbException(AdbException.Reason.LOST) }
                    send(AdbMessage.WRTE, id, remote, b.copyOfRange(at, at + n)); at += n
                }
            }
        }

        internal fun finish() { if (finished) return; finished = true; streams.remove(id); opened.countDown(); received.add(END); mayWrite.release(); ended.countDown() }
        /** Sends [last] and waits for the service to end by itself. One that is only closed lives on for about a second. */
        fun endWith(last: String, waitMs: Long) { thread { runCatching { output.write(last.toByteArray()) } }; if (!ended.await(waitMs, TimeUnit.MILLISECONDS)) close() }
        override fun close() { if (!finished) { runCatching { send(AdbMessage.CLSE, id, remote) }; finish() } }
    }

    companion object {
        private val END = ByteArray(0)
        private const val OPEN_SECONDS = 10L
        private const val REPLY_MS = 3000
        private const val TOKEN_SIZE = 20

        /** Logs in. [onApproval] is called when the person has to approve this app on the screen, for which they get [timeoutMs]. With 0 nobody is asked. Closing what [onStart] receives gives up. */
        fun connect(host: String, port: Int, key: AdbKey, timeoutMs: Int, onStart: (Closeable) -> Unit = {}, onApproval: () -> Unit): AdbConnection {
            val socket = Socket(); onStart(socket); var tries = 0
            try {
                try { socket.connect(InetSocketAddress(host, port), REPLY_MS) } catch (e: IOException) { throw AdbException(AdbException.Reason.OFF, e) }
                socket.tcpNoDelay = true; socket.soTimeout = REPLY_MS; val input = socket.getInputStream(); val out = socket.getOutputStream()
                AdbMessage(AdbMessage.CNXN, 0x01000000, 1 shl 18, "host::couchpad\u0000".toByteArray()).write(out)
                while (true) {
                    val m = AdbMessage.read(input)
                    if (m.command == AdbMessage.CNXN) { socket.soTimeout = 0; return AdbConnection(socket, m.arg1.coerceIn(1, 1 shl 18)) }
                    if (m.command != AdbMessage.AUTH || m.arg0 != 1 || m.data.size != TOKEN_SIZE) throw IOException("unexpected reply")
                    when (tries++) {
                        0 -> AdbMessage(AdbMessage.AUTH, 2, 0, key.sign(m.data)).write(out)
                        1 -> { if (timeoutMs == 0) throw AdbException(AdbException.Reason.REFUSED); onApproval(); socket.soTimeout = timeoutMs; AdbMessage(AdbMessage.AUTH, 3, 0, (key.publicKey + "\u0000").toByteArray()).write(out) }
                        else -> throw AdbException(AdbException.Reason.REFUSED)
                    }
                }
            } catch (e: Exception) {
                runCatching { socket.close() }
                throw when (e) { is AdbException -> e; is SocketTimeoutException -> AdbException(AdbException.Reason.REFUSED, e); else -> if (tries > 1) AdbException(AdbException.Reason.REFUSED, e) else AdbException(AdbException.Reason.LOST, e) }
            }
        }
    }
}
