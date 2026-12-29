package com.vfdeginformatica.mysuperapp.di

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.vfdeginformatica.mysuperapp.data.local.ImageCompressor
import com.vfdeginformatica.mysuperapp.data.local.RecipePhotoCompressorImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.RecipeDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.RecipeRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.RecipeImageRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.RecipeRepository
import com.vfdeginformatica.mysuperapp.domain.repository.RecipeImageRepository
import com.vfdeginformatica.mysuperapp.domain.repository.RecipePhotoCompressor
import com.vfdeginformatica.mysuperapp.data.local.datasource.FeatureFlagsLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.UserSessionSecureStorage
import com.vfdeginformatica.mysuperapp.data.remote.datasource.UserRemoteDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.FeatureFlagsRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.FeatureFlagsRepository
import com.vfdeginformatica.mysuperapp.data.remote.datasource.DietDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.DietRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.DietRepository
import com.vfdeginformatica.mysuperapp.data.local.BiometricRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CardDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CategoryTransactionDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.FinancialReportDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.FinancialReportRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.FinancialReportRepository
import com.vfdeginformatica.mysuperapp.data.remote.datasource.BodyMeasurementDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ExerciseDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutSessionDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.BodyMeasurementRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.ExerciseRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.WorkoutRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.WorkoutSessionRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.BodyMeasurementRepository
import com.vfdeginformatica.mysuperapp.domain.repository.ExerciseRepository
import com.vfdeginformatica.mysuperapp.domain.repository.WorkoutRepository
import com.vfdeginformatica.mysuperapp.domain.repository.WorkoutSessionRepository
import com.vfdeginformatica.mysuperapp.data.remote.repository.CardRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionTemplateDao
import com.vfdeginformatica.mysuperapp.data.remote.repository.TransactionTemplateRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.TransactionTemplateRepository
import com.vfdeginformatica.mysuperapp.data.remote.repository.CategoryTransactionRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.remote.repository.TransactionRepositoryImpl
import com.vfdeginformatica.mysuperapp.domain.repository.BiometricRepository
import com.vfdeginformatica.mysuperapp.domain.repository.CardRepository
import com.vfdeginformatica.mysuperapp.domain.repository.CategoryTransactionRepository
import com.vfdeginformatica.mysuperapp.domain.repository.TransactionRepository
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultFileBackupRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultPasswordRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.local.repository.VaultRepositoryImpl
import com.vfdeginformatica.mysuperapp.data.local.vault.TinkVaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.BiometricVaultAuthenticator
import com.vfdeginformatica.mysuperapp.data.local.vault.ContentVaultDocuments
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAutoLocker
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.vfdeginformatica.mysuperapp.domain.repository.VaultAuthenticator
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultDocuments
import com.vfdeginformatica.mysuperapp.domain.repository.VaultFileBackupRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultPasswordRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultRepository
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    fun provideVaultRepository(
        account: VaultAccount,
        store: VaultFileStore,
        keys: VaultKeyWrapper,
        session: VaultSession,
    ): VaultRepository = VaultRepositoryImpl(account, store, keys, session)

    @Provides
    @Singleton
    fun provideVaultAutoLocker(
        session: VaultSession,
        account: VaultAccount,
        store: VaultFileStore,
    ): VaultAutoLocker = VaultAutoLocker(session, account, store)

    @Provides
    @Singleton
    fun provideVaultPasswordRepository(
        account: VaultAccount,
        store: VaultFileStore,
        session: VaultSession,
        remote: VaultSyncRemote,
    ): VaultPasswordRepository = VaultPasswordRepositoryImpl(account, store, session, TinkVaultCipherFactory, remote)

    @Provides
    @Singleton
    fun provideVaultFileBackupRepository(
        vault: VaultRepository,
        passwords: VaultPasswordRepository,
        store: VaultFileStore,
        sync: VaultSyncRemote,
        remote: VaultBackupRemote,
    ): VaultFileBackupRepository =
        VaultFileBackupRepositoryImpl(vault, passwords, store, TinkVaultCipherFactory, sync, remote)

    @Provides
    fun provideVaultAuthenticator(): VaultAuthenticator = BiometricVaultAuthenticator()

    @Provides
    fun provideVaultDocuments(
        @ApplicationContext context: Context
    ): VaultDocuments = ContentVaultDocuments(context)
    @Provides
    @Singleton
    fun provideRecipeRepository(
        dao: RecipeDao,
    ): RecipeRepository = RecipeRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideRecipeImages(): RecipeImageRepository =
        RecipeImageRepositoryImpl(
            FirebaseStorage.getInstance(),
            FirebaseAuth.getInstance(),
        )

    @Provides
    fun provideRecipePhotoCompressor(
        compressor: ImageCompressor,
    ): RecipePhotoCompressor = RecipePhotoCompressorImpl(compressor)

    @Provides
    @Singleton
    fun provideFeatureFlagsRepository(
        userRemoteDao: UserRemoteDao,
        localStorage: FeatureFlagsLocalStorage,
        sessionStorage: UserSessionSecureStorage,
    ): FeatureFlagsRepository = FeatureFlagsRepositoryImpl(userRemoteDao, localStorage, sessionStorage)

    @Provides
    @Singleton
    fun provideDietRepository(dao: DietDao): DietRepository = DietRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideTransactionRepository(
        transactionDao: TransactionDao
    ): TransactionRepository {
        return TransactionRepositoryImpl(transactionDao)
    }

    @Provides
    @Singleton
    fun provideFinancialReportRepository(
        dao: FinancialReportDao
    ): FinancialReportRepository = FinancialReportRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideTransactionTemplateRepository(
        dao: TransactionTemplateDao
    ): TransactionTemplateRepository = TransactionTemplateRepositoryImpl(dao)

    @Provides
    @Singleton
    fun provideCardRepository(
        cardDao: CardDao
    ): CardRepository {
        return CardRepositoryImpl(cardDao)
    }

    @Provides
    @Singleton
    fun provideCategoryTransactionRepository(
        categoryTransactionDao: CategoryTransactionDao
    ): CategoryTransactionRepository {
        return CategoryTransactionRepositoryImpl(categoryTransactionDao)
    }

    @Provides
    @Singleton
    fun provideBodyMeasurementRepository(dao: BodyMeasurementDao): BodyMeasurementRepository {
        return BodyMeasurementRepositoryImpl(dao)
    }

    @Provides
    @Singleton
    fun provideExerciseRepository(dao: ExerciseDao): ExerciseRepository {
        return ExerciseRepositoryImpl(dao)
    }

    @Provides
    @Singleton
    fun provideWorkoutRepository(dao: WorkoutDao): WorkoutRepository {
        return WorkoutRepositoryImpl(dao)
    }

    @Provides
    @Singleton
    fun provideWorkoutSessionRepository(dao: WorkoutSessionDao): WorkoutSessionRepository {
        return WorkoutSessionRepositoryImpl(dao)
    }

    @Provides
    @Singleton
    fun provideBiometricRepository(
        @ApplicationContext context: Context
    ): BiometricRepository {
        return BiometricRepositoryImpl(context)
    }
}
