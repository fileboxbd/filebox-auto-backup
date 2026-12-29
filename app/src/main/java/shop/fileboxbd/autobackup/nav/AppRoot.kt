package shop.fileboxbd.autobackup.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import org.drinkless.tdlib.TdApi
import shop.fileboxbd.autobackup.feature.login.LoginScreen
import shop.fileboxbd.autobackup.telegram.AuthRepo
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(auth: AuthRepo) : ViewModel() {
    val state: StateFlow<TdApi.AuthorizationState?> = auth.state

    init {
        auth.start()
    }
}

/** Login first (section 10: login, then folders, then WhatsApp, then home). */
@Composable
fun AppRoot(vm: RootViewModel = hiltViewModel()) {
    val s by vm.state.collectAsState()
    if (s is TdApi.AuthorizationStateReady) AppNav() else LoginScreen()
}
