package com.duospace.filemanager.data.storage

import android.content.Context
import android.net.Uri
import com.duospace.filemanager.domain.model.FileItem
import java.io.FileInputStream

/**
 * Random access to an archive picked through SAF: the provider's file descriptor is read in place,
 * so a large zip is not copied before its contents can be listed. Returns null when the item is
 * not a SAF document or the provider only streams (the archive is then copied to the cache).
 */
fun safSeekableSource(context: Context): (FileItem) -> SeekableSource? = { archive ->
    if (!archive.uri.startsWith("content://")) {
        null
    } else {
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(archive.uri), "r")
        if (pfd == null) {
            null
        } else {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            val seekable = runCatching { channel.size() >= 0 && channel.position(0) != null }.getOrDefault(false)
            if (seekable) {
                SeekableSource(channel) { pfd.close() }
            } else {
                runCatching { channel.close() }
                pfd.close()
                null
            }
        }
    }
}
