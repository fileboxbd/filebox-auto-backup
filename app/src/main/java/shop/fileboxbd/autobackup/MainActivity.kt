package shop.fileboxbd.autobackup

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.AndroidEntryPoint
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.theme.FileBoxTheme
import shop.fileboxbd.autobackup.nav.AppRoot

/** FragmentActivity, because the fingerprint prompt needs it. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FileBoxTheme {
                AppRoot()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        LockState.onForeground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) LockState.onBackground()
    }
}
