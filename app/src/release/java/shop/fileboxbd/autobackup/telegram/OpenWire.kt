package shop.fileboxbd.autobackup.telegram

import org.drinkless.tdlib.TdApi

@Suppress("UNUSED_PARAMETER")
internal fun openWire(config: TdConfig, onUpdate: (TdApi.Object) -> Unit): TdWire = openTdlib(onUpdate)
