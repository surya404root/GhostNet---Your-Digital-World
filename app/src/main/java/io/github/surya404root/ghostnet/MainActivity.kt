package io.github.surya404root.ghostnet

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import io.github.surya404root.ghostnet.ui.AppViewModel
import io.github.surya404root.ghostnet.ui.GhostNetRoot
import io.github.surya404root.ghostnet.ui.GhostNetTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleIntent(intent)
        if (vm.settings.vaultHost.value) {
            ContextCompat.startForegroundService(this, Intent(this, HostService::class.java))
        }
        setContent {
            GhostNetTheme {
                GhostNetRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("ghostnet://invite")) vm.onInviteLink(data)
    }
}
