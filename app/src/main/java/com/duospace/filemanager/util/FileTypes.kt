package com.duospace.filemanager.util

import com.duospace.filemanager.domain.model.FileItem

enum class FileCategory { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, PDF, ARCHIVE, APK, CODE, TEXT, OTHER }

object FileTypes {
    private val IMAGE = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "tga", "dds", "ktx")
    private val VIDEO = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "flv")
    private val AUDIO = setOf("mp3", "wav", "ogg", "flac", "aac", "m4a", "opus", "mid", "wma")
    private val ARCHIVE = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "obb", "pak")
    private val DOCUMENT = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub")
    private val CODE = setOf("json", "xml", "html", "htm", "js", "kt", "java", "py", "c", "cpp", "h", "lua", "sh", "yml", "yaml", "toml", "css")
    private val TEXT = setOf("txt", "md", "log", "ini", "cfg", "conf", "csv", "properties")

    fun categorize(item: FileItem): FileCategory {
        if (item.isDirectory) return FileCategory.FOLDER
        val ext = item.extension
        val mime = item.mimeType
        return when {
            ext == "apk" || mime == "application/vnd.android.package-archive" -> FileCategory.APK
            ext == "pdf" || mime == "application/pdf" -> FileCategory.PDF
            ext in IMAGE || mime.startsWith("image/") -> FileCategory.IMAGE
            ext in VIDEO || mime.startsWith("video/") -> FileCategory.VIDEO
            ext in AUDIO || mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in ARCHIVE -> FileCategory.ARCHIVE
            ext in DOCUMENT -> FileCategory.DOCUMENT
            ext in CODE -> FileCategory.CODE
            ext in TEXT || mime.startsWith("text/") -> FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }
}
