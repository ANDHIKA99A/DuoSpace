package com.duospace.filemanager.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FileNameUtilsTest {
    @Test fun `free name is kept`() = assertEquals("a.txt", FileNameUtils.uniqueName("a.txt", listOf("b.txt"), false))

    @Test fun `numbers before the extension`() =
        assertEquals("a (1).txt", FileNameUtils.uniqueName("a.txt", listOf("a.txt"), false))

    @Test fun `skips taken numbers and is case insensitive`() =
        assertEquals("A (3).TXT", FileNameUtils.uniqueName("A.TXT", listOf("a.txt", "a (1).txt", "A (2).TXT"), false))

    @Test fun `does not stack suffixes`() =
        assertEquals("a (2).txt", FileNameUtils.uniqueName("a (1).txt", listOf("a.txt", "a (1).txt"), false))

    @Test fun `folders keep dots in their name`() =
        assertEquals("v1.2 (1)", FileNameUtils.uniqueName("v1.2", listOf("v1.2"), true))

    @Test fun `hidden files have no extension`() =
        assertEquals(".nomedia (1)", FileNameUtils.uniqueName(".nomedia", listOf(".nomedia"), false))

    @Test fun `validates new names`() {
        assertNotNull(FileNameUtils.validateNewName("", emptyList()))
        assertNotNull(FileNameUtils.validateNewName("a/b", emptyList()))
        assertNotNull(FileNameUtils.validateNewName("..", emptyList()))
        assertNotNull(FileNameUtils.validateNewName("Game", listOf("game")))
        assertNull(FileNameUtils.validateNewName("Game", listOf("Other")))
    }
}
