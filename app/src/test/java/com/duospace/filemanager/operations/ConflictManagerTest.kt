package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.ConflictInfo
import com.duospace.filemanager.domain.model.ConflictResolution
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ConflictManagerTest {
    private fun info(sameItem: Boolean = false, srcDir: Boolean = false, dstDir: Boolean = false) = ConflictInfo(
        name = "a", destinationName = "d", sourceIsDirectory = srcDir, existingIsDirectory = dstDir,
        sourceSize = 1, existingSize = 2, sourceModified = 0, existingModified = 0, isSameItem = sameItem,
    )

    @Test
    fun `replace all is remembered for later conflicts`() = runTest {
        val m = ConflictManager()
        val first = async { m.resolve(info()) }
        yield()
        m.respond(ConflictChoice.REPLACE_ALL)
        assertEquals(ConflictResolution.REPLACE, first.await())
        assertEquals(ConflictResolution.REPLACE, m.resolve(info()))
    }

    @Test
    fun `replace all still asks when a replace is impossible`() = runTest {
        val m = ConflictManager()
        val first = async { m.resolve(info()) }
        yield()
        m.respond(ConflictChoice.REPLACE_ALL)
        first.await()
        val second = async { m.resolve(info(srcDir = false, dstDir = true)) }
        yield()
        assertNotNull("must ask the user again", m.pending.value)
        m.respond(ConflictChoice.REPLACE)
        assertEquals("file vs folder falls back to rename", ConflictResolution.RENAME, second.await())
    }

    @Test
    fun `skip all is remembered`() = runTest {
        val m = ConflictManager()
        val first = async { m.resolve(info()) }
        yield()
        m.respond(ConflictChoice.SKIP_ALL)
        assertEquals(ConflictResolution.SKIP, first.await())
        assertEquals(ConflictResolution.SKIP, m.resolve(info(sameItem = true)))
    }
}
