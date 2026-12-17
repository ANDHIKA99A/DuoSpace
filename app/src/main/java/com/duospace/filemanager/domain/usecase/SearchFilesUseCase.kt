package com.duospace.filemanager.domain.usecase

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** One match. [folders] leads from the searched folder (exclusive) to the match's parent (inclusive). */
data class SearchHit(val item: FileItem, val folders: List<FileItem>) {
    /** "files/dragon2017" style location relative to the searched folder; empty when directly inside it. */
    val location: String get() = folders.joinToString("/") { it.name }
}

data class SearchProgress(
    val hits: List<SearchHit>,
    val scannedFolders: Int,
    /** Folders that could not be listed (no access, removed meanwhile); the search goes on without them. */
    val skippedFolders: Int,
    val done: Boolean,
    /** Stopped early at [SearchFilesUseCase.MAX_RESULTS] or [SearchFilesUseCase.MAX_FOLDERS]. */
    val truncated: Boolean,
)

/**
 * Finds files and folders whose name contains [query] (case-insensitive) anywhere below a folder,
 * breadth first so nearby matches show up first. Works on any [DocumentStorage] (SAF or Shizuku)
 * because it only uses listChildren. Blocking listing calls: collect on an IO dispatcher.
 * Cancelling the collector stops the walk between folders.
 */
class SearchFilesUseCase(private val storage: DocumentStorage) {

    operator fun invoke(root: FileItem, query: String, showHidden: Boolean): Flow<SearchProgress> = flow {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            emit(SearchProgress(emptyList(), 0, 0, done = true, truncated = false))
            return@flow
        }
        val hits = ArrayList<SearchHit>()
        val queue = ArrayDeque<Pair<FileItem, List<FileItem>>>()
        queue.addLast(root to emptyList())
        var scanned = 0
        var skipped = 0
        var truncated = false
        var lastEmit = 0L

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (scanned >= MAX_FOLDERS) {
                truncated = true
                break
            }
            val (dir, chain) = queue.removeFirst()
            val children = try {
                storage.listChildren(dir)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                skipped++
                null
            }
            scanned++
            if (children != null) {
                for (child in children.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))) {
                    if (!showHidden && child.isHidden) continue
                    if (child.name.lowercase().contains(needle)) {
                        hits += SearchHit(child, chain)
                        if (hits.size >= MAX_RESULTS) {
                            truncated = true
                            break
                        }
                    }
                    if (child.isDirectory && chain.size < MAX_DEPTH) queue.addLast(child to chain + child)
                }
            }
            if (truncated) break
            // Keep the list moving on screen without flooding the UI with one update per folder.
            val now = System.nanoTime()
            if (now - lastEmit > EMIT_INTERVAL_NS) {
                lastEmit = now
                emit(SearchProgress(hits.toList(), scanned, skipped, done = false, truncated = false))
            }
        }
        emit(SearchProgress(hits.toList(), scanned, skipped, done = true, truncated = truncated))
    }

    companion object {
        const val MAX_RESULTS = 500
        const val MAX_FOLDERS = 20_000
        /** Guards against link loops; real storage trees are far shallower. */
        const val MAX_DEPTH = 32
        private const val EMIT_INTERVAL_NS = 150_000_000L
    }
}
