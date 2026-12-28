package com.tvmusic.ui.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.core.TvMusicApp
import com.tvmusic.ui.components.Artwork
import com.tvmusic.ui.components.BackTopBar
import com.tvmusic.ui.components.CollectSongsDialog
import com.tvmusic.ui.components.DialogTextButton
import com.tvmusic.ui.components.ErrorBox
import com.tvmusic.ui.components.LoadMoreFooter
import com.tvmusic.ui.components.LoadingBox
import com.tvmusic.ui.components.PickFavDialog
import com.tvmusic.ui.components.SongRow
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.ui.components.withPlatform
import org.json.JSONObject
import com.tvmusic.ui.components.FavoriteButton
import com.tvmusic.ui.components.ModalVisibility
import com.tvmusic.ui.components.FavListPickRow
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun SheetScreen(
    viewModel: SheetViewModel,
    onBack: () -> Unit
) {
    val title by viewModel.title.collectAsState()
    val artwork by viewModel.artwork.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val loadingMore by viewModel.loadingMore.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val error by viewModel.error.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()

    val playback = TvMusicApp.from(LocalContext.current).playback
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // 接近底部自动加载下一页（保留底部手动「加载更多」兜底；VM 侧有 loading/isEnd 防重入）
    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }.distinctUntilChanged().collect { (last, total) ->
            if (last >= 0 && total > 0 && last >= total - 6) viewModel.loadMore()
        }
    }
    val favorites by playback.favorites.collectAsState()
    // 收藏主键集合（任一收藏变化时重算），供行级 ♡ 状态判断
    val favKeys = remember(favorites) { playback.favoriteKeys() }
    // 收藏用条目：补全 platform 字段，保证收藏后能在"我的歌单"里正常回放
    val savableEntries = remember(entries) {
        entries.map { withPlatform(it, viewModel.pluginName) }
    }
    var showCollectAll by remember { mutableStateOf(false) }
    // 单曲收藏弹层目标：null 表示未打开；点击行尾 ♡ 时填入待收藏曲目
    var pickFavItem by remember { mutableStateOf<JSONObject?>(null) }
    // 打开单曲收藏弹层的 ♡ 按钮焦点：关闭弹层后归还到它，而不是跳到顶栏「全部收藏」
    var pickFavFocus by remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
    val favAllFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val restoreFocus = com.tvmusic.ui.components.rememberModalFocusReturn()
    val fallbackFocus = com.tvmusic.ui.components.LocalFocusFallback.current?.value

    Column(Modifier.fillMaxSize()) {
        BackTopBar(
            title = title.ifBlank { "详情" },
            onBack = onBack,
            titleSize = 24.sp,
            trailing = {
                if (entries.isNotEmpty()) {
                    DialogTextButton(
                        "▶ 播放全部",
                        onClick = viewModel::playAll,
                        textColor = MaterialTheme.colorScheme.primary
                    )
                    DialogTextButton(
                        "♡ 全部收藏",
                        onClick = { showCollectAll = true },
                        modifier = Modifier.focusRequester(favAllFocus)
                    )
                }
            }
        )

        when {
            loading -> LoadingBox()
            error != null && entries.isEmpty() -> ErrorBox(error, onRetry = viewModel::retry)
            else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item(key = "header") {
                    DetailHeader(
                        artwork = artwork,
                        title = title,
                        count = entries.size,
                        source = viewModel.pluginName
                    )
                }
                // key 拼 index 兜底：翻页边界同曲会导致 primaryKey 重复，违反 Lazy 列表唯一 key 规则（R1）
                itemsIndexed(entries, key = { i, item -> "${i}_${playback.primaryKey(item)}" }) { index, item ->
                    val key = playback.primaryKey(item)
                    val fav = key in favKeys
                    val heartFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                    // 统一 SongRow：可点击主体 + 收藏按钮兄弟节点（避免嵌套焦点）
                    SongRow(
                        index = index,
                        title = item.optString("title"),
                        artist = item.optString("artist"),
                        album = item.optString("album"),
                        onClick = { viewModel.play(index) },
                        outerPadding = PaddingValues(horizontal = 28.dp, vertical = 4.dp),
                        trailing = {
                            FavoriteButton(
                                favorited = fav,
                                onClick = {
                                    pickFavFocus = heartFocus
                                    pickFavItem = savableEntries[index]
                                },
                                modifier = Modifier.padding(start = 8.dp).focusRequester(heartFocus),
                                iconSize = 18.sp,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    )
                }
                item(key = "footer") {
                    LoadMoreFooter(
                        loading = loadingMore,
                        hasMore = hasMore,
                        error = error,
                        allLoadedText = if (entries.isNotEmpty()) "— 已加载全部 ${entries.size} 首 —" else null,
                        onLoadMore = viewModel::loadMore
                    )
                }
            }
        }
    }

    ModalVisibility(showCollectAll) {
        CollectSongsDialog(
            entries = savableEntries,
            playback = playback,
            sheetName = title, // 预填歌单名到新建收藏夹输入框，不自动新建
            onDismiss = {
                showCollectAll = false
                restoreFocus(favAllFocus)
            }
        )
    }
    ModalVisibility(pickFavItem != null) {
        pickFavItem?.let { item ->
            PickFavDialog(
                item = item,
                playback = playback,
                onDismiss = {
                    pickFavItem = null
                    restoreFocus(pickFavFocus ?: if (entries.isNotEmpty()) favAllFocus else fallbackFocus)
                }
            )
        }
    }
}

@Composable
private fun DetailHeader(artwork: String, title: String, count: Int, source: String = "") {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Artwork(artwork, Modifier.size(96.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = title.ifBlank { "详情" },
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (source.isNotBlank()) "来源 $source · 共 $count 首" else "共 $count 首",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}