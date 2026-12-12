package com.chesstrainer
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object Keys {
    private fun prefs(c: Context) = EncryptedSharedPreferences.create(c, "secure",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    fun get(c: Context): String = prefs(c).getString("anthropic", "") ?: ""
    fun set(c: Context, v: String) { prefs(c).edit().putString("anthropic", v.trim()).apply() }
}
