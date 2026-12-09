package app.lifeos.core.di

import app.lifeos.security.DelegatingStorageCipher
import app.lifeos.security.StorageCipher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindStorageCipher(impl: DelegatingStorageCipher): StorageCipher
}
