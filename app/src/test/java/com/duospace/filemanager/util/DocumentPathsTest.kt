package com.duospace.filemanager.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentPathsTest {
    @Test fun `detects descendants of path-like ids`() {
        assertTrue(DocumentPaths.isSameOrDescendant("primary:Download/Data Mod", "primary:Download/Data Mod"))
        assertTrue(DocumentPaths.isSameOrDescendant("primary:Download/Data Mod", "primary:Download/Data Mod/config"))
        assertTrue(DocumentPaths.isSameOrDescendant("primary:", "primary:Documents"))
        assertFalse(DocumentPaths.isSameOrDescendant("primary:Download/Data Mod", "primary:Download/Data Mod 2"))
        assertFalse(DocumentPaths.isSameOrDescendant("primary:Download/Data Mod/config", "primary:Download/Data Mod"))
        assertFalse(DocumentPaths.isSameOrDescendant("primary:Documents", "1A2B-3C4D:Documents"))
    }

    @Test fun `describes locations`() {
        assertEquals("Penyimpanan internal / Download / Data Mod", DocumentPaths.describe("primary:Download/Data Mod"))
        assertEquals("Kartu SD (1A2B-3C4D) / Music", DocumentPaths.describe("1A2B-3C4D:Music"))
        assertEquals("Data Mod", DocumentPaths.lastSegment("primary:Download/Data Mod"))
        assertEquals("primary", DocumentPaths.volumeOf("primary:Download"))
    }
}
