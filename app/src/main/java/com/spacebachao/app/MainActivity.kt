package com.spacebachao.app

import android.content.Intent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.spacebachao.app.ui.AppRoot
import com.spacebachao.app.ui.theme.SpaceBachaoTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always-dark app: light status/navigation bar icons
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            SpaceBachaoTheme {
                AppRoot(vm)
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "See Pro" from Compress & share opens the plans here. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PRO, false) == true) {
            intent.removeExtra(EXTRA_OPEN_PRO)
            vm.openPro("Pro has no limit, no ads, and works offline.", highlight = com.spacebachao.app.data.Tier.PRO)
        }
    }

    companion object {
        const val EXTRA_OPEN_PRO = "open_pro"
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
