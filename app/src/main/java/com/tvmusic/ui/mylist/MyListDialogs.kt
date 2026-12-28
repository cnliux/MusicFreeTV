package com.tvmusic.ui.mylist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.ui.components.DialogTextButton
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.ModalCard
import com.tvmusic.ui.components.tvFocus

/** 我的歌单「更多」操作弹层：重命名 / 删除专辑 / 一键清空（清空两步确认）。 */
@Composable
internal fun MoreActionsDialog(
    canRename: Boolean,
    canDeleteAlbum: Boolean,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onRename: () -> Unit,
    onDeleteAlbum: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(confirmClear) {
        if (confirmClear) {
            kotlinx.coroutines.delay(2600)
            confirmClear = false
        }
    }
    val firstFocus = remember { FocusRequester() }
    val firstIsRename = canRename
    val firstIsDelete = !canRename && canDeleteAlbum
    val firstIsClear = !canRename && !canDeleteAlbum
    ModalCard(
        title = "更多操作",
        width = 380.dp,
        onDismiss = onDismiss,
        initialFocus = firstFocus,
        bottomBar = {
            Spacer(Modifier.weight(1f))
            DialogTextButton("关闭", onDismiss)
        }
    ) {
        if (canRename) {
            MoreActionRow(
                label = "重命名",
                modifier = if (firstIsRename) Modifier.focusRequester(firstFocus) else Modifier,
                onClick = onRename
            )
        }
        if (canDeleteAlbum) {
            MoreActionRow(
                label = "删除专辑",
                danger = true,
                modifier = if (firstIsDelete) Modifier.focusRequester(firstFocus) else Modifier,
                onClick = onDeleteAlbum
            )
        }
        MoreActionRow(
            label = if (confirmClear) "确认清空？" else "一键清空",
            danger = confirmClear,
            modifier = if (firstIsClear) Modifier.focusRequester(firstFocus) else Modifier,
            onClick = {
                if (confirmClear) {
                    confirmClear = false
                    onClear()
                } else {
                    confirmClear = true
                }
            }
        )
    }
}

@Composable
private fun MoreActionRow(
    label: String,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) { _ ->
        Text(
            label,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            fontSize = 17.sp
        )
    }
}

/** 专辑命名对话框：D-pad 可聚焦输入框与按钮，系统输入法输入名称。 */
@Composable
fun AlbumNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    // 初始焦点给输入框（主要交互是命名）；不传时 ModalCard 回退到不可点击容器，OK 无反应
    val inputFocus = remember { FocusRequester() }
    ModalCard(
        title = title,
        width = 480.dp,
        onDismiss = onDismiss,
        initialFocus = inputFocus,
        bottomBar = {
            DialogTextButton(
                "确定",
                onClick = { onConfirm(text) },
                textColor = MaterialTheme.colorScheme.primary
            )
            DialogTextButton("取消", onClick = onDismiss)
        }
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(inputFocus)
                .tvFocus(shapeOverride = RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            decorationBox = { inner ->
                if (text.isEmpty()) {
                    Text("专辑名称", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                }
                inner()
            }
        )
    }
}
