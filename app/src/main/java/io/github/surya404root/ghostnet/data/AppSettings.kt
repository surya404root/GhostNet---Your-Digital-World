package io.github.surya404root.ghostnet.data

import android.content.Context
import io.github.surya404root.ghostnet.net.Names
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Small preference store; everything stays on the device. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ghostnet_settings", Context.MODE_PRIVATE)

    private val _displayName = MutableStateFlow(prefs.getString(KEY_NAME, "") ?: "")
    val displayName: StateFlow<String> = _displayName.asStateFlow()

    private val _disappearSec = MutableStateFlow(prefs.getInt(KEY_DISAPPEAR, 0))
    val disappearSec: StateFlow<Int> = _disappearSec.asStateFlow()

    private val _vaultHost = MutableStateFlow(prefs.getBoolean(KEY_HOST, false))
    val vaultHost: StateFlow<Boolean> = _vaultHost.asStateFlow()

    fun setDisplayName(value: String) {
        val clean = Names.display(value)
        prefs.edit().putString(KEY_NAME, clean).apply()
        _displayName.value = clean
    }

    fun setDisappearSec(seconds: Int) {
        prefs.edit().putInt(KEY_DISAPPEAR, seconds).apply()
        _disappearSec.value = seconds
    }

    fun setVaultHost(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HOST, enabled).apply()
        _vaultHost.value = enabled
    }

    fun clear() {
        prefs.edit().clear().apply()
        _displayName.value = ""
        _disappearSec.value = 0
        _vaultHost.value = false
    }

    private companion object {
        const val KEY_NAME = "display_name"
        const val KEY_DISAPPEAR = "disappear_sec"
        const val KEY_HOST = "vault_host"
    }
}
