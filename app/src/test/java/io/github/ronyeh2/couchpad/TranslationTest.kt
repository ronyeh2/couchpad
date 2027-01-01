package io.github.ronyeh2.couchpad

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TranslationTest {
    private class Text(val value: String, val translatable: Boolean)
    private fun strings(folder: String): Map<String, Text> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }.associate { it.getAttribute("name") to Text(it.textContent, it.getAttribute("translatable") != "false") }
    }
    private fun arguments(s: String) = Regex("%\\d\\$[sd]").findAll(s).map { it.value }.toSortedSet()
    private val english = strings("values"); private val hebrew = strings("values-iw")

    @Test fun everythingIsInHebrew() = assertEquals(english.filterValues { it.translatable }.keys, hebrew.keys)
    @Test fun hebrewIsHebrew() = hebrew.forEach { (name, t) -> assertTrue(name, t.value.any { it in 'א'..'ת' }) }
    @Test fun argumentsAreKept() = hebrew.forEach { (name, t) -> assertEquals(name, arguments(english.getValue(name).value), arguments(t.value)) }
    /** Android takes the direction of a line from its first letter, so a line that starts with a Latin word needs a right-to-left mark. */
    @Test fun hebrewLinesRunRightToLeft() = hebrew.forEach { (name, t) -> t.value.split("\\n").filter { it.isNotEmpty() }.forEach { line -> assertTrue("$name: $line", line.first { it == '\u200F' || it.isLetter() } in "\u200F" + ('א'..'ת').joinToString("")) } }
    /** A name such as "Drive Ahead!" would otherwise lose its "!" to the other end of a Hebrew line. */
    @Test fun namesInHebrewTextAreKeptApart() = hebrew.forEach { (name, t) -> Regex("(.?)%\\d\\\$s(.?)").findAll(t.value).forEach { assertEquals(name, "\u2068" to "\u2069", it.groupValues[1] to it.groupValues[2]) } }
}
