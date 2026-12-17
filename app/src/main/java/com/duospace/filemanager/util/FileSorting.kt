package com.duospace.filemanager.util

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.SortField
import com.duospace.filemanager.domain.model.SortOption

object FileSorting {
    private val nameComparator: Comparator<FileItem> =
        compareBy<FileItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

    fun sort(items: List<FileItem>, option: SortOption, foldersFirst: Boolean): List<FileItem> {
        val base: Comparator<FileItem> = when (option.field) {
            SortField.NAME -> nameComparator
            SortField.SIZE -> compareBy<FileItem> { it.size }.then(nameComparator)
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.then(nameComparator)
        }
        val directed = if (option.ascending) base else base.reversed()
        val comparator = if (foldersFirst) compareBy<FileItem> { !it.isDirectory }.then(directed) else directed
        return items.sortedWith(comparator)
    }

    fun filter(items: List<FileItem>, showHidden: Boolean): List<FileItem> =
        if (showHidden) items else items.filterNot { it.isHidden }
}
