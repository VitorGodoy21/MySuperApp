package com.vfdeginformatica.mysuperapp.di.shared

import android.content.Context
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import com.vfdeginformatica.mysuperapp.data.local.AndroidAddressGeocoder
import com.vfdeginformatica.mysuperapp.data.local.AndroidDeviceLocationProvider
import com.vfdeginformatica.mysuperapp.data.local.datasource.AndroidSecurityLockClock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockClock
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.SecurityLockLocalStorageImpl
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorageImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.AuthDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.AuthDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeAccessLogDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeAccessLogDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrCodeDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrImageStorageDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.QrImageStorageDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ScanLocationDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ScanLocationDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SecurityLockRemoteDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SpotifyRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.SpotifyRemoteDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.UserRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.UserRemoteDaoImpl
import com.vfdeginformatica.mysuperapp.domain.repository.AddressGeocoder
import com.vfdeginformatica.mysuperapp.domain.repository.DeviceLocationProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SharedDaoModule {

    @Provides
    @Singleton
    fun provideAuthDao(): AuthDao =
        AuthDaoImpl(auth = FirebaseAuth.getInstance())

    @Provides
    @Singleton
    fun provideUserRemoteDao(): UserRemoteDao =
        UserRemoteDaoImpl(db = FirebaseFirestore.getInstance())

    @Provides
    @Singleton
    fun provideUserSessionSecureStorage(
        @ApplicationContext context: Context
    ): UserSessionSecureStorage = UserSessionSecureStorageImpl(context)

    @Provides
    @Singleton
    fun provideQrCodeDao(): QrCodeDao =
        QrCodeDaoImpl(
            db = FirebaseFirestore.getInstance(),
            appCheck = FirebaseAppCheck.getInstance(),
            auth = FirebaseAuth.getInstance()
        )

    @Provides
    @Singleton
    fun provideQrCodeAccessLogDao(): QrCodeAccessLogDao =
        QrCodeAccessLogDaoImpl(db = FirebaseFirestore.getInstance())

    @Provides
    @Singleton
    fun provideScanLocationDao(): ScanLocationDao =
        ScanLocationDaoImpl(db = FirebaseFirestore.getInstance())

    @Provides
    @Singleton
    fun provideAddressGeocoder(@ApplicationContext context: Context): AddressGeocoder =
        AndroidAddressGeocoder(context)

    @Provides
    @Singleton
    fun provideDeviceLocationProvider(@ApplicationContext context: Context): DeviceLocationProvider =
        AndroidDeviceLocationProvider(context)

    @Provides
    @Singleton
    fun provideQrImageStorageDao(): QrImageStorageDao =
        QrImageStorageDaoImpl(
            storage = FirebaseStorage.getInstance(),
            auth = FirebaseAuth.getInstance()
        )

    @Provides
    @Singleton
    fun provideSpotifyRemoteDao(): SpotifyRemoteDao =
        SpotifyRemoteDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            functions = FirebaseFunctions.getInstance(SPOTIFY_FUNCTIONS_REGION)
        )

    @Provides
    @Singleton
    fun provideSecurityLockLocalStorage(
        @ApplicationContext context: Context
    ): SecurityLockLocalStorage = SecurityLockLocalStorageImpl(context)

    @Provides
    @Singleton
    fun provideSecurityLockClock(@ApplicationContext context: Context): SecurityLockClock =
        AndroidSecurityLockClock(context)

    @Provides
    @Singleton
    fun provideSecurityLockRemoteDao(): SecurityLockRemoteDao =
        SecurityLockRemoteDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            functions = FirebaseFunctions.getInstance(SPOTIFY_FUNCTIONS_REGION)
        )

    /** Região onde as callables do Spotify e do bloqueio remoto estão publicadas (`web/functions`). */
    private const val SPOTIFY_FUNCTIONS_REGION = "us-central1"
}
