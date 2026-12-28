package com.tvmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.player.PlayerManager
import com.tvmusic.player.QueueEntry

/** 迷你播放条宿主：只在自身作用域订阅 uiState，秒级进度刷新不波及 App 外壳。 */
@Composable
fun MiniPlayerHost(visible: Boolean, onOpenPlayer: () -> Unit) {
    if (!visible) return
    val ps by PlayerManager.uiState.collectAsState()
    val current = ps.current ?: return
    MiniPlayerBar(
        entry = current,
        isPlaying = ps.isPlaying,
        positionMs = ps.positionMs,
        durationMs = ps.durationMs,
        lyricLine = ps.lrcLines.getOrNull(ps.lrcIndex)?.text ?: "",
        sourceLabel = ps.sourceLabel,
        onPrev = { PlayerManager.prev() },
        onToggle = { PlayerManager.playPause() },
        onNext = { PlayerManager.next() },
        onClick = onOpenPlayer
    )
}

@Composable
private fun MiniPlayerBar(
    entry: QueueEntry,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyricLine: String,
    sourceLabel: String? = null,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
    ) {
        // 顶部细分割线 + 进度
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x1FFFFFFF))
        )
        LinearProgressIndicator(
            progress = { if (durationMs > 0) positionMs.toFloat() / durationMs else 0f },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = primary,
            trackColor = Color(0x22FFFFFF)
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 900.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 12.dp else 24.dp, vertical = 10.dp)
                    // 整行点击进入播放器页（pointerInput 不注册焦点，不干扰遥控 OK 键在
                    // 操控按钮间的移动）；⏮/⏯/⏭ 按钮自身的 clickable 会消费各自点击，
                    // 不会冒泡触发本 tap——只有按钮以外的区域（来源标签/封面/歌名/歌词行）点击才进入播放页。
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onClick() })
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 最左：来源标签（插件名 · 歌单名，两行小字靠右贴近封面；无来源时占位保持布局平衡）
                if (!compact) {
                    val srcParts = sourceLabel?.split(" · ", limit = 2)
                    Column(
                        modifier = Modifier.width(150.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = srcParts?.getOrNull(0) ?: "　",
                            color = primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = srcParts?.getOrNull(1) ?: "　",
                            color = Color(0x99FFFFFF),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }

                // 左：封面（点击进入播放器）
                Artwork(
                    entry.artwork,
                    Modifier
                        .size(if (compact) 44.dp else 52.dp)
                        .clip(CircleShape)
                        .tvFocus(circle = true)
                        .clickable(onClick = onClick)
                )

                // 中：歌名 + 当前歌词行（可聚焦：遥控器 OK 直接展开播放页）
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(max = 360.dp)
                        .tvFocus(1.02f, shapeOverride = RoundedCornerShape(8.dp))
                        .clickable(onClick = onClick)
                        .semantics { contentDescription = "打开播放页" }
                        .padding(horizontal = if (compact) 10.dp else 20.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = entry.title.ifBlank { "未知歌曲" },
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = lyricLine.ifBlank {
                            if (isPlaying) entry.artist.ifBlank { "正在播放" } else "已暂停"
                        },
                        color = if (lyricLine.isNotBlank()) com.tvmusic.ui.theme.LyricSettings.parseColor()
                        else Color(0xAAFFFFFF),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 右：操作按钮（玻璃胶囊，播放键大一圈）
                MiniControl("⏮", desc = "上一首", size = if (compact) 44.dp else 48.dp, onClick = onPrev)
                GlassButton(
                    onClick = onToggle,
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .size(if (compact) 52.dp else 56.dp)
                        .semantics { contentDescription = if (isPlaying) "暂停" else "播放" },
                    contentPadding = PaddingValues(0.dp)
                ) { _ ->
                    Text(
                        if (isPlaying) "⏸" else "▶",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 24.sp
                    )
                }
                MiniControl("⏭", desc = "下一首", size = if (compact) 44.dp else 48.dp, onClick = onNext)
            }
        }
    }
}

@Composable
private fun MiniControl(symbol: String, desc: String, size: Dp = 48.dp, onClick: () -> Unit) {
    GlassButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = desc },
        contentPadding = PaddingValues(0.dp)
    ) { _ -> Text(symbol, color = Color.White, fontSize = 24.sp) }
}
