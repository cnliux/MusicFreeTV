package com.tvmusic.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.player.PlayerManager
import com.tvmusic.utils.fmtDuration
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** 进度区（进度条 + 时间）：秒级订阅限定在本子树，外壳不被每秒 ticker 重组。 */
@Composable
internal fun ProgressSection(onSeek: (Long) -> Unit, downFocus: FocusRequester? = null) {
    val st by PlayerManager.uiState.collectAsState()
    SeekBar(
        positionMs = st.positionMs,
        durationMs = st.durationMs,
        bufferedPositionMs = st.bufferedPositionMs,
        modifier = Modifier.fillMaxWidth(),
        downFocus = downFocus,
        onSeek = onSeek
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 0.dp, bottom = 0.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(fmtDuration(st.positionMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fmtDuration(st.durationMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 可拖动进度条：触摸/鼠标按住拖动或点按快进快退；
 * 遥控器聚焦后 左右=±10s（长按连续快进/快退）、上下=±60s（上下放行给焦点系统避免焦点陷阱）。
 * 缓冲段以半透明主题色绘制在已播放段之下。
 */
@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    modifier: Modifier = Modifier,
    downFocus: FocusRequester? = null,
    onSeek: (Long) -> Unit
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var focused by remember { mutableStateOf(false) }
    // 遥控快进退的本地基准：positionMs prop 最旧 1 秒一拍，1 秒内连按多键会都基于
    // 同一个旧值而互相覆盖。手动 seek 后以本地值累加，播放器状态追上后（prop 更新）清除
    var manualPos by remember { mutableStateOf<Long?>(null) }
    // 追上即清（P0-3）：旧写法 `if (manualPos != null) return` 把逻辑写反，本地值写入后
    // 永不归空 → 进度条与手柄永久冻结在旧基准（下方时间数字仍在跳，看着像播放卡住）。
    // 判据：播放器上报的位置与本地基准差 <1.5s 即视为已追上，本地值立即交还给 positionMs。
    LaunchedEffect(positionMs, durationMs) {
        val local = manualPos
        if (local != null && kotlin.math.abs(positionMs - local) < 1_500L) manualPos = null
    }
    val effectivePos = manualPos ?: positionMs
    val fraction = dragFraction
        ?: if (durationMs > 0) (effectivePos.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val bufferedFraction =
        if (durationMs > 0) (bufferedPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val primary = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(13.dp))
            // 轨道底色：半透明白装饰色，与主题无关故不走 ThemeTokens（数值勿改，保持视觉一致）
            .background(Color(0x18FFFFFF))
            .drawBehind { if (focused) drawRect(primary.copy(alpha = 0.25f)) }
            // 左右各让出一个半拇指位：手柄在两端不会溢出被外层 clip 裁掉，
            // 且 tap/拖拽映射到同一内宽，点按位置与手柄中心一致
            .padding(horizontal = 7.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(if (downFocus != null) Modifier.focusProperties { down = downFocus } else Modifier)
            .focusable()
            .onKeyEvent { event ->
                if (durationMs <= 0) return@onKeyEvent false
                // 只消费左右键做 ±10s 微调；上下键放行给焦点系统，
                // 否则焦点会卡在进度条上无法移动到下方控制按钮（焦点陷阱）。
                val delta = when (event.key) {
                    Key.DirectionRight -> 10_000L
                    Key.DirectionLeft -> -10_000L
                    else -> return@onKeyEvent false
                }
                // 按下即生效、长按 repeat 连续步进（ACTION_UP 只消费不重复 seek）
                if (event.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) {
                    val base = manualPos ?: positionMs
                    val target = (base + delta).coerceIn(0L, durationMs)
                    manualPos = target
                    onSeek(target)
                }
                true
            }
            // 单输入节点内并行跑 tap 与横向拖拽两个手势，避免重复输入通道
            .pointerInput(durationMs) {
                coroutineScope {
                    launch {
                        detectTapGestures { off ->
                            if (durationMs > 0) {
                                val target = ((off.x / size.width).coerceIn(0f, 1f) * durationMs).toLong()
                                manualPos = target
                                onSeek(target)
                            }
                        }
                    }
                    launch {
                        detectHorizontalDragGestures(
                            onDragStart = { off -> dragFraction = (off.x / size.width).coerceIn(0f, 1f) },
                            onDragEnd = {
                                val f = dragFraction
                                dragFraction = null
                                if (f != null && durationMs > 0) {
                                    val target = (f * durationMs).toLong()
                                    manualPos = target
                                    onSeek(target)
                                }
                            },
                            onDragCancel = { dragFraction = null }
                        ) { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    }
                }
            }
    ) {
        val barWidth = maxWidth - 16.dp // 手柄在两端的半圆不会溢出到侧 padding 之外
        // 缓冲段：半透明主题色
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(bufferedFraction)
                .height(6.dp)
                .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                .background(primary.copy(alpha = 0.35f))
        )
        // 已播放段：主题色实心
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                .background(primary)
        )
        // 手柄：中心对准进度点，两端因外框 padding 不会出界
        Box(
            Modifier
                .size(16.dp)
                .align(Alignment.CenterStart)
                .offset(x = barWidth * fraction - 8.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}
