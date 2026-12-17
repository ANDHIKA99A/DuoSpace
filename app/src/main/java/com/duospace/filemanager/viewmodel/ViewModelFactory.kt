package com.duospace.filemanager.viewmodel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.duospace.filemanager.DuoSpaceApp
import com.duospace.filemanager.di.AppContainer

private fun CreationExtras.container(): AppContainer = (this[APPLICATION_KEY] as DuoSpaceApp).container

val AppViewModelFactory: ViewModelProvider.Factory = viewModelFactory {
    initializer {
        val c = container()
        MainViewModel(c.clipboard, c.operationController, c.settingsRepository, c.browserRepository, c.shizukuManager, c.fileOpener)
    }
    initializer {
        val c = container()
        SourceViewModel(c.browserRepository, c.settingsRepository, c.operationController)
    }
    initializer {
        val c = container()
        DestinationViewModel(c.browserRepository, c.settingsRepository, c.operationController)
    }
    initializer {
        val c = container()
        SettingsViewModel(c.settingsRepository, c.browserRepository, c.shizukuManager)
    }
    initializer { LaptopShareViewModel(container().laptopShare) }
}
