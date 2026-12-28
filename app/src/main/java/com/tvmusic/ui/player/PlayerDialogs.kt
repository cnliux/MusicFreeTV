package com.tvmusic.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.player.PlayerManager
import com.tvmusic.player.PlayerUiState
import com.tvmusic.ui.components.DialogTextButton
import com.tvmusic.ui.components.FavListPickRow
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.ModalCard
import com.tvmusic.ui.components.tvFocus
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 选择收藏专辑的弹层：列出全部专辑，点击切换收藏状态。 */
@Composable
internal fun FavAlbumDialog(
    lists: List<com.tvmusic.data.FavList>,
    inLists: Set<String>,
    onDismiss: () -> Unit,
    onToggle: (String) -> Unit,
    onNewAlbum: () -> Unit
) {
    // 初始焦点给第一个收藏夹行（主要交互）；列表为空时 ModalCard 自动退回容器兜底
    val firstListFocus = remember { FocusRequester() }
    ModalCard(title = "收藏到…", onDismiss = onDismiss, initialFocus = firstListFocus, bottomBar = {
        DialogTextButton("＋ 新建专辑", onNewAlbum, MaterialTheme.colorScheme.primary)
        DialogTextButton("关闭", onDismiss)
    }) {
        LazyColumn(modifier = Modifier.height(260.dp)) {
            itemsIndexed(lists, key = { _, it -> it.id }) { idx, fl ->
                val inIt = fl.id in inLists
                FavListPickRow(
                    name = fl.name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { if (idx == 0) it.focusRequester(firstListFocus) else it },
                    leading = if (inIt) "✓ " else "　",
                    leadingActive = inIt,
                    leadingFontSize = 16.sp,
                    trailing = "（${fl.items.size}）",
                    onClick = { onToggle(fl.id) }
                )
            }
        }
    }
}

/** 定时关闭选择弹层：关闭 / 15 / 30 / 45 / 60 / 90 分钟。 */
@Composable
internal fun SleepTimerDialog(
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    // screenState 把 sleepRemainingMs 固定清零，这里直接订阅 uiState 的剩余时间，
    // 否则弹层永远把「不开启」标成当前选中项。
    val remaining by remember {
        PlayerManager.uiState
            .map { it.sleepRemainingMs }
            .distinctUntilChanged()
    }.collectAsState(initial = PlayerManager.uiState.value.sleepRemainingMs)
    val currentMinutes = if (remaining > 0) ((remaining + 59_999) / 60_000).toInt() else 0
    val options = listOf(0 to "不开启", 15 to "15 分钟", 30 to "30 分钟", 45 to "45 分钟", 60 to "60 分钟", 90 to "90 分钟")
    // 初始焦点给第一个选项行；不传时 ModalCard 回退到不可点击容器，OK 无反应
    val firstOptionFocus = remember { FocusRequester() }
    ModalCard(
        title = "定时关闭",
        width = 360.dp,
        onDismiss = onDismiss,
        initialFocus = firstOptionFocus,
        bottomBar = {
            Spacer(Modifier.weight(1f))
            DialogTextButton("关闭", onDismiss)
        }
    ) {
        options.forEachIndexed { idx, (minutes, label) ->
            val active = minutes == currentMinutes || (minutes == 0 && currentMinutes == 0)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (idx == 0) it.focusRequester(firstOptionFocus) else it }
                    .tvFocus(shapeOverride = RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(minutes) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    label,
                    fontSize = 15.sp,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                if (active) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp)
            }
        }
    }
}

/**
 * 音效弹层：均衡器开关 + 预设选择 + 低音增强强度（10 档步进）。
 * 全部 d-pad 可达：预设为可点行，低音用 − / ＋ 按钮而非滑杆（遥控器友好）。
 */
@Composable
internal fun EqDialog(state: PlayerUiState, onDismiss: () -> Unit) {
    val presets by PlayerManager.eqPresets.collectAsState()
    // 初始焦点给均衡器开关；不传时 ModalCard 回退到不可点击容器，OK 无反应
    val eqSwitchFocus = remember { FocusRequester() }
    ModalCard(
        title = "音效（均衡器 / 低音增强）",
        onDismiss = onDismiss,
        initialFocus = eqSwitchFocus,
        bottomBar = {
            Spacer(Modifier.weight(1f))
            DialogTextButton("关闭", onDismiss)
        }
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Switch(
                checked = state.eqEnabled,
                onCheckedChange = { PlayerManager.setEqEnabled(it) },
                modifier = Modifier.focusRequester(eqSwitchFocus).tvFocus()
            )
        }
        if (state.eqEnabled) {
            Text("均衡器预设", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            presets.forEachIndexed { idx, name ->
                val active = idx == state.eqPreset
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocus(shapeOverride = RoundedCornerShape(8.dp))
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { PlayerManager.setEqPreset(idx) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        name,
                        fontSize = 14.sp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    if (active) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                }
            }
            // 低音增强：0~100%，10% 步进
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("低音增强", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EqStepButton("－", desc = "减少低音") { PlayerManager.setBassStrength(state.bassStrength - 100) }
                    Text(
                        "${state.bassStrength / 10}%",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(52.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    EqStepButton("＋", desc = "增加低音") { PlayerManager.setBassStrength(state.bassStrength + 100) }
                }
            }
        }
    }
}

/** 音效弹层的步进小按钮（低音 −/＋）：玻璃胶囊。 */
@Composable
private fun EqStepButton(label: String, desc: String, onClick: () -> Unit) {
    GlassButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = desc },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 7.dp)
    ) { _ -> Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp) }
}
