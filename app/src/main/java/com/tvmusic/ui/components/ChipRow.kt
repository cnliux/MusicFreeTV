package com.tvmusic.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 横向可滚动 chip 行：普通 Row + horizontalScroll，替代常驻导航/筛选条上的 LazyRow。
 *
 * 背景：AGENTS.md 焦点红线——常驻顶栏/导航类焦点元素禁用 Lazy 容器（懒加载作用域
 * 会吞掉初始焦点并让 D-pad 焦点搜索困在空作用域）。插件页签、推荐标签、我的歌单页签、
 * 搜索结果音源过滤都是常驻导航，统一走本组件；内容卡片横排仍用 LazyRow。
 */
@Composable
fun ChipRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 4.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(10.dp),
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
