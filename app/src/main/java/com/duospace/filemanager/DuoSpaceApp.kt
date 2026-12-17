package com.duospace.filemanager

import android.app.Application
import com.duospace.filemanager.di.AppContainer
import com.duospace.filemanager.operations.FileOperationService

class DuoSpaceApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        FileOperationService.ensureChannel(this)
    }
}
