package com.duospace.filemanager.operations

import com.duospace.filemanager.data.storage.ArchiveException
import com.duospace.filemanager.util.Formatters
import java.io.FileNotFoundException
import java.io.IOException

/** The destination ran out of space mid-transfer. Aborts the whole operation. */
class StorageFullException(cause: Throwable? = null) : IOException("No space left on device", cause)

/** Detected before writing anything: the data will not fit. */
class InsufficientSpaceException(val required: Long, val available: Long) :
    IOException("Insufficient space: required $required, available $available")

/** The written copy does not match the source. */
class VerificationException(message: String) : IOException(message)

object ErrorMessages {
    fun isStorageFull(t: Throwable): Boolean {
        var current: Throwable? = t
        while (current != null) {
            if (current is StorageFullException) return true
            val msg = current.message.orEmpty()
            if (msg.contains("ENOSPC") || msg.contains("No space left", ignoreCase = true)) return true
            current = current.cause
        }
        return false
    }

    fun describe(t: Throwable): String = when {
        t is BackendUnavailableException -> t.message ?: "Penyimpanan tidak tersedia."
        isStorageFull(t) -> "Penyimpanan tujuan penuh."
        t is InsufficientSpaceException ->
            "Ruang penyimpanan tidak cukup. Dibutuhkan ${Formatters.size(t.required)}, tersedia ${Formatters.size(t.available)}."
        t is SecurityException ->
            "Izin akses ditolak. Berikan ulang akses folder melalui tombol pilih folder."
        t is FileNotFoundException ->
            "File atau folder tidak ditemukan atau tidak dapat dibuka" + (t.message?.let { " ($it)" } ?: "") + "."
        t is VerificationException -> t.message ?: "Verifikasi hasil salinan gagal."
        t is ArchiveException -> t.message ?: "Arsip ZIP tidak bisa dibaca."
        t is IOException -> "Kesalahan baca/tulis: ${t.message ?: t.javaClass.simpleName}"
        t is UnsupportedOperationException || t is IllegalArgumentException || t is IllegalStateException ->
            "Operasi ditolak oleh penyedia penyimpanan: ${t.message ?: t.javaClass.simpleName}"
        else -> t.message ?: t.javaClass.simpleName
    }
}

/** A storage backend (e.g. Shizuku) is not reachable right now; the message says what to do. */
class BackendUnavailableException(message: String) : IOException(message)
