package com.tvmusic.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/** 退出确认弹层：全站统一 ModalCard 风格。 */
@Composable
fun ExitConfirmDialog(
    onDismiss: () -> Unit,
    onExit: () -> Unit,
    initialFocus: FocusRequester
) {
    BackHandler { onDismiss() }
    ModalCard(
        title = "退出应用",
        subtitle = "确定要退出 MusicFree TV 吗？退出后播放也会停止。",
        onDismiss = onDismiss,
        initialFocus = initialFocus,
        bottomBar = {
            Spacer(Modifier.weight(1f))
            DialogTextButton("取消", onDismiss)
            DialogTextButton(
                "退出",
                onClick = onExit,
                textColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.focusRequester(initialFocus)
            )
        }
    ) {}
}

/** 上次异常退出提示弹层：保留待导出或清除记录。 */
@Composable
fun CrashPromptDialog(
    crashes: List<String>,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onKeep: () -> Unit,
    initialFocus: FocusRequester
) {
    BackHandler { onDismiss() }
    ModalCard(
        title = "上次异常退出",
        subtitle = "检测到 ${crashes.size} 份崩溃记录（${crashes.firstOrNull() ?: ""} 等）。" +
            "日志只保存在本机，可在「远程管理」用浏览器打开 /api/diag/export 下载。",
        onDismiss = onDismiss,
        initialFocus = initialFocus,
        bottomBar = {
            Spacer(Modifier.weight(1f))
            DialogTextButton("清除记录", onClear)
            DialogTextButton(
                "保留待导出",
                onClick = onKeep,
                textColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.focusRequester(initialFocus)
            )
        }
    ) {}
}
