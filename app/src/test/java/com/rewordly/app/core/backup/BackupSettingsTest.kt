package com.rewordly.app.core.backup

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class BackupSettingsTest {
    @Test
    fun allBackupModes_includeRoomAndPortableSettingsOnly() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val legacy = parser.parse(File("src/main/res/xml/backup_rules.xml"))
        val modern = parser.parse(File("src/main/res/xml/data_extraction_rules.xml"))
        val modes = listOf(
            legacy.documentElement,
            modern.getElementsByTagName("cloud-backup").item(0) as Element,
            modern.getElementsByTagName("device-transfer").item(0) as Element,
        )
        for (mode in modes) {
            val includes = mode.getElementsByTagName("include")
            val paths = (0 until includes.length).map { index ->
                val rule = includes.item(index) as Element
                rule.getAttribute("domain") to rule.getAttribute("path")
            }
            assertEquals(
                mode.tagName,
                setOf("database" to ".", "file" to "datastore/settings.preferences_pb"),
                paths.toSet(),
            )
        }
    }

    @Test
    fun `backup is on until the user explicitly turns it off`() {
        assertTrue(BackupSettings.enabledOrDefault(null))
        assertTrue(BackupSettings.enabledOrDefault(true))
        assertFalse(BackupSettings.enabledOrDefault(false))
    }
}
