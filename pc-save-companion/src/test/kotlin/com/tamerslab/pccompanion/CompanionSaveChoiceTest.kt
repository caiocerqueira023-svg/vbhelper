package com.tamerslab.pccompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class CompanionSaveChoiceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun blankAcceptsDetectedFolders() {
        val detected = listOf(temporary.newFolder("one").toPath(), temporary.newFolder("two").toPath())
        assertEquals(detected, CompanionSaveChoice.resolve(detected, ""))
        assertEquals(detected, CompanionSaveChoice.resolve(detected, null))
        assertNull(CompanionSaveChoice.resolve(emptyList(), ""))
    }

    @Test fun numberSelectsOneDetectedFolder() {
        val first = temporary.newFolder("one").toPath()
        val second = temporary.newFolder("two").toPath()
        assertEquals(listOf(second), CompanionSaveChoice.resolve(listOf(first, second), "2"))
        assertNull(CompanionSaveChoice.resolve(listOf(first), "9"))
    }

    @Test fun pastedFolderOrFileUsesTheSaveFolder() {
        val folder = temporary.newFolder("saves").toPath()
        val file = folder.resolve("0001.bin")
        Files.write(file, byteArrayOf(1))
        assertEquals(listOf(folder), CompanionSaveChoice.resolve(emptyList(), folder.toString()))
        assertEquals(listOf(folder), CompanionSaveChoice.resolve(emptyList(), "\"${file}\""))
        assertNull(CompanionSaveChoice.resolve(emptyList(), "C:/not-a-real-tamers-lab-folder"))
    }
}
