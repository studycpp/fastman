package xuganquan.app.fastman.ui.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import xuganquan.app.fastman.data.prefs.AppLanguage

val LocalStrings = staticCompositionLocalOf { resolveUiStrings(AppLanguage.CHINESE) }
