package com.tvmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.ui.theme.LocalThemeTokens

/** 主题化卡片容器：圆角跟随 ThemeTokens.radius，背景走 surface。 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalThemeTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.radius))
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        content = content
    )
}

/** 可选中的方块 chip（设置页音质/歌词颜色等）：选中态用 primaryContainer。 */
@Composable
fun SelectableChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    selectedContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    unselectedContainer: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) selectedContainer else unselectedContainer)
            .tvFocus(shapeOverride = shape)
            .clickable(onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** 文字版可选 chip。 */
@Composable
fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    selectedContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    unselectedContainer: Color = MaterialTheme.colorScheme.surfaceVariant,
    selectedContent: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    unselectedContent: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize: TextUnit = 14.sp
) {
    SelectableChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        contentPadding = contentPadding,
        selectedContainer = selectedContainer,
        unselectedContainer = unselectedContainer
    ) {
        Text(
            label,
            color = if (selected) selectedContent else unselectedContent,
            fontSize = fontSize
        )
    }
}
