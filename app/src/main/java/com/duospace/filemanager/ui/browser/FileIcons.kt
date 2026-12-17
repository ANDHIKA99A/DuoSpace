package com.duospace.filemanager.ui.browser

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.ui.theme.TintApk
import com.duospace.filemanager.ui.theme.TintArchive
import com.duospace.filemanager.ui.theme.TintAudio
import com.duospace.filemanager.ui.theme.TintCode
import com.duospace.filemanager.ui.theme.TintDocument
import com.duospace.filemanager.ui.theme.TintImage
import com.duospace.filemanager.ui.theme.TintPdf
import com.duospace.filemanager.ui.theme.TintText
import com.duospace.filemanager.ui.theme.TintVideo
import com.duospace.filemanager.util.FileCategory
import com.duospace.filemanager.util.FileTypes

data class FileVisual(val icon: ImageVector, val tint: Color)

@Suppress("DEPRECATION") // TextSnippet: AutoMirrored variant is not needed for this glyph
fun fileVisual(item: FileItem): FileVisual = when (FileTypes.categorize(item)) {
    // Unspecified: drawn in the theme's onSurfaceVariant (see FileRow).
    FileCategory.FOLDER -> FileVisual(Icons.Outlined.Folder, Color.Unspecified)
    FileCategory.IMAGE -> FileVisual(Icons.Outlined.Image, TintImage)
    FileCategory.VIDEO -> FileVisual(Icons.Outlined.VideoFile, TintVideo)
    FileCategory.AUDIO -> FileVisual(Icons.Outlined.AudioFile, TintAudio)
    FileCategory.DOCUMENT -> FileVisual(Icons.Outlined.Description, TintDocument)
    FileCategory.PDF -> FileVisual(Icons.Outlined.PictureAsPdf, TintPdf)
    FileCategory.ARCHIVE -> FileVisual(Icons.Outlined.FolderZip, TintArchive)
    FileCategory.APK -> FileVisual(Icons.Outlined.Android, TintApk)
    FileCategory.CODE -> FileVisual(Icons.Outlined.Code, TintCode)
    FileCategory.TEXT -> FileVisual(Icons.Outlined.TextSnippet, TintText)
    FileCategory.OTHER -> FileVisual(Icons.AutoMirrored.Outlined.InsertDriveFile, TintText)
}
