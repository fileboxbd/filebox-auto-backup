package shop.fileboxbd.autobackup.feature.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import shop.fileboxbd.autobackup.core.format.BanglaFormat
import shop.fileboxbd.autobackup.core.license.LicenseGate
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.Bold
import shop.fileboxbd.autobackup.core.ui.Semi
import shop.fileboxbd.autobackup.core.ui.T

/** A first-time page: step bar on top, no menu. */
@Composable
fun StartPage(step: Int, of: Int, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalFileBoxColors.current
    Column(
        Modifier.fillMaxSize().background(c.background).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(of) { i -> Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i < step) BrandRed else c.track)) }
            T(BanglaFormat.digits("ধাপ $step/$of"), 13, Semi, c.textMuted, Modifier.padding(start = 8.dp))
        }
        content()
    }
}

@Composable
fun StartHead(title: String, sub: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    T(title, 26, Bold, height = 1.35)
    T(sub, 15, color = LocalFileBoxColors.current.textMuted, height = 1.55)
}

/** With a licence page there is one step more. */
fun steps(gate: LicenseGate) = if (gate.required) 4 else 3
