package com.example.broker

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class BrokerCredentialManager(context: Context) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sharedPreferences = EncryptedSharedPreferences.create(
        context,
        "secure_broker_prefs_v2",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveCredentials(credentials: BrokerCredentials) {
        sharedPreferences.edit()
            .putString("broker_type", credentials.brokerType.name)
            .putString("broker_name", credentials.brokerName)
            .putString("client_id", credentials.clientId)
            .putString("api_key", credentials.apiKey)
            .putString("api_secret", credentials.apiSecret)
            .putString("pin", credentials.pin)
            .putString("totp_key", credentials.totpKey)
            .putString("custom_endpoint", credentials.customEndpoint)
            .apply()
    }

    fun getCredentials(): BrokerCredentials {
        val typeName = sharedPreferences.getString("broker_type", BrokerType.ANGEL_ONE.name)
        val brokerType = BrokerType.entries.find { it.name == typeName } ?: BrokerType.ANGEL_ONE
        return BrokerCredentials(
            brokerType = brokerType,
            brokerName = sharedPreferences.getString("broker_name", brokerType.displayName)
                ?: brokerType.displayName,
            clientId = sharedPreferences.getString("client_id", "") ?: "",
            apiKey = sharedPreferences.getString("api_key", "") ?: "",
            apiSecret = sharedPreferences.getString("api_secret", "") ?: "",
            pin = sharedPreferences.getString("pin", "") ?: "",
            totpKey = sharedPreferences.getString("totp_key", "") ?: "",
            customEndpoint = sharedPreferences.getString("custom_endpoint", "") ?: ""
        )
    }

    fun clearCredentials() {
        sharedPreferences.edit().clear().apply()
    }
}
