package com.tvmusic.ui.player

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.player.PlayerManager
import com.tvmusic.ui.components.LyricLineBlock
import com.tvmusic.ui.theme.LyricSettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 播放页内嵌逐行歌词：跟随当前行居中滚动，当前行高亮；手动拖动后暂停自动滚动 4 秒。 */
@Composable
internal fun PlayerLyricLines(modifier: Modifier = Modifier) {
    // 只订阅歌词列表与当前行：每秒进度 ticker 不再触发歌词子树重组
    val lrcState by remember {
        PlayerManager.uiState
            .map { it.lrcLines to it.lrcIndex }
            .distinctUntilChanged()
    }.collectAsState(initial = PlayerManager.uiState.value.let { it.lrcLines to it.lrcIndex })
    val lines = lrcState.first
    val currentIndex = lrcState.second
    val cfg by LyricSettings.config.collectAsState()
    val lrcColor = LyricSettings.parseColor()
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var manualScrollUntil by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) {
        if (dragged) manualScrollUntil = android.os.SystemClock.elapsedRealtime() + 4_000L
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val lineHeightPx = with(density) { (cfg.fontSizeSp * 1.6f + 20f).dp.roundToPx() }
        val centerOffset = -((constraints.maxHeight - lineHeightPx) / 2).coerceAtLeast(0)
        LaunchedEffect(currentIndex) {
            if (currentIndex !in lines.indices) return@LaunchedEffect
            if (android.os.SystemClock.elapsedRealtime() < manualScrollUntil) return@LaunchedEffect
            // 列表前有一个 60.dp Spacer 占位（index 0），歌词行实际从 index 1 开始
            val target = currentIndex + 1
            // 跨行 seek 时直接跳转，避免 animateScrollToItem 长距离滚动卡顿/耗时
            if (kotlin.math.abs(target - listState.firstVisibleItemIndex) > 4) {
                listState.scrollToItem(target, centerOffset)
            } else {
                listState.animateScrollToItem(target, centerOffset)
            }
        }
        if (lines.isEmpty()) {
            Text("暂无歌词", color = lrcColor.copy(alpha = 0.45f), fontSize = 15.sp)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item { Spacer(Modifier.height(60.dp)) }
                itemsIndexed(lines, key = { i, line -> "${line.timeMs}_$i" }) { i, line ->
                    val isCurrent = i == currentIndex
                    androidx.compose.foundation.layout.Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            // M12：行间距从 6dp 增至 10dp（TV 远距离阅读更舒适），当前行放大+全不透明，
                            // 非当前行降低透明度至 0.5（原 0.6 偏亮，对比度不够）
                            .padding(vertical = 10.dp)
                            .graphicsLayer {
                                if (isCurrent) {
                                    alpha = 1f
                                    scaleX = 1.05f
                                    scaleY = 1.05f
                                } else {
                                    alpha = 0.5f
                                }
                            }
                    ) {
                        // 主文案 + 译文统一走 LyricLineBlock 渲染
                        LyricLineBlock(line, isCurrent, lrcColor, cfg.fontSizeSp.toFloat())
                    }
                }
                item { Spacer(Modifier.height(60.dp)) }
            }
        }
    }
}
