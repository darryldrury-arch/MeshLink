package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.crypto.MeshCryptoEngine
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MeshAccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.meshDataStore by preferencesDataStore(name = "meshlink_settings")

data class MeshSettings(
    val callsign: String,
    val avatarB64: String = "",
    val channelPassphrase: String,
    val autoRelayEnabled: Boolean,
    val maxRelayHops: Int,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val accentPreset: MeshAccentPreset = MeshAccentPreset.CYAN,
    val trustedOnlyMesh: Boolean = true,
) {
    val darkThemeEnabled: Boolean get() = themeMode == AppThemeMode.DARK
}

class MeshPreferences(private val context: Context) {
    private val keyCallsign = stringPreferencesKey("callsign")
    private val keyAvatarB64 = stringPreferencesKey("avatar_b64")
    private val keyPassphrase = stringPreferencesKey("channel_passphrase")
    private val keyAutoRelay = booleanPreferencesKey("auto_relay")
    private val keyMaxHops = intPreferencesKey("max_hops")
    private val keyLegacyDarkTheme = booleanPreferencesKey("dark_theme")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyAccentColor = stringPreferencesKey("accent_color")
    private val keyTrustedOnly = booleanPreferencesKey("trusted_only_mesh")
    private val keyUsedInvites = stringSetPreferencesKey("used_invite_ids")

    val settings: Flow<MeshSettings> = context.meshDataStore.data.map { prefs ->
        val defaultCallsign = Build.MODEL?.takeIf { it.isNotBlank() }?.take(20) ?: "Field-Node"
        val resolvedMode = prefs[keyThemeMode]?.let { AppThemeMode.fromId(it) }
            ?: when (prefs[keyLegacyDarkTheme]) {
                false -> AppThemeMode.LIGHT
                true -> AppThemeMode.DARK
                null -> AppThemeMode.SYSTEM
            }
        MeshSettings(
            callsign = prefs[keyCallsign] ?: defaultCallsign,
            avatarB64 = prefs[keyAvatarB64].orEmpty(),
            channelPassphrase = prefs[keyPassphrase] ?: MeshCryptoEngine.DEFAULT_MESH_PASSPHRASE,
            autoRelayEnabled = prefs[keyAutoRelay] ?: true,
            maxRelayHops = (prefs[keyMaxHops] ?: 5).coerceIn(1, 8),
            themeMode = resolvedMode,
            accentPreset = MeshAccentPreset.fromId(prefs[keyAccentColor]),
            trustedOnlyMesh = prefs[keyTrustedOnly] ?: true,
        )
    }

    suspend fun updateCallsign(callsign: String) {
        val clean = callsign.trim().take(24)
        if (clean.isEmpty()) return
        context.meshDataStore.edit { it[keyCallsign] = clean }
    }

    suspend fun updateAvatarB64(avatarB64: String) {
        // Strictly guard stored/transmitted Base64 avatar size (~28 KB max).
        if (avatarB64.length > MAX_AVATAR_B64_CHARS) return
        context.meshDataStore.edit { it[keyAvatarB64] = avatarB64 }
    }

    suspend fun updatePassphrase(passphrase: String) {
        val clean = passphrase.trim().take(128)
        if (clean.isEmpty()) return
        context.meshDataStore.edit { it[keyPassphrase] = clean }
    }

    suspend fun setAutoRelay(enabled: Boolean) {
        context.meshDataStore.edit { it[keyAutoRelay] = enabled }
    }

    suspend fun setMaxRelayHops(hops: Int) {
        context.meshDataStore.edit { it[keyMaxHops] = hops.coerceIn(1, 8) }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.meshDataStore.edit {
            it[keyThemeMode] = mode.id
            it[keyLegacyDarkTheme] = mode == AppThemeMode.DARK
        }
    }

    suspend fun setAccentPreset(preset: MeshAccentPreset) {
        context.meshDataStore.edit { it[keyAccentColor] = preset.id }
    }

    suspend fun setTrustedOnlyMesh(enabled: Boolean) {
        context.meshDataStore.edit { it[keyTrustedOnly] = enabled }
    }

    suspend fun getUsedInviteIds(): Set<String> =
        context.meshDataStore.data.first()[keyUsedInvites] ?: emptySet()

    suspend fun recordUsedInviteId(inviteId: String) {
        context.meshDataStore.edit { prefs ->
            val current = prefs[keyUsedInvites] ?: emptySet()
            val next = (current + inviteId).toList().takeLast(200).toSet()
            prefs[keyUsedInvites] = next
        }
    }

    companion object {
        const val MAX_AVATAR_B64_CHARS = 32_000
    }
}
