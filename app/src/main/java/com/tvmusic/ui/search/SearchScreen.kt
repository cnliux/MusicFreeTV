package com.tvmusic.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.model.SearchEntry
import com.tvmusic.ui.components.ChipRow
import com.tvmusic.ui.components.EmptyState
import com.tvmusic.ui.components.FilterChip
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.LoadingBox
import com.tvmusic.ui.components.MediaCard
import com.tvmusic.ui.components.SectionHeader
import com.tvmusic.ui.components.SongRow
import com.tvmusic.ui.components.SongRowStyle
import com.tvmusic.ui.components.TvKeyboard
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.ui.components.withPlatform
import com.tvmusic.model.DetailTarget
import com.tvmusic.ui.components.TvTextField
import com.tvmusic.ui.components.FavoriteButton
import com.tvmusic.ui.components.ModalVisibility
import com.tvmusic.ui.components.focusUpToActiveTab

/**
 * KTV 点歌风格搜索页：
 * - 顶部超大搜索框（遥控器输入友好）+ 大号「搜索」按钮
 * - 类型 / 音源 / 筛选排序收进一行横向滚动条，不占竖向空间
 * - 结果全宽：大字号歌单头 + 大号歌曲行（歌名 22sp），行内直接播放，右侧收藏
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onOpenDetail: (DetailTarget) -> Unit
) {
    val query by viewModel.query.collectAsState()
    val phase by viewModel.phase.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val history by viewModel.history.collectAsState()
    val loadingMore by viewModel.loadingMore.collectAsState()
    val selectedType by viewModel.selectedType.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val effectiveQuery by viewModel.effectiveQuery.collectAsState()
    val pinyinHits by viewModel.pinyinHits.collectAsState()
    var searchFocused by remember { mutableStateOf(false) }
    // 显式提交（搜索键/热门词/历史词/联想词）后，结果到达时把焦点送到第一条结果主体；
    // 边打字边自动搜索不抢焦点，避免打断输入。
    var focusFirstResult by remember { mutableStateOf(false) }
    val firstResultFocus = remember { FocusRequester() }
    LaunchedEffect(groups) {
        if (focusFirstResult && groups.any { it.entries.isNotEmpty() }) {
            kotlinx.coroutines.delay(80)
            runCatching { firstResultFocus.requestFocus() }
            focusFirstResult = false
        }
    }
    LaunchedEffect(phase) {
        if (phase is SearchPhase.NoResult) focusFirstResult = false
    }

    // 页面级保险：搜索页输入只走内置 26 键字母盘，系统软键盘一律不出现。
    // 输入框已用 readOnly 让系统不弹，这里只负责清掉"从别的页面带过来"的残留键盘
    // （设置页订阅 URL / 新建收藏夹弹框都会拉起输入法），否则半屏被占、方向键被 IME 吃掉。
    val ime = LocalSoftwareKeyboardController.current
    DisposableEffect(Unit) {
        ime?.hide()
        onDispose { ime?.hide() }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val compact = maxWidth < 1000.dp
    Row(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        // ── 左栏：搜索框 + 简化筛选（窄栏，按钮缩小防溢出）──
        Column(
            modifier = Modifier
                .weight(if (compact) 0.38f else 0.32f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(end = 20.dp, top = if (compact) 4.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
        ) {
            val focusManager = LocalFocusManager.current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    // 搜索框按 OK/回车直接跳到下方字母盘：遥控器少按一次 DOWN；
                    // 上键回当前页签（只读输入框在 Android 7 上会吞掉 UP，焦点困在框里）
                    .focusUpToActiveTab()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown &&
                            (ev.key == Key.DirectionCenter || ev.key == Key.Enter)
                        ) {
                            focusManager.moveFocus(FocusDirection.Down)
                            true
                        } else false
                    }
            ) {
                TvTextField(
                    value = query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .onFocusChanged { searchFocused = it.isFocused },
                    placeholder = "歌名 / 歌手 / 拼音首字母",
                    // 淡色提示：必须明显弱于真实输入，否则用户会以为框里已经有内容
                    placeholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    placeholderFontSize = 14.sp,
                    // 搜索页自带 26 键字母盘，系统软键盘（真机是搜狗）会吃掉半屏 + 抢方向键，一律禁用
                    imeEnabled = false,
                    textStyle = MaterialTheme.typography.bodyLarge
                )
            }

            // 拼音联想：输入 zjl 立刻（零网络）列出本地命中的中文词，点一下即按该词搜。
            // 固定预留高度：出现/消失时下方键盘不跳位，D-pad 肌肉记忆不被打断。
            Box(Modifier.fillMaxWidth().height(if (compact) 18.dp else 40.dp), contentAlignment = Alignment.CenterStart) {
                when {
                    suggestions.isNotEmpty() -> ChipRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(0.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        suggestions.forEach { w ->
                            KtvChip(label = w, onSelect = {
                                focusFirstResult = true
                                viewModel.useHistory(w)
                            })
                        }
                    }
                    // 空态填一句淡色说明（常驻可见，比只在空框里出现的 placeholder 更容易被读到）：
                    // 盘面只有 26 个字母，用户不点一下是不知道能这么搜的。
                    else -> Text(
                        if (searchFocused) "按 OK 进入键盘 · 支持拼音首字母，如 zjl → 周杰伦"
                        else "支持拼音首字母搜索，如 zjl → 周杰伦",
                        fontSize = if (compact) 11.sp else 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }
            }

            // 左栏固定为「搜索框 + 26 键字母盘」：搜索页所有时间都在输入，
            // 类型/筛选类控件已全部移除（默认搜歌曲已覆盖 99% 场景），右侧留给内容。
            TvKeyboard(
                // 一律走 ViewModel 现值拼接，不闭包捕获 query：快速连按两键时
                // 捕获旧值会丢字/重字（StateFlow 是唯一真相源）
                onText = {
                    focusFirstResult = false
                    viewModel.appendText(it)
                },
                onBackspace = {
                    focusFirstResult = false
                    viewModel.backspace()
                },
                onClear = {
                    focusFirstResult = false
                    viewModel.clearQuery()
                },
                onSubmit = {
                    focusFirstResult = true
                    viewModel.submit()
                },
                compact = compact
            )
        }

        // ── 右栏：结果区（占大头）──
        Column(
            modifier = Modifier
                .weight(if (compact) 0.62f else 0.68f)
                .fillMaxHeight()
                .padding(start = 20.dp)
        ) {
            // 拼音输入期间的右侧实时内容：还没触发/没拿到插件结果时，用本地收藏 + 播放历史
            // 里声母命中的条目填住右侧，避免用户敲 `zjl` 时右侧一片空白。
            // 插件一旦返回结果就立刻让位给结果区；搜索中但一个音源都没回来时也继续显示，
            // 这样"边敲边出内容"的实时感不会在 500ms 防抖之后突然断掉。
            val p = phase
            val localFirst = pinyinHits.isNotEmpty() &&
                (p is SearchPhase.Idle || p is SearchPhase.NoResult ||
                    (p is SearchPhase.Searching && groups.isEmpty()))
            if (localFirst) {
                PinyinRelatedPanel(query, pinyinHits)
            } else when (val ph = phase) {
                is SearchPhase.Idle -> HistoryPanel(
                    viewModel = viewModel,
                    history = history,
                    query = query,
                    onPickWord = { w ->
                        focusFirstResult = true
                        viewModel.useHistory(w)
                    }
                )
                is SearchPhase.NoResult -> EmptyState(ph.message, actionLabel = "重试", onAction = {
                    focusFirstResult = true
                    viewModel.submit()
                })
                else -> {
                    val s = ph as? SearchPhase.Searching
                    if (s != null && groups.isEmpty()) {
                        LoadingBox(Modifier.weight(1f).fillMaxWidth())
                    } else {
                        Column(Modifier.weight(1f)) {
                            if (s != null) {
                                // 拼音展开时明确告诉用户"实际搜的是哪个词"，否则他会以为自己敲的
                                // 那串字母真被插件认得了（展开错了他也能立刻看出来并改输入）
                                val expanded = effectiveQuery.isNotBlank() && effectiveQuery != query.trim()
                                Text(
                                    (if (expanded) "拼音「$query」→ 已按「$effectiveQuery」搜索 · " else "") +
                                        if (s.done < s.total)
                                            "正在搜索 ${s.done}/${s.total} 个音源…（结果边到边显示）"
                                        else
                                            "正在整理已返回的结果…",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                            ResultsPanel(
                                groups = groups,
                                type = selectedType,
                                searchKey = effectiveQuery,
                                loadingMore = loadingMore,
                                firstResultFocus = firstResultFocus,
                                onLoadMore = viewModel::loadMore,
                                onRetry = viewModel::retry,
                                onPlay = viewModel::play,
                                onOpenDetail = { entry ->
                                    viewModel.openDetail(entry)?.let(onOpenDetail)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

/** 结果面板：站点过滤条 + 全部收藏 + 大号结果列表。 */
@Composable
private fun ColumnScope.ResultsPanel(
    groups: List<SearchGroup>,
    type: String,
    searchKey: String,
    loadingMore: String?,
    firstResultFocus: FocusRequester,
    onLoadMore: (SearchGroup) -> Unit,
    onRetry: (SearchGroup) -> Unit,
    onPlay: (SearchEntry) -> Unit,
    onOpenDetail: (SearchEntry) -> Unit
) {
    // 结果内站点过滤：仅过滤已返回的分组，不重新请求
    val plugins = remember(groups) { groups.map { it.plugin }.distinct() }
    var selectedPlugin by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(plugins) { if (plugins.isEmpty()) selectedPlugin = null }

    val playback = com.tvmusic.core.TvMusicApp.from(
        androidx.compose.ui.platform.LocalContext.current
    ).playback
    val favorites by playback.favorites.collectAsState()
    val favKeys = remember(favorites) { playback.favoriteKeys() }
    var showCollectAll by remember { mutableStateOf(false) }
    // 单曲收藏弹层目标：null 表示未打开
    var pickFavItem by remember { mutableStateOf<org.json.JSONObject?>(null) }

    // 当前过滤结果中可收藏的曲目（仅歌曲类型；补全 platform 保证收藏后可回放）
    val visibleSongs = remember(groups, selectedPlugin, type) {
        if (type != "music") emptyList()
        else (if (selectedPlugin == null) groups else groups.filter { it.plugin == selectedPlugin })
            .flatMap { g -> g.entries.map { e -> withPlatform(e.raw, e.plugin) } }
    }

    Column(Modifier.weight(1f)) {
        if (plugins.size > 1) {
            ChipRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                contentPadding = PaddingValues(0.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    label = "全部结果",
                    selected = selectedPlugin == null,
                    onClick = { selectedPlugin = null }
                )
                plugins.forEach { p ->
                    FilterChip(
                        label = p,
                        selected = p == selectedPlugin,
                        onClick = { selectedPlugin = p }
                    )
                }
            }
        }
        if (visibleSongs.isNotEmpty()) {
            GlassButton(
                onClick = { showCollectAll = true },
                modifier = Modifier.padding(top = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
            ) { _ ->
                Text(
                    "♡ 全部收藏（${visibleSongs.size}）",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 18.sp
                )
            }
        }
        KtvResultList(
            groups = if (selectedPlugin == null) groups else groups.filter { it.plugin == selectedPlugin },
            type = type,
            searchKey = searchKey,
            loadingMore = loadingMore,
            favKeys = favKeys,
            firstResultFocus = firstResultFocus,
            onLoadMore = onLoadMore,
            onRetry = onRetry,
            onPlay = onPlay,
            onPickFav = { pickFavItem = it },
            onOpenDetail = onOpenDetail
        )
    }

    ModalVisibility(showCollectAll) {
        com.tvmusic.ui.components.CollectSongsDialog(
            entries = visibleSongs,
            playback = playback,
            onDismiss = { showCollectAll = false }
        )
    }
    ModalVisibility(pickFavItem != null) {
        pickFavItem?.let { item ->
            com.tvmusic.ui.components.PickFavDialog(
                item = item,
                playback = playback,
                onDismiss = { pickFavItem = null }
            )
        }
    }
}
