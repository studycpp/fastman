package xuganquan.app.fastman

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import xuganquan.app.fastman.ui.AppViewModel
import xuganquan.app.fastman.ui.MainScreen
import xuganquan.app.fastman.ui.i18n.LocalStrings
import xuganquan.app.fastman.ui.i18n.resolveUiStrings
import xuganquan.app.fastman.ui.player.PlayerScreen
import xuganquan.app.fastman.ui.theme.FastmanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val player by vm.player.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val strings = remember(context, settings.language) {
                resolveUiStrings(context, settings.language)
            }

            FastmanTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
                CompositionLocalProvider(LocalStrings provides strings) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        if (player.fullscreen && player.video != null) {
                            PlayerScreen(vm, player, fullscreen = true)
                        } else {
                            MainScreen(vm)
                        }
                    }
                }
            }
        }
    }
}
