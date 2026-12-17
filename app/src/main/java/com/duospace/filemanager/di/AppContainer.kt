package com.duospace.filemanager.di

import android.content.Context
import com.duospace.filemanager.data.preferences.SettingsRepository
import com.duospace.filemanager.data.repository.FileBrowserRepository
import com.duospace.filemanager.data.shizuku.ShizukuManager
import com.duospace.filemanager.data.open.FileOpener
import com.duospace.filemanager.data.storage.ArchiveDocumentStorage
import com.duospace.filemanager.data.storage.RoutingDocumentStorage
import com.duospace.filemanager.data.storage.safSeekableSource
import java.io.File
import com.duospace.filemanager.data.storage.SafDocumentStorage
import com.duospace.filemanager.data.storage.ShizukuDocumentStorage
import com.duospace.filemanager.operations.FileClipboard
import com.duospace.filemanager.operations.FileOperationService
import com.duospace.filemanager.operations.OperationController
import com.duospace.filemanager.share.LaptopShareController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container; one instance per process, owned by [com.duospace.filemanager.DuoSpaceApp]. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val shizukuManager = ShizukuManager(appContext)
    private val safStorage = SafDocumentStorage(appContext)
    private val shellStorage = ShizukuDocumentStorage(shizukuManager)
    val archiveStorage = ArchiveDocumentStorage(
        cacheDir = File(appContext.cacheDir, "archives"),
        openSeekable = safSeekableSource(appContext),
        source = { this.storage },
    )
    val storage: RoutingDocumentStorage = RoutingDocumentStorage(safStorage, shellStorage, archiveStorage)
    val browserRepository = FileBrowserRepository(appContext, safStorage, storage, shellStorage, archiveStorage)
    val fileOpener = FileOpener(appContext, storage)
    val settingsRepository = SettingsRepository(appContext)
    val clipboard = FileClipboard()
    val operationController = OperationController(
        storage = storage,
        clipboard = clipboard,
        scope = applicationScope,
        onStarted = { FileOperationService.start(appContext) },
    )
    val laptopShare = LaptopShareController(appContext, storage, browserRepository, shizukuManager, applicationScope)
}
