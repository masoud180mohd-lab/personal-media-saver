package com.mediasaver.core.download.di

import com.mediasaver.core.domain.repository.DownloadRepository
import com.mediasaver.core.domain.repository.LibraryRepository
import com.mediasaver.core.domain.repository.StorageMaintenanceRepository
import com.mediasaver.core.domain.repository.VaultRepository
import com.mediasaver.core.domain.toolbox.MediaToolbox
import com.mediasaver.core.download.muxing.DefaultMuxingEngine
import com.mediasaver.core.download.muxing.MuxingEngine
import com.mediasaver.core.download.repository.DownloadRepositoryImpl
import com.mediasaver.core.download.repository.LibraryRepositoryImpl
import com.mediasaver.core.download.repository.StorageMaintenanceRepositoryImpl
import com.mediasaver.core.download.repository.VaultRepositoryImpl
import com.mediasaver.core.download.toolbox.DefaultMediaToolbox
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module binding dependencies for the download engine, offline library, and media tools.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {

    @Binds
    @Singleton
    abstract fun bindMuxingEngine(impl: DefaultMuxingEngine): MuxingEngine

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(impl: DownloadRepositoryImpl): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindMediaToolbox(impl: DefaultMediaToolbox): MediaToolbox

    @Binds
    @Singleton
    abstract fun bindStorageMaintenanceRepository(impl: StorageMaintenanceRepositoryImpl): StorageMaintenanceRepository

    @Binds
    @Singleton
    abstract fun bindVaultRepository(impl: VaultRepositoryImpl): VaultRepository
}
