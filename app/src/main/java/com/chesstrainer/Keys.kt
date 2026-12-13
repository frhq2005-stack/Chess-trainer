package com.chesstrainer

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object Keys {
    private fun prefs(c: Context) = EncryptedSharedPreferences.create(c, "secure",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    fun load(c: Context): LlmSettings = runCatching {
        val p = prefs(c)
        LlmSettings(
            provider = if (p.getString("llm_provider", null) == LlmProvider.OPENAI.name)
                LlmProvider.OPENAI else LlmProvider.ANTHROPIC,
            // Read the old key name so people who saved a key before the provider picker existed keep it.
            apiKey = p.getString("llm_key", null) ?: p.getString("anthropic", "").orEmpty(),
            model = p.getString("llm_model", "").orEmpty(),
            baseUrl = p.getString("llm_base_url", "").orEmpty()
        )
    }.getOrDefault(LlmSettings())

    fun save(c: Context, s: LlmSettings) {
        prefs(c).edit()
            .putString("llm_provider", s.provider.name)
            .putString("llm_key", s.apiKey.trim())
            .putString("llm_model", s.model.trim())
            .putString("llm_base_url", s.baseUrl.trim())
            .apply()
    }
}
