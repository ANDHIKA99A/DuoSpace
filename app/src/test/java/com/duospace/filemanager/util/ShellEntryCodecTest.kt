package com.duospace.filemanager.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellEntryCodecTest {
    @Test fun `round trips files and folders with odd names`() {
        val path = "/storage/emulated/0/Android/data/com.game/files/Data Mod (1)/a b.c.dat"
        val e = ShellEntryCodec.decode(ShellEntryCodec.encode(path, false, 1234, 99))
        assertEquals(path, e.path)
        assertEquals("a b.c.dat", e.name)
        assertEquals(1234L, e.size)
        assertEquals(99L, e.lastModified)
        val d = ShellEntryCodec.decode(ShellEntryCodec.encode("/storage/emulated/0/Android/obb", true, 4096, 5))
        assertTrue(d.isDirectory)
        assertEquals(-1L, d.size)
        assertEquals("obb", d.name)
    }

    @Test fun `shell uris`() {
        val uri = ShellPaths.uriOf("/storage/emulated/0/Download")
        assertTrue(ShellPaths.isShell(uri))
        assertEquals("/storage/emulated/0/Download", ShellPaths.pathOf(uri))
        assertEquals("shell", com.duospace.filemanager.domain.model.FileItem.authorityOf(uri))
    }
}
