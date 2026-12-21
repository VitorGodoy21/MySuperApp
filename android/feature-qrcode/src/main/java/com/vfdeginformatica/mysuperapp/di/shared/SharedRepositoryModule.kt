package com.vfdeginformatica.mysuperapp.di.shared

import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockClock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import com.vfdeginformatica.mysuperapp.data.remote.datasource.AuthDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeAccessLogDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrImageStorageDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ScanLocationDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SpotifyRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.UserRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.QrCodeAccessLogRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.QrCodeRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.QrImageRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.ScanLocationRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.SecurityLockRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.SpotifyRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.UserRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeAccessLogRepository
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeDeletionRepository
import com.vfdeginformatica.mysuperapp.domain.repository.QrCodeRepository
import com.vfdeginformatica.mysuperapp.domain.repository.QrImageRepository
import com.vfdeginformatica.mysuperapp.domain.repository.ScanLocationRepository
import com.vfdeginformatica.mysuperapp.domain.repository.SecurityLockRepository
import com.vfdeginformatica.mysuperapp.domain.repository.SpotifyRepository
import com.vfdeginformatica.mysuperapp.domain.repository.UserRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SharedRepositoryModule {

    @Provides
    @Singleton
    fun provideUserRepository(
        userRemoteDao: UserRemoteDao,
        authDao: AuthDao,
        userSessionSecureStorage: UserSessionSecureStorage
    ): UserRepository = UserRepositoryImpl(
        userDao = userRemoteDao,
        authDao = authDao,
        userSessionSecureStorage = userSessionSecureStorage,
        userRemoteDao = userRemoteDao
    )

    /** Bloqueio remoto: só o `:app` observa e mostra a tela; o `:app-qrcode` não usa. */
    @Provides
    @Singleton
    fun provideSecurityLockRepository(
        remoteDao: SecurityLockRemoteDao,
        localStorage: SecurityLockLocalStorage,
        sessionStorage: UserSessionSecureStorage,
        clock: SecurityLockClock,
    ): SecurityLockRepository = SecurityLockRepositoryImpl(remoteDao, localStorage, sessionStorage, clock)

    @Provides
    @Singleton
    fun provideQrCodeRepository(qrCodeDao: QrCodeDao): QrCodeRepository =
        QrCodeRepositoryImpl(qrCodeDao)

    @Provides
    @Singleton
    fun provideQrCodeDeletionRepository(qrCodeDao: QrCodeDao): QrCodeDeletionRepository =
        QrCodeRepositoryImpl(qrCodeDao)

    @Provides
    @Singleton
    fun provideScanLocationRepository(dao: ScanLocationDao): ScanLocationRepository =
        ScanLocationRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideQrCodeAccessLogRepository(
        qrCodeAccessLogDao: QrCodeAccessLogDao
    ): QrCodeAccessLogRepository = QrCodeAccessLogRepositoryImpl(qrCodeAccessLogDao)

    @Provides
    @Singleton
    fun provideQrImageRepository(dao: QrImageStorageDao): QrImageRepository =
        QrImageRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideSpotifyRepository(dao: SpotifyRemoteDao): SpotifyRepository =
        SpotifyRepositoryImpl(dao)
}
