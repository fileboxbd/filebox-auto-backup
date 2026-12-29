package shop.fileboxbd.autobackup

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import shop.fileboxbd.autobackup.core.theme.FileBoxTheme
import shop.fileboxbd.autobackup.nav.AppRoot

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FileBoxTheme {
                AppRoot()
            }
        }
    }
}
