package com.vfdeginformatica.mysuperapp.di

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.auth.FirebaseAuth
import com.vfdeginformatica.mysuperapp.data.remote.datasource.RecipeDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.RecipeDaoImpl
import com.vfdeginformatica.mysuperapp.data.local.datasource.FeatureFlagsLocalStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.FeatureFlagsLocalStorageImpl
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoiceStorage
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoiceStorageImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.DietDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.DietDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CardDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CardDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionTemplateDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionTemplateDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CategoryTransactionDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.CategoryTransactionDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.FinancialReportDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.FinancialReportDaoImpl
import com.google.firebase.functions.FirebaseFunctions
import com.vfdeginformatica.mysuperapp.data.remote.datasource.BodyMeasurementDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.BodyMeasurementDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ExerciseDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.ExerciseDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutDaoImpl
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutSessionDao
import com.vfdeginformatica.mysuperapp.data.remote.datasource.WorkoutSessionDaoImpl
import com.vfdeginformatica.mysuperapp.data.local.vault.FirebaseVaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.KeystoreVaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.TinkVaultCipherFactory
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultAccount
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultFileStore
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultKeyWrapper
import com.vfdeginformatica.mysuperapp.data.local.vault.VaultSession
import com.google.firebase.storage.FirebaseStorage
import com.vfdeginformatica.mysuperapp.data.remote.datasource.FirebaseVaultBackupRemote
import com.vfdeginformatica.mysuperapp.data.remote.datasource.FirestoreVaultSyncRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultBackupRemote
import com.vfdeginformatica.mysuperapp.domain.repository.VaultSyncRemote
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DaoModule {

    @Provides
    @Singleton
    fun provideVaultFileStore(
        @ApplicationContext context: Context
    ): VaultFileStore = VaultFileStore(
        // noBackupFilesDir fica fora do backup automático e da transferência entre aparelhos.
        root = File(context.noBackupFilesDir, "vault"),
        tempRoot = File(context.cacheDir, "vault_tmp"),
    )

    @Provides
    @Singleton
    fun provideVaultKeyWrapper(
        @ApplicationContext context: Context
    ): VaultKeyWrapper = KeystoreVaultKeyWrapper(context)

    @Provides
    @Singleton
    fun provideVaultSession(): VaultSession = VaultSession(TinkVaultCipherFactory)

    @Provides
    @Singleton
    fun provideVaultAccount(): VaultAccount = FirebaseVaultAccount(FirebaseAuth.getInstance())

    @Provides
    @Singleton
    fun provideVaultSyncRemote(): VaultSyncRemote = FirestoreVaultSyncRemote(FirebaseFirestore.getInstance())

    @Provides
    @Singleton
    fun provideVaultBackupRemote(): VaultBackupRemote = FirebaseVaultBackupRemote(FirebaseStorage.getInstance())
    @Provides
    @Singleton
    fun provideRecipeDao(): RecipeDao =
        RecipeDaoImpl(
            FirebaseFirestore.getInstance(), FirebaseAuth.getInstance(),
        )

    @Provides
    @Singleton
    fun provideFeatureFlagsLocalStorage(
        @ApplicationContext context: Context
    ): FeatureFlagsLocalStorage = FeatureFlagsLocalStorageImpl(context)

    @Provides
    @Singleton
    fun provideLastTransactionChoiceStorage(
        @ApplicationContext context: Context
    ): LastTransactionChoiceStorage =
        LastTransactionChoiceStorageImpl(context, FirebaseAuth.getInstance())

    @Provides
    @Singleton
    fun provideDietDao(): DietDao =
        DietDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())

    @Provides
    @Singleton
    fun provideTransactionDao(): TransactionDao {
        return TransactionDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
        )
    }

    @Provides
    @Singleton
    fun provideTransactionTemplateDao(): TransactionTemplateDao =
        TransactionTemplateDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())

    @Provides
    @Singleton
    fun provideCardDao(): CardDao {
        return CardDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
        )
    }

    @Provides
    @Singleton
    fun provideCategoryTransactionDao(): CategoryTransactionDao {
        return CategoryTransactionDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
        )
    }

    @Provides
    @Singleton
    fun provideFinancialReportDao(): FinancialReportDao {
        return FinancialReportDaoImpl(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            functions = FirebaseFunctions.getInstance("us-central1"),
        )
    }

    @Provides
    @Singleton
    fun provideBodyMeasurementDao(): BodyMeasurementDao {
        return BodyMeasurementDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())
    }

    @Provides
    @Singleton
    fun provideExerciseDao(): ExerciseDao {
        return ExerciseDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())
    }

    @Provides
    @Singleton
    fun provideWorkoutDao(): WorkoutDao {
        return WorkoutDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())
    }

    @Provides
    @Singleton
    fun provideWorkoutSessionDao(): WorkoutSessionDao {
        return WorkoutSessionDaoImpl(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())
    }
}