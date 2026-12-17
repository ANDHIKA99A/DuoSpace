package com.duospace.filemanager.domain.usecase

import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.ArchivePaths

/** Checks a paste request before any byte is written. Returns an error message, or null if OK. */
class ValidateTransferUseCase(private val storage: DocumentStorage) {

    operator fun invoke(request: TransferRequest): String? {
        val destination = request.destination
        if (request.items.isEmpty()) return "Belum ada item yang disiapkan. Pilih item lalu tekan Salin atau Pindah."
        if (!destination.isDirectory) return "Tujuan bukan folder."
        if (ArchivePaths.isArchive(destination.uri)) {
            return "Tidak bisa menempel ke dalam arsip ZIP. Buka folder biasa di panel Tujuan."
        }
        if (!destination.canWrite) {
            return "Folder tujuan \"${destination.name}\" tidak mengizinkan penulisan. " +
                "Pilih folder lain atau berikan ulang akses folder dengan izin tulis."
        }

        for (item in request.items) {
            if (!item.isDirectory) continue
            val insidePath = request.destinationPath.any { it.isSameDocument(item) }
            val inside = insidePath || item.isSameDocument(destination) ||
                runCatching { storage.isSameOrDescendant(item, destination) }.getOrDefault(false)
            if (inside) {
                return "Folder \"${item.name}\" tidak dapat ditempel ke dalam dirinya sendiri atau subfoldernya."
            }
        }

        if (request.mode == TransferMode.MOVE) {
            if (request.sourceParent.isSameDocument(destination)) {
                return "Item sudah berada di folder tujuan. Buka folder lain di panel Tujuan."
            }
            val locked = request.items.firstOrNull { !it.canDelete && !it.canMove }
            if (locked != null) {
                return "\"${locked.name}\" tidak dapat dipindahkan karena lokasi sumber tidak mengizinkan penghapusan. Gunakan Salin."
            }
        }
        return null
    }
}
