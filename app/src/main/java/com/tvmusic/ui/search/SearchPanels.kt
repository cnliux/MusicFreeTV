package com.tvmusic.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.model.SearchEntry
import com.tvmusic.ui.components.ChipRow
import com.tvmusic.ui.components.FavoriteButton
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.MediaCard
import com.tvmusic.ui.components.SectionHeader
import com.tvmusic.ui.components.SongRow
import com.tvmusic.ui.components.SongRowStyle
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.ui.components.withPlatform

/** M14：热门搜索占位词——取自 SearchViewModel.HOT_SEARCH_WORDS（同时是拼音联想的兜底语料）。 */
private val HOT_SEARCHES get() = SearchViewModel.HOT_SEARCH_WORDS

/** KTV 大号结果列表：复用分页与行类型逻辑，行渲染换为大字号样式。 */
@Composable
internal fun KtvResultList(
    groups: List<SearchGroup>,
    type: String,
    searchKey: String,
    loadingMore: String?,
    favKeys: Set<String>,
    firstResultFocus: FocusRequester,
    onLoadMore: (SearchGroup) -> Unit,
    onRetry: (SearchGroup) -> Unit,
    onPlay: (SearchEntry) -> Unit,
    onPickFav: (org.json.JSONObject) -> Unit,
    onOpenDetail: (SearchEntry) -> Unit
) {
    val rows = remember(groups, loadingMore, type) {
        val used = HashSet<String>()
        // 生成全局唯一的稳定 key：同一内容条目重复出现时追加序号，避免 LazyColumn key 冲突崩溃
        fun uniqueKey(base: String): String {
            var k = base
            var n = 1
            while (!used.add(k)) k = "$base#${n++}"
            return k
        }
        groups.flatMap { g ->
            buildList {
                add(ResultRow.Header(uniqueKey("header_" + g.plugin), g))
                if (type == "music") {
                    g.entries.forEach { e ->
                        add(ResultRow.Song(uniqueKey("song_" + e.plugin + "_" + e.id), e))
                    }
                } else {
                    add(ResultRow.Cards(uniqueKey("cards_" + g.plugin), g.entries))
                }
                when {
                    g.error != null -> add(
                        ResultRow.Button(uniqueKey("btn_" + g.plugin), "重试", g, isError = true)
                    )
                    !g.isEnd -> add(
                        ResultRow.Button(
                            uniqueKey("btn_" + g.plugin),
                            if (loadingMore == g.plugin) "加载中…" else "加载更多",
                            g,
                            isError = false
                        )
                    )
                    else -> add(ResultRow.End(uniqueKey("end_" + g.plugin), g.entries.size))
                }
            }
        }
    }

    val firstSongKey = remember(rows) { rows.firstOrNull { it is ResultRow.Song }?.key }

    // 渲染分页（仅 UI 层）：初始 50 行，滚动接近末尾时继续放量；新搜索/切换类型时重置
    var visibleCount by remember { mutableIntStateOf(INITIAL_VISIBLE_ROWS) }
    LaunchedEffect(searchKey, type) { visibleCount = INITIAL_VISIBLE_ROWS }

    val listState = rememberLazyListState()
    val nearEnd by remember(rows) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= 0 && last >= visibleCount - 8 && visibleCount < rows.size
        }
    }
    LaunchedEffect(nearEnd) {
        if (nearEnd) visibleCount = (visibleCount + PAGE_STEP_ROWS).coerceAtMost(rows.size)
    }

    val shown = rows.take(visibleCount)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        itemsIndexed(shown, key = { _, row -> row.key }) { _, row ->
            when (row) {
                is ResultRow.Header -> {
                    val g = row.g
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // KTV 大号分组头：色条 + 大字号音源名
                        Box(
                            Modifier
                                .padding(start = 28.dp)
                                .size(width = 5.dp, height = 22.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(3.dp)
                                )
                        )
                        Text(
                            g.plugin,
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                        Text(
                            "第 ${g.page} 页 · ${g.entries.size} 条" +
                                if (g.isEnd) " · 已到底" else "",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp)
                        )
                    }
                }
                is ResultRow.Song -> {
                    val entry = row.e
                    val favRaw = remember(entry) { withPlatform(entry.raw, entry.plugin) }
                    val favKey = remember(favRaw) { com.tvmusic.data.PlaybackStore.favKeyOf(favRaw) }
                    SongRow(
                        style = SongRowStyle.Ktv,
                        title = entry.title,
                        artist = entry.artist,
                        artwork = entry.artwork,
                        plugin = entry.plugin,
                        bodyModifier = if (row.key == firstSongKey) Modifier.focusRequester(firstResultFocus) else Modifier,
                        onClick = { onPlay(entry) },
                        bodyTrailing = {
                            Text(
                                "▶ 播放",
                                fontSize = 14.sp,
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.padding(end = 10.dp)
                            )
                        },
                        trailing = {
                            FavoriteButton(
                                favorited = favKey in favKeys,
                                onClick = { onPickFav(favRaw) },
                                modifier = Modifier.padding(start = 4.dp),
                                iconSize = 22.sp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    )
                }
                is ResultRow.Cards -> {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(
                            row.entries,
                            key = { i, e -> "c_${i}_${e.plugin}-${e.id}-${e.name}" }
                        ) { _, e ->
                            MediaCard(
                                title = e.name.ifBlank { e.title },
                                subtitle = cardSubtitle(e),
                                artwork = e.avatar.ifBlank { e.artwork },
                                onClick = { onOpenDetail(e) }
                            )
                        }
                    }
                }
                is ResultRow.Button -> {
                    GlassButton(
                        onClick = { if (row.isError) onRetry(row.g) else onLoadMore(row.g) },
                        modifier = Modifier.padding(start = 28.dp, top = 8.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 7.dp)
                    ) { _ ->
                        Text(row.label, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp)
                    }
                }
                is ResultRow.End -> {
                    Text(
                        "— 到底 —",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

private fun cardSubtitle(e: SearchEntry): String = when (e.type) {
    "artist" -> buildList {
        if (e.worksNum > 0) add("作品 ${e.worksNum}")
        if (e.descriptionText.isNotBlank()) add(e.descriptionText)
    }.firstOrNull() ?: e.plugin
    "album" -> e.artist.ifBlank { e.descriptionText }.ifBlank { e.plugin }
    else -> e.descriptionText.ifBlank { e.artist }.ifBlank { e.plugin }
}

/** 渲染分页常量。 */
private const val INITIAL_VISIBLE_ROWS = 50
private const val PAGE_STEP_ROWS = 50

private sealed interface ResultRow {
    /** LazyColumn 稳定 key（构建时全局去重）。 */
    val key: String

    data class Header(override val key: String, val g: SearchGroup) : ResultRow
    data class Song(override val key: String, val e: SearchEntry) : ResultRow
    data class Cards(override val key: String, val entries: List<SearchEntry>) : ResultRow
    data class Button(override val key: String, val label: String, val g: SearchGroup, val isError: Boolean) : ResultRow
    data class End(override val key: String, val count: Int) : ResultRow
}

@Composable
internal fun HistoryPanel(
    viewModel: SearchViewModel,
    history: List<String>,
    query: String,
    onPickWord: (String) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("搜索历史", fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
            if (history.isNotEmpty()) {
                GlassButton(
                    onClick = viewModel::clearHistory,
                    modifier = Modifier.padding(start = 16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                ) { _ -> Text("清空", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp) }
            }
        }
        if (history.isEmpty()) {
            Text(
                "暂无搜索历史",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp)
            )
        } else {
            ChipRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                history.take(8).forEach { w ->
                    KtvChip(label = w, onSelect = { onPickWord(w) }, onClose = { viewModel.removeHistory(w) })
                }
            }
        }

        Box(Modifier.padding(top = 20.dp)) {
            SectionHeader("热门搜索")
        }
        val hot = HOT_SEARCHES
        ChipRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            hot.forEach { w ->
                KtvChip(label = w, onSelect = { onPickWord(w) }, onClose = null)
            }
        }
        if (query.isNotBlank()) {
            Text(
                "按回车或点「搜索」开始查找“$query”",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp).padding(top = 20.dp)
            )
        }
    }
}

/**
 * 拼音输入期间的右侧实时面板：收藏 + 播放历史里声母命中的条目，点击即播。
 *
 * 存在的意义：用户敲 `zjl` 时插件往往还没返回（或本地根本没听过这串声母、压根没发请求），
 * 右侧若一片空白会让人以为键盘没生效。这里用本地数据即时填内容，纯内存查找、零网络。
 */
@Composable
internal fun PinyinRelatedPanel(query: String, hits: List<org.json.JSONObject>) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("拼音「$query」的相关内容", fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "来自收藏与播放历史",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(hits, key = { "pyh_${it.optString("platform")}::${it.optString("id")}::${it.optString("title")}" }) { o ->
                val plugin = o.optString("platform", "")
                SongRow(
                    style = SongRowStyle.Ktv,
                    title = o.optString("title"),
                    artist = o.optString("artist", ""),
                    artwork = o.optString("artwork", ""),
                    plugin = plugin,
                    onClick = {
                        if (plugin.isBlank()) return@SongRow
                        val qe = com.tvmusic.player.QueueEntry(plugin, o)
                        com.tvmusic.player.PlayerManager.play(
                            plugin, qe, listOf(qe), 0, source = "$plugin · 拼音相关"
                        )
                    },
                    bodyTrailing = {
                        Text(
                            "▶ 播放",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.padding(end = 10.dp)
                        )
                    }
                )
            }
        }
    }
}

/**
 * M24：关闭按钮从「嵌套在可点击 Row 内」改为「兄弟节点」。
 * 原实现两个焦点节点嵌套，D-pad 命中依赖内部 focus 搜索顺序，易出现
 * "看得到 × 却选不中"（与 SheetScreen 收藏按钮同类问题，已用兄弟结构修复）。
 * 无 onClose 时保持单一焦点节点，视觉与原样式一致。
 */
@Composable
internal fun KtvChip(label: String, onSelect: () -> Unit, onClose: (() -> Unit)? = null) {
    if (onClose == null) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .tvFocus(shapeOverride = RoundedCornerShape(18.dp))
                .clickable(onClick = onSelect)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
        }
        return
    }
    // 有删除按钮：胶囊背景 + 两个并列的焦点兄弟节点（标签区 / 删除区）
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .tvFocus(shapeOverride = RoundedCornerShape(18.dp))
                .clickable(onClick = onSelect)
                .padding(start = 18.dp, top = 9.dp, bottom = 9.dp, end = 8.dp)
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .tvFocus(shapeOverride = RoundedCornerShape(8.dp))
                .clickable(onClick = onClose)
                .padding(horizontal = 5.dp, vertical = 4.dp)
                .padding(end = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "×",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 16.sp,
                modifier = Modifier.semantics { contentDescription = "删除 $label" }
            )
        }
    }
}
