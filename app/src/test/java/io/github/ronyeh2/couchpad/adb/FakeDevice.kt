package io.github.ronyeh2.couchpad.adb

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher
import kotlin.concurrent.thread

/** Just enough of an adb device to log in to, with services "echo", "count", "drop", "ends" and "never". */
class FakeDevice(private val approved: AdbKey?, private val approves: Boolean = true, private val tokenSize: Int = 20) : Closeable {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val port get() = server.localPort
    @Volatile var offeredKey: String? = null
    @Volatile var signed = false
    @Volatile var received = ""
    private val services = java.util.concurrent.ConcurrentHashMap<Int, String>()

    init { thread(isDaemon = true) { runCatching { while (true) serve(server.accept()) } } }

    private fun serve(s: java.net.Socket) = thread(isDaemon = true) {
        runCatching {
            val input = s.getInputStream(); val out = s.getOutputStream()
            fun send(command: Int, a: Int, b: Int, data: ByteArray = ByteArray(0)) = synchronized(out) { AdbMessage(command, a, b, data).write(out) }
            check(AdbMessage.read(input).command == AdbMessage.CNXN)
            val token = ByteArray(tokenSize) { (it * 7).toByte() }
            send(AdbMessage.AUTH, 1, 0, token)
            val reply = AdbMessage.read(input); signed = true; check(reply.command == AdbMessage.AUTH && reply.arg0 == 2)
            if (approved == null || !verifies(approved, token, reply.data)) {
                send(AdbMessage.AUTH, 1, 0, token)
                val key = AdbMessage.read(input); check(key.arg0 == 3); offeredKey = String(key.data).trimEnd('\u0000')
                if (!approves) { Thread.sleep(5000); return@runCatching }
            }
            send(AdbMessage.CNXN, 0x01000000, 4096, "device::fake\u0000".toByteArray())
            while (true) {
                val m = AdbMessage.read(input); val mine = m.arg0 + 100
                when (m.command) {
                    AdbMessage.OPEN -> when (String(m.data).trimEnd('\u0000').also { services[mine] = it }) {
                        "ends", "never" -> send(AdbMessage.OKAY, mine, m.arg0)
                        "echo" -> send(AdbMessage.OKAY, mine, m.arg0)
                        "count" -> { send(AdbMessage.OKAY, mine, m.arg0); thread(isDaemon = true) { for (i in 1..3) send(AdbMessage.WRTE, mine, m.arg0, "$i\n".toByteArray()); send(AdbMessage.CLSE, mine, m.arg0) } }
                        "drop" -> { send(AdbMessage.OKAY, mine, m.arg0); Thread.sleep(100); s.close() }
                        else -> send(AdbMessage.CLSE, 0, m.arg0)
                    }
                    AdbMessage.WRTE -> {
                        send(AdbMessage.OKAY, m.arg1, m.arg0)
                        when (services[m.arg1]) { "echo" -> send(AdbMessage.WRTE, m.arg1, m.arg0, m.data); "ends" -> { received += String(m.data); Thread.sleep(300); send(AdbMessage.CLSE, m.arg1, m.arg0) } }
                    }
                }
            }
        }
        s.close()
    }

    private fun verifies(key: AdbKey, token: ByteArray, signature: ByteArray): Boolean = runCatching {
        val public: PublicKey = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(key.modulus, java.math.BigInteger.valueOf(65537)))
        Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.DECRYPT_MODE, public) }.doFinal(signature).takeLast(20) == token.toList()
    }.getOrDefault(false)

    override fun close() = server.close()
}
