package app.lifeos.core.di

import app.lifeos.sync.DriveRemoteClient
import app.lifeos.sync.DriveRestClient
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {

    @Binds
    @Singleton
    abstract fun bindDriveRemoteClient(impl: DriveRestClient): DriveRemoteClient
}
