package com.phasma.launcher.core.di

import android.content.Context
import com.phasma.launcher.core.security.AesGcmSecretCipher
import com.phasma.launcher.core.security.KeystoreKeys
import com.phasma.launcher.core.security.PreferencesSecretStore
import com.phasma.launcher.core.security.SecretStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Encrypted secret storage: AES-256-GCM key in the Android Keystore, sealed values in the
 * dedicated `phasma_secrets` preferences file. Old tokens from the deprecated
 * EncryptedSharedPreferences file are moved by `LegacyTokenMigration`.
 */
@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {

    private const val PREFS_FILE = "phasma_secrets"
    private const val KEY_ALIAS = "phasma_secret_store_aes_gcm"

    @Provides
    @Singleton
    fun provideSecretStore(@ApplicationContext context: Context): SecretStore =
        PreferencesSecretStore(
            prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE),
            cipher = AesGcmSecretCipher { KeystoreKeys.getOrCreateAesKey(KEY_ALIAS) },
        )
}
