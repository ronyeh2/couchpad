package io.github.ronyeh2.couchpad

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JournalTest {
    @get:Rule val folder = TemporaryFolder()
    private var time = 1_800_000_000_000
    private fun journal() = Journal(File(folder.root, "log"), limit = 1000) { time }
    private fun size() = folder.root.walk().filter { it.isFile }.sumOf { it.length() }

    @Test fun keepsWhatWasWrittenInOrder() { journal().add("one"); val j = journal(); j.add("two"); val t = j.read(); assertTrue(t, Regex("\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} one\n.* two\n").matches(t)) }
    @Test fun neverGrowsPastItsLimit() {
        val j = journal(); for (i in 1..500) { j.add("line number $i"); assertTrue(size() <= 2100) }
        assertTrue(j.read().endsWith("line number 500\n")); assertTrue(j.read().contains("line number 480")); assertFalse(j.read().contains("line number 1\n"))
    }
    @Test fun forgetsAfterTwoWeeks() {
        journal().add("old"); folder.root.walk().filter { it.isFile }.forEach { it.setLastModified(time) }
        time += 13 * 86_400_000L; journal().apply { clean(); assertTrue(read().contains("old")) }
        time += 2 * 86_400_000L; journal().apply { clean(); assertEquals("", read()) }; assertEquals(0, size())
    }
    /** The address of a Bluetooth gamepad identifies it, and with it the person. */
    @Test fun leavesOutGamepadAddresses() {
        val j = journal(); j.add("pad 045e:028e:aa:bb:cc:dd:ee:ff Xbox pad"); j.add("player 1 045e:028e:usb-3530000.xhci-2/input0"); val t = j.read()
        assertTrue(t, t.contains("pad 045e:028e Xbox pad\n")); assertTrue(t, t.contains("player 1 045e:028e\n")); assertFalse(t.contains("aa:bb")); assertFalse(t.contains("xhci"))
    }
    @Test fun aFullDiskIsNoProblem() { val blocked = File(folder.root, "file").apply { writeText("") }; Journal(File(blocked, "log"), 1000) { time }.apply { add("x"); clean(); assertEquals("", read()) } }
}
