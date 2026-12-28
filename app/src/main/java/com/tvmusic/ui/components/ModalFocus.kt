package com.tvmusic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 弹层关闭后的焦点归还工具。
 *
 * 弹层是独立 Dialog 窗口 + 140ms 退场动画：窗口销毁前 requestFocus 会被弹层窗口挡住，
 * 而 MainActivity 的 200ms 焦点观察器会在窗口销毁后把焦点送回页面兜底目标。这里在
 * 180ms 后检查 [ModalWindows.anyOpen]，确认没有其它弹层再请求焦点；若窗口尚未释放
 * （或期间又打开了新弹层）则短暂重试，避免和观察器/弹层窗口抢焦点。
 */
@Composable
fun rememberModalFocusReturn(): (FocusRequester?) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        { fr ->
            if (fr != null) {
                scope.launch {
                    for (delayMs in longArrayOf(180L, 120L, 120L)) {
                        delay(delayMs)
                        if (!ModalWindows.anyOpen) {
                            if (runCatching { fr.requestFocus() }.isSuccess) return@launch
                        }
                    }
                }
            }
        }
    }
}
