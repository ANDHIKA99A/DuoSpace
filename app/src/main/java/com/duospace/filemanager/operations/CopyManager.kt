package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictInfo
import com.duospace.filemanager.domain.model.ConflictResolution
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.OperationError
import com.duospace.filemanager.domain.model.OperationPhase
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.FileNameUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.FileOutputStream
import java.util.zip.CRC32

/**
 * Recursive copy engine. In MOVE mode it is also the safe fallback for moves the provider
 * cannot do natively: each source file is deleted only after its copy has been verified,
 * and a source folder only once everything inside it was transferred.
 */
class CopyManager(
    private val storage: DocumentStorage,
    private val conflicts: ConflictManager,
    private val progress: ProgressManager,
) {

    /** Scans the selection (counts files and bytes) and checks free space before writing. */
    suspend fun prepare(session: TransferSession) {
        val started = System.nanoTime()
        try {
            prepareInner(session)
        } finally {
            session.perf.scanNs += System.nanoTime() - started
        }
    }

    private suspend fun prepareInner(session: TransferSession) {
        progress.setPhase(OperationPhase.SCANNING)
        // Clipboard entries may be stale (file edited or deleted since COPY was pressed).
        session.items = session.request.items.mapNotNull { item ->
            val fresh = try {
                storage.refresh(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                item // could not re-check; the transfer reports any real problem
            }
            if (fresh == null) {
                session.stats.errors += OperationError(item.name, "Item sumber sudah tidak ada (dihapus atau dipindahkan).")
            }
            fresh
        }
        val scanned = HashSet<String>()
        var total = Totals()
        for (item in session.items) {
            total += scan(item, session, depth = 0, scanned = scanned)
        }
        session.totals = total
        checkSpace(session)
        progress.setTotals(total.files, total.bytes)
    }

    private suspend fun scan(item: FileItem, session: TransferSession, depth: Int, scanned: MutableSet<String>): Totals {
        currentCoroutineContext().ensureActive()
        if (!item.isDirectory) return Totals(files = 1, bytes = item.size.coerceAtLeast(0))
        if (depth > MAX_DEPTH || !scanned.add(item.uri)) return Totals(folders = 1)
        progress.scanning(item.name)
        val children = try {
            storage.listChildren(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Reported with a proper message when the transfer reaches this folder.
            return Totals(folders = 1)
        }
        if (session.cachedEntries + children.size <= MAX_CACHED_ENTRIES) {
            session.childrenCache[item.uri] = children
            session.cachedEntries += children.size
        }
        var totals = Totals(folders = 1)
        for (child in children) totals += scan(child, session, depth + 1, scanned)
        session.dirTotals[item.uri] = totals
        return totals
    }

    private fun checkSpace(session: TransferSession) {
        val destination = session.request.destination
        if (session.mode == TransferMode.MOVE &&
            session.items.all { storage.isSameVolume(it, destination) }
        ) return // a same-volume move needs no extra space
        val available = runCatching { storage.availableBytes(destination) }.getOrNull() ?: return
        if (session.totals.bytes > available) {
            throw InsufficientSpaceException(session.totals.bytes, available)
        }
    }

    fun loadIndex(directory: FileItem): DirIndex = DirIndex.of(storage.listChildren(directory))

    /** COPY entry point. */
    suspend fun execute(session: TransferSession) {
        val destination = session.request.destination
        val index = loadIndex(destination)
        for (item in session.items) {
            currentCoroutineContext().ensureActive()
            transferItem(item, destination, index, session, item.name, depth = 0)
        }
    }

    /** @return true when the item (and everything inside it) reached the destination. */
    suspend fun transferItem(
        item: FileItem,
        destDir: FileItem,
        index: DirIndex,
        session: TransferSession,
        relPath: String,
        depth: Int,
    ): Boolean = if (item.isDirectory) {
        transferDirectory(item, destDir, index, session, relPath, depth)
    } else {
        transferFile(item, destDir, index, session, relPath)
    }

    // ---------------------------------------------------------------- files

    private suspend fun transferFile(
        src: FileItem,
        destDir: FileItem,
        index: DirIndex,
        session: TransferSession,
        relPath: String,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val existing = index.get(src.name)
        var targetName = src.name
        if (existing != null) {
            when (timed({ session.perf.waitNs += it }) { resolveConflict(src, existing, destDir) }) {
                ConflictResolution.SKIP -> {
                    session.stats.skipped++
                    progress.advance(1, src.size)
                    return false
                }
                ConflictResolution.RENAME -> {
                    targetName = FileNameUtils.uniqueName(src.name, index.names(), isDirectory = false)
                    session.stats.renamed++
                }
                ConflictResolution.REPLACE -> return replaceFile(src, existing, destDir, index, session, relPath)
            }
        }
        return writeNewFile(src, destDir, targetName, index, session, relPath)
    }

    private suspend fun writeNewFile(
        src: FileItem,
        destDir: FileItem,
        name: String,
        index: DirIndex,
        session: TransferSession,
        relPath: String,
    ): Boolean {
        progress.startFile(src.name)
        var target: FileItem? = null
        var written = 0L
        try {
            val created = timed({ session.perf.createNs += it }) { storage.createFile(destDir, name) }
            target = created
            val copied = copyBytes(src, created, truncate = false, session.perf) { n ->
                written += n
                progress.addBytes(n)
            }
            index.put(timed({ session.perf.verifyNs += it }) { verify(src, created, copied, session.verifyChecksum) })
            session.stats.filesTransferred++
            session.stats.bytesTransferred += copied.bytes
            progress.fileCompleted()
        } catch (e: Exception) {
            // Never leave a half-written file behind (also on cancel / storage full).
            target?.let { runCatching { storage.delete(it) } }
            progress.advance(1, src.size - written)
            handleFailure(e, relPath, session)
            return false
        }
        return if (session.mode == TransferMode.MOVE) deleteSource(src, relPath, session) else true
    }

    /**
     * Safe replace: write a temporary file next to the target, verify it, rename the old
     * file to a backup, rename the temp into place and only then delete the backup.
     * If any step fails the original file is restored (or kept untouched).
     */
    private suspend fun replaceFile(
        src: FileItem,
        existing: FileItem,
        destDir: FileItem,
        index: DirIndex,
        session: TransferSession,
        relPath: String,
    ): Boolean {
        progress.startFile(src.name)
        val tmpName = FileNameUtils.uniqueName(".${src.name}$TEMP_SUFFIX", index.names(), isDirectory = false)
        var tmp: FileItem? = null
        var keepTemp = false
        var written = 0L
        try {
            val created = timed({ session.perf.createNs += it }) { storage.createFile(destDir, tmpName) }
            tmp = created
            val copied = copyBytes(src, created, truncate = false, session.perf) { n ->
                written += n
                progress.addBytes(n)
            }
            val checked = timed({ session.perf.verifyNs += it }) { verify(src, created, copied, session.verifyChecksum) }

            val atomic = if (existing.isDirectory) null else timed({ session.perf.placeNs += it }) { storage.replaceWith(checked, existing) }
            val placed: FileItem
            if (atomic != null) {
                // One rename replaced the old file; nothing else to clean up.
                tmp = null
                placed = atomic
            } else if (existing.canRename && created.canRename) {
                val backupName = FileNameUtils.uniqueName(
                    "${existing.name}$BACKUP_SUFFIX", index.names() + tmpName, isDirectory = false,
                )
                val backup = storage.rename(existing, backupName)
                placed = try {
                    storage.rename(created, existing.name)
                } catch (e: Exception) {
                    runCatching { storage.rename(backup, existing.name) }
                    throw e
                }
                tmp = null
                runCatching { storage.delete(backup) }.onFailure {
                    session.stats.errors += OperationError(
                        relPath, "File lama tersimpan sebagai \"$backupName\" dan tidak dapat dihapus otomatis.",
                    )
                }
            } else {
                // Provider cannot rename: overwrite in place from the verified temp copy.
                // If this fails the new data is still in the temp file, so it is kept.
                keepTemp = true
                val rewritten = copyBytes(created, existing, truncate = true) {}
                val refreshed = storage.refresh(existing)
                if (refreshed != null && refreshed.size >= 0 && refreshed.size != rewritten.bytes) {
                    throw VerificationException("Ukuran file pengganti tidak cocok.")
                }
                keepTemp = false
                runCatching { storage.delete(created) }
                tmp = null
                placed = refreshed ?: existing
            }
            index.remove(existing.name)
            index.put(placed)
            session.stats.filesTransferred++
            session.stats.replaced++
            session.stats.bytesTransferred += copied.bytes
            progress.fileCompleted()
        } catch (e: Exception) {
            tmp?.let { t ->
                if (keepTemp) {
                    session.stats.errors += OperationError(relPath, "Data baru disimpan sementara sebagai \"${t.name}\".")
                } else {
                    runCatching { storage.delete(t) }
                }
            }
            progress.advance(1, src.size - written)
            handleFailure(e, relPath, session, prefix = "Gagal mengganti, file lama dipertahankan. ")
            return false
        }
        return if (session.mode == TransferMode.MOVE) deleteSource(src, relPath, session) else true
    }

    private class Copied(val bytes: Long, val crc: Long)

    private suspend fun copyBytes(
        src: FileItem,
        target: FileItem,
        truncate: Boolean,
        perf: PerfTimes? = null,
        onBytes: (Int) -> Unit,
    ): Copied {
        val crc = CRC32()
        var total = 0L
        var t = System.nanoTime()
        fun lap(add: (Long) -> Unit) {
            val now = System.nanoTime()
            add(now - t)
            t = now
        }
        storage.openInput(src).use { input ->
            perf?.let { p -> lap { p.readNs += it } }
            val out = storage.openOutput(target, truncate)
            perf?.let { p -> lap { p.writeNs += it } }
            out.use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    perf?.let { p -> lap { p.readNs += it } }
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    perf?.let { p -> lap { p.writeNs += it } }
                    crc.update(buffer, 0, read)
                    total += read
                    onBytes(read)
                }
                output.flush()
                if (output is FileOutputStream) runCatching { output.fd.sync() }
            }
            // Closing the output is where small Shizuku writes actually happen.
            perf?.let { p -> lap { p.writeNs += it } }
        }
        return Copied(total, crc.value)
    }

    /** @return the target as re-read after writing (its real size and date). */
    private suspend fun verify(src: FileItem, target: FileItem, copied: Copied, checksum: Boolean): FileItem {
        if (src.size >= 0 && copied.bytes != src.size) {
            throw VerificationException(
                "Ukuran salinan (${copied.bytes} B) berbeda dengan sumber (${src.size} B); file sumber mungkin berubah.",
            )
        }
        val refreshed = storage.refresh(target)
            ?: throw VerificationException("File hasil salinan tidak ditemukan setelah ditulis.")
        if (refreshed.size >= 0 && refreshed.size != copied.bytes) {
            throw VerificationException("Ukuran file di tujuan (${refreshed.size} B) tidak sesuai dengan data yang ditulis.")
        }
        if (checksum) {
            val crc = CRC32()
            storage.openInput(target).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    crc.update(buffer, 0, read)
                }
            }
            if (crc.value != copied.crc) throw VerificationException("Checksum file di tujuan tidak cocok dengan sumber.")
        }
        return refreshed
    }

    // -------------------------------------------------------------- folders

    private class DirTarget(val dir: FileItem, val index: DirIndex, val created: Boolean)

    private suspend fun transferDirectory(
        src: FileItem,
        destDir: FileItem,
        index: DirIndex,
        session: TransferSession,
        relPath: String,
        depth: Int,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        if (depth > MAX_DEPTH) {
            session.stats.errors += OperationError(relPath, "Struktur folder terlalu dalam (lebih dari $MAX_DEPTH tingkat).")
            skipSubtree(src, session)
            return false
        }
        if (!session.visitedDirs.add(src.uri)) return false // loop guard
        progress.startFile(src.name)

        // Read the source first: an unreadable folder must not leave an empty copy behind.
        val children = session.childrenCache.remove(src.uri) ?: try {
            storage.listChildren(src)
        } catch (e: Exception) {
            skipSubtree(src, session)
            handleFailure(e, relPath, session, prefix = "Folder sumber tidak dapat dibaca. ")
            return false
        }

        val target: DirTarget = try {
            val existing = index.get(src.name)
            if (existing == null) {
                DirTarget(storage.createDirectory(destDir, src.name), DirIndex.empty(), created = true)
            } else {
                when (timed({ session.perf.waitNs += it }) { resolveConflict(src, existing, destDir) }) {
                    ConflictResolution.SKIP -> {
                        session.stats.skipped++
                        skipSubtree(src, session)
                        return false
                    }
                    ConflictResolution.RENAME -> {
                        val newName = FileNameUtils.uniqueName(src.name, index.names(), isDirectory = true)
                        session.stats.renamed++
                        DirTarget(storage.createDirectory(destDir, newName), DirIndex.empty(), created = true)
                    }
                    // Folder "replace" merges into the existing folder; files inside are asked individually.
                    ConflictResolution.REPLACE -> DirTarget(existing, timed({ session.perf.listNs += it }) { loadIndex(existing) }, created = false)
                }
            }
        } catch (e: Exception) {
            skipSubtree(src, session)
            handleFailure(e, relPath, session, prefix = "Folder tujuan tidak dapat dibuat. ")
            return false
        }
        if (target.created) session.stats.foldersCreated++
        index.put(target.dir)

        var complete = true
        for (child in children) {
            currentCoroutineContext().ensureActive()
            val ok = transferItem(child, target.dir, target.index, session, "$relPath/${child.name}", depth + 1)
            if (!ok) complete = false
        }

        if (session.mode == TransferMode.MOVE && complete) {
            // Only an empty source folder is removed, so nothing that was skipped can be lost.
            val remaining = runCatching { storage.listChildren(src) }.getOrNull()
            complete = if (remaining != null && remaining.isEmpty()) {
                deleteSource(src, relPath, session)
            } else {
                session.stats.errors += OperationError(relPath, "Folder sumber tidak dihapus karena masih berisi item.")
                false
            }
        }
        return complete
    }

    private fun skipSubtree(src: FileItem, session: TransferSession) {
        val t = session.totalsOf(src)
        progress.advance(t.files, t.bytes)
    }

    // --------------------------------------------------------------- shared

    private inline fun <T> timed(add: (Long) -> Unit, block: () -> T): T {
        val started = System.nanoTime()
        try {
            return block()
        } finally {
            add(System.nanoTime() - started)
        }
    }

    private suspend fun resolveConflict(src: FileItem, existing: FileItem, destDir: FileItem): ConflictResolution {
        val info = ConflictInfo(
            name = src.name,
            destinationName = destDir.name,
            sourceIsDirectory = src.isDirectory,
            existingIsDirectory = existing.isDirectory,
            sourceSize = src.size,
            existingSize = existing.size,
            sourceModified = src.lastModified,
            existingModified = existing.lastModified,
            isSameItem = src.isSameDocument(existing),
        )
        return conflicts.resolve(info) { waiting ->
            progress.setPhase(if (waiting) OperationPhase.WAITING_FOR_USER else OperationPhase.TRANSFERRING)
        }
    }

    private fun deleteSource(src: FileItem, relPath: String, session: TransferSession): Boolean =
        try {
            storage.delete(src)
            true
        } catch (e: Exception) {
            session.stats.errors += OperationError(
                relPath, "Sudah disalin ke tujuan, tetapi sumber tidak dapat dihapus: ${ErrorMessages.describe(e)}",
            )
            false
        }

    /** Rethrows cancellation and "storage full" (which abort everything); records the rest. */
    private fun handleFailure(e: Exception, relPath: String, session: TransferSession, prefix: String = "") {
        if (e is CancellationException) throw e
        if (ErrorMessages.isStorageFull(e)) throw (e as? StorageFullException ?: StorageFullException(e))
        session.stats.errors += OperationError(relPath, prefix + ErrorMessages.describe(e))
    }

    companion object {
        const val BUFFER_SIZE = 256 * 1024
        const val MAX_DEPTH = 128
        const val MAX_CACHED_ENTRIES = 50_000
        const val TEMP_SUFFIX = ".duospace-tmp"
        const val BACKUP_SUFFIX = ".duospace-bak"
    }
}
