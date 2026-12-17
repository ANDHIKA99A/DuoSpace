package com.duospace.filemanager.domain.usecase

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.FileSorting

class ListDirectoryUseCase(private val storage: DocumentStorage) {
    /** Blocking; call from an IO dispatcher. */
    operator fun invoke(
        directory: FileItem,
        sort: SortOption,
        showHidden: Boolean,
        foldersFirst: Boolean,
    ): List<FileItem> {
        val children = storage.listChildren(directory)
        return FileSorting.sort(FileSorting.filter(children, showHidden), sort, foldersFirst)
    }
}
