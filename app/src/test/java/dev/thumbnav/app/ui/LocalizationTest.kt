package dev.thumbnav.app.ui

import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LocalizationTest {
    private fun elements(path: String, tag: String): List<Element> {
        val input = requireNotNull(javaClass.getResourceAsStream("/$path")) { "Missing $path" }
        val doc = input.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val nodes = doc.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun strings(folder: String) = elements("$folder/strings.xml", "string")
        .associate { it.getAttribute("name") to it.textContent }

    private val english = strings("values")
    private val chinese = strings("values-b+zh+Hans")

    @Test
    fun appLanguageChoicesHaveMatchingLabels() {
        val locales = elements("xml/locales_config.xml", "locale").map { it.getAttribute("android:name") }
        assertEquals(listOf("en", "zh-Hans"), locales)
        assertEquals("ThumbNav", english["app_name"])
        assertEquals("小白点", chinese["app_name"])
    }

    @Test
    fun bothLanguagesCoverEveryStringAndFormatArgument() {
        assertEquals(english.keys, chinese.keys)
        val specifier = Regex("""%[0-9]+[$][a-zA-Z]""")
        fun arguments(value: String) = specifier.findAll(value).map { it.value }.sorted().toList()
        for ((key, value) in english) {
            val translation = chinese.getValue(key)
            assertTrue(key, value.isNotBlank() && translation.isNotBlank())
            assertFalse(key, value.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN })
            assertEquals(key, arguments(value), arguments(translation))
        }
    }

    @Test
    fun savedPositionFormatsTwoIndependentPercentages() {
        for (strings in listOf(english, chinese)) {
            val text = String.format(Locale.ROOT, strings.getValue("saved_position"), 90, 62)
            assertTrue(text, "90%" in text && "62%" in text)
        }
    }
}
