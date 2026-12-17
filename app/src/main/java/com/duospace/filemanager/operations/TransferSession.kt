package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.OperationError
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest

data class Totals(val files: Int = 0, val bytes: Long = 0, val folders: Int = 0) {
    operator fun plus(other: Totals) = Totals(files + other.files, bytes + other.bytes, folders + other.folders)
}

class TransferStats {
    var filesTransferred = 0
    var foldersCreated = 0
    var skipped = 0
    var replaced = 0
    var renamed = 0
    var nativeMoves = 0
    var bytesTransferred = 0L
    val errors = mutableListOf<OperationError>()
}

/** Where a paste spent its time, for the log line that helps find what is slow. */
class PerfTimes {
    var scanNs = 0L
    var waitNs = 0L
    var listNs = 0L
    var createNs = 0L
    var readNs = 0L
    var writeNs = 0L
    var verifyNs = 0L
    var placeNs = 0L

    fun summary(): String {
        fun ms(ns: Long) = ns / 1_000_000
        return "scan=${ms(scanNs)} wait=${ms(waitNs)} list=${ms(listNs)} create=${ms(createNs)} " +
            "read=${ms(readNs)} write=${ms(writeNs)} verify=${ms(verifyNs)} place=${ms(placeNs)}"
    }
}

/** Mutable state of one running paste. Only touched by the operation's coroutine. */
class TransferSession(val request: TransferRequest) {
    val stats = TransferStats()
    val perf = PerfTimes()
    /** Top-level items with fresh metadata (set by CopyManager.prepare). */
    var items: List<FileItem> = request.items
    var totals = Totals()
    val dirTotals = HashMap<String, Totals>()
    val childrenCache = HashMap<String, List<FileItem>>()
    var cachedEntries = 0
    val visitedDirs = HashSet<String>()

    val mode: TransferMode get() = request.mode
    val verifyChecksum: Boolean get() = request.verifyChecksum || request.mode == TransferMode.MOVE

    fun totalsOf(item: FileItem): Totals =
        if (item.isDirectory) dirTotals[item.uri] ?: Totals(folders = 1)
        else Totals(files = 1, bytes = item.size.coerceAtLeast(0))
}

/** Children of a destination folder by case-insensitive name. */
class DirIndex private constructor(private val map: MutableMap<String, FileItem>) {
    fun get(name: String): FileItem? = map[name.lowercase()]
    fun put(item: FileItem) {
        map[item.name.lowercase()] = item
    }
    fun remove(name: String) {
        map.remove(name.lowercase())
    }
    fun names(): List<String> = map.values.map { it.name }

    companion object {
        fun empty() = DirIndex(HashMap())
        fun of(items: List<FileItem>) = DirIndex(items.associateByTo(HashMap()) { it.name.lowercase() })
    }
}
