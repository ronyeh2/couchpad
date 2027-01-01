package io.github.ronyeh2.couchpad.adb

import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.net.Socket

class AdbConnectionTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var key: AdbKey
    private var asked = false
    @Before fun key() { key = AdbKey.load(folder.root) }
    private fun connect(d: FakeDevice, timeout: Int = 3000) = AdbConnection.connect("127.0.0.1", d.port, key, timeout) { asked = true }
    private fun reason(block: () -> Unit) = try { block(); null } catch (e: AdbException) { e.reason }

    @Test fun knownKeyLogsInWithoutAsking() { FakeDevice(key).use { d -> connect(d).use { assertFalse(asked); assertNull(d.offeredKey) } } }
    @Test fun newKeyIsOfferedForApproval() { FakeDevice(null).use { d -> connect(d).use { assertTrue(asked); assertEquals(key.publicKey, d.offeredKey) } } }
    @Test fun noApprovalIsReported() { FakeDevice(null, approves = false).use { d -> assertEquals(AdbException.Reason.REFUSED, reason { connect(d, 400) }) } }
    @Test fun lookingDoesNotAsk() { FakeDevice(null).use { d -> assertEquals(AdbException.Reason.REFUSED, reason { connect(d, 0) }); assertFalse(asked); assertNull(d.offeredKey) } }
    @Test(timeout = 4000) fun waitingCanBeGivenUp() { FakeDevice(null, approves = false).use { d ->
        var attempt: java.io.Closeable? = null; assertEquals(AdbException.Reason.REFUSED, reason { AdbConnection.connect("127.0.0.1", d.port, key, 60_000, { attempt = it }) { Thread { Thread.sleep(200); attempt!!.close() }.start() } })
    } }
    @Test fun closedPortIsReported() {
        Socket().use { held ->   // keeps the port to itself without listening on it
            held.bind(InetSocketAddress("127.0.0.1", 0))
            assertEquals(AdbException.Reason.OFF, reason { AdbConnection.connect("127.0.0.1", held.localPort, key, 500) {} })
        }
    }
    @Test fun dataGoesBothWays() {
        FakeDevice(key).use { d -> connect(d).use { c ->
            val s = c.open("echo"); val sent = ByteArray(10_000) { it.toByte() }
            s.output.write(sent); val got = ByteArray(sent.size); var n = 0
            while (n < got.size) { val k = s.input.read(got, n, got.size - n); assertTrue(k > 0); n += k }
            assertArrayEquals(sent, got); s.close()
        } }
    }
    @Test fun outputEndsWhenTheServiceEnds() { FakeDevice(key).use { d -> connect(d).use { c -> assertEquals("1\n2\n3\n", c.open("count").input.readBytes().decodeToString()) } } }
    @Test fun twoServicesAtOnce() { FakeDevice(key).use { d -> connect(d).use { c ->
        val a = c.open("echo"); val b = c.open("echo"); b.output.write("b".toByteArray()); a.output.write("a".toByteArray())
        assertEquals('a'.code, a.input.read()); assertEquals('b'.code, b.input.read())
    } } }
    @Test(timeout = 5000) fun endingWaitsForTheService() { FakeDevice(key).use { d -> connect(d).use { c ->
        val s = c.open("ends"); val t = System.nanoTime(); s.endWith("stop\n", 3000); val ms = (System.nanoTime() - t) / 1_000_000
        assertEquals("stop\n", d.received); assertTrue("$ms ms", ms in 250..2000); assertEquals(-1, s.input.read())
    } } }
    @Test(timeout = 5000) fun endingGivesUpOnAServiceThatStays() { FakeDevice(key).use { d -> connect(d).use { c -> val s = c.open("never"); s.endWith("stop\n", 300); assertEquals(-1, s.input.read()); assertTrue(c.isOpen) } } }
    /** Anything else listening on that port could otherwise have any text signed. */
    @Test fun onlyALoginTokenIsSigned() { FakeDevice(key, tokenSize = 32).use { d -> assertEquals(AdbException.Reason.LOST, reason { connect(d) }); assertFalse(d.signed) } }
    @Test fun unknownServiceIsReported() { FakeDevice(key).use { d -> connect(d).use { c -> assertEquals(AdbException.Reason.LOST, reason { c.open("what") }) } } }
    @Test(timeout = 5000) fun droppedConnectionEndsReaders() { FakeDevice(key).use { d -> connect(d).use { c -> assertEquals(-1, c.open("drop").input.read()); assertFalse(c.isOpen) } } }
}
