package com.tvmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 歌曲行视觉变体：Compact=歌单/队列/历史；Ktv=搜索结果大号行。 */
enum class SongRowStyle { Compact, Ktv }

/**
 * 统一歌曲行：可点击主体 + 兄弟节点 trailing 操作。
 *
 * 背景：旧实现有 MusicRow / KtvSongRow / QueueRow / HistoryRow 四套，且 KtvSongRow 的收藏
 * 按钮、HistoryRow 的移除按钮都嵌在整行 clickable 内——可点击行里再放独立焦点节点，
 * D-pad 命中不稳定。这里固定结构为「外层 Row：可点击主体 weight(1f) + trailing 兄弟」，
 * 从根上避免嵌套焦点；leading/bodyTrailing 只放非焦点内容（勾选框、序号、正在播放标记）。
 */
@Composable
fun SongRow(
    title: String,
    artist: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bodyModifier: Modifier = Modifier,
    style: SongRowStyle = SongRowStyle.Compact,
    index: Int? = null,
    album: String? = null,
    artwork: String? = null,
    plugin: String = "",
    leading: (@Composable RowScope.() -> Unit)? = null,
    bodyTrailing: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    containerColor: Color? = null,
    titleColor: Color? = null,
    subtitleColor: Color? = null,
    shape: Shape? = null,
    outerPadding: PaddingValues = PaddingValues(
        horizontal = 28.dp,
        vertical = if (style == SongRowStyle.Ktv) 3.dp else 4.dp
    ),
    bodyPadding: PaddingValues = if (style == SongRowStyle.Ktv) {
        PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    } else {
        PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    }
) {
    val rowShape = shape ?: if (style == SongRowStyle.Ktv) RoundedCornerShape(24.dp) else RoundedCornerShape(8.dp)
    val bg = containerColor ?: if (style == SongRowStyle.Ktv) {
        val primary = MaterialTheme.colorScheme.primary
        val alphaTier = when (plugin) {
            "kugou" -> 0
            "kuwo" -> 1
            "qq" -> 2
            "netease" -> 0
            "migu" -> 1
            "bilibili" -> 2
            else -> plugin.length % 3
        }
        val baseAlpha = if (plugin.isNotBlank()) 0.22f + (alphaTier * 0.08f) else 0.25f
        primary.copy(alpha = baseAlpha.coerceIn(0.15f, 0.4f))
    } else {
        MaterialTheme.colorScheme.surface
    }
    val tColor = titleColor ?: if (style == SongRowStyle.Ktv) Color.White else MaterialTheme.colorScheme.onSurface
    val sColor = subtitleColor ?: if (style == SongRowStyle.Ktv) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier.fillMaxWidth().padding(outerPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(bodyModifier)
                // 行主体与 trailing 是兄弟焦点节点：主体不做焦点缩放，避免放大后压到右侧收藏/移除按钮，
                // 也避免缩放内容被外层 clip 裁掉左侧文字；焦点反馈由边框/发光承担。
                .tvFocus(scaleOverride = 1f, shapeOverride = rowShape)
                .clip(rowShape)
                .background(bg)
                .clickable(onClick = onClick)
                .padding(bodyPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke(this)
            if (index != null) {
                Text(
                    text = (index + 1).toString().padStart(2, '0'),
                    color = sColor,
                    fontSize = 14.sp,
                    modifier = Modifier.width(36.dp)
                )
            }
            if (!artwork.isNullOrBlank()) {
                Artwork(artwork, Modifier.size(if (style == SongRowStyle.Ktv) 52.dp else 44.dp))
                Spacer(Modifier.width(if (style == SongRowStyle.Ktv) 14.dp else 12.dp))
            }
            if (style == SongRowStyle.Ktv) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        fontSize = 20.sp,
                        color = tColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (artist.isNotBlank()) {
                        Text(
                            artist,
                            fontSize = 15.sp,
                            color = sColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    title,
                    color = tColor,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 16.dp)
                )
                if (artist.isNotBlank()) {
                    Text(
                        artist,
                        color = sColor,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1.1f, fill = false).padding(end = 16.dp)
                    )
                }
                if (!album.isNullOrBlank()) {
                    Text(
                        album,
                        color = sColor,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 16.dp)
                    )
                }
            }
            bodyTrailing?.invoke(this)
        }
        trailing?.invoke(this)
    }
}
