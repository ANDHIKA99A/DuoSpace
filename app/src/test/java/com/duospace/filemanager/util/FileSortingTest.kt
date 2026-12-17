package com.duospace.filemanager.util

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.SortField
import com.duospace.filemanager.domain.model.SortOption
import org.junit.Assert.assertEquals
import org.junit.Test

class FileSortingTest {
    private fun item(name: String, dir: Boolean = false, size: Long = 0, date: Long = 0) = FileItem(
        uri = "content://x/$name", treeUri = "content://x", documentId = name, name = name, isDirectory = dir,
        size = size, lastModified = date, mimeType = "", canWrite = true, canDelete = true, canRename = true, canMove = true,
    )

    private val items = listOf(
        item("b.txt", size = 10, date = 3), item("A.txt", size = 30, date = 1),
        item("zdir", dir = true, date = 2), item(".hidden", size = 5, date = 4),
    )

    @Test fun `name ascending with folders first, case insensitive`() = assertEquals(
        listOf("zdir", ".hidden", "A.txt", "b.txt"),
        FileSorting.sort(items, SortOption(SortField.NAME, true), foldersFirst = true).map { it.name },
    )

    @Test fun `size descending without folders first`() = assertEquals(
        listOf("A.txt", "b.txt", ".hidden", "zdir"),
        FileSorting.sort(items, SortOption(SortField.SIZE, false), foldersFirst = false).map { it.name },
    )

    @Test fun `date ascending`() = assertEquals(
        listOf("A.txt", "zdir", "b.txt", ".hidden"),
        FileSorting.sort(items, SortOption(SortField.DATE, true), foldersFirst = false).map { it.name },
    )

    @Test fun `hidden files filtered`() = assertEquals(3, FileSorting.filter(items, showHidden = false).size)
}
