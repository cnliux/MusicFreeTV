package com.tvmusic.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.model.HomeSection
import com.tvmusic.model.PluginRecord
import com.tvmusic.ui.common.fmtDuration
import com.tvmusic.player.PlayerManager
import com.tvmusic.ui.components.Artwork
import com.tvmusic.ui.components.EmptyState
import com.tvmusic.ui.components.ErrorBox
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.LoadingBox
import com.tvmusic.ui.components.MediaCard
import com.tvmusic.ui.components.FilterChip
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.model.DetailKind
import com.tvmusic.model.DetailTarget
import org.json.JSONObject
import com.tvmusic.ui.components.PluginTabRow
import com.tvmusic.ui.components.SectionWithMore

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenDetail: (DetailTarget) -> Unit,
    onOpenRecommend: (platform: String?) -> Unit,
    onOpenTopList: (platform: String?) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenMyList: () -> Unit
) {
    val sections by viewModel.sections.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val initError by viewModel.error.collectAsState()
    val availablePlugins by viewModel.availablePlugins.collectAsState()
    val currentPlatform by viewModel.currentPlatform.collectAsState()

    // 「继续播放」对话框：进程被杀后保留的队列快照，询问是否从上次进度恢复。
    // 本次会话内用户取消后不再打扰（rememberSaveable 随导航返回栈保留）。
    val resumeAvailable by PlayerManager.resumeAvailable.collectAsState()
    var resumeDismissed by rememberSaveable { mutableStateOf(false) }
    // 弹框关闭后焦点归位：Compose 会在弹框移除的同一帧把焦点重定向到"几何最近的可聚焦
    // 节点"（实测落在音源 chip 上），抢在 200ms 焦点观察器之前——观察器看到整树有焦点
    // 就不再干预，导致焦点不再归当前页签（GlassButton 链尾 padding 修复后按钮 bounds
    // 变大触发的回归，2026-09-29 真机实测）。这里在弹框移除后延迟一拍，
    // 主动把焦点送回当前页面注册的兜底目标（主页=当前页签）。
    val resumeFallbackTarget = com.tvmusic.ui.components.LocalFocusFallback.current?.value
    val restoreFocus = com.tvmusic.ui.components.rememberModalFocusReturn()
    fun dismissResume() {
        resumeDismissed = true
        restoreFocus(resumeFallbackTarget)
    }

    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
        // 左侧常驻「正在播放」面板
        NowPlayingPanel(onOpenPlayer = onOpenPlayer)

        // 右侧内容区
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // 音源切换器：只加载当前选中插件的首页数据
            if (availablePlugins.isNotEmpty()) {
                PluginSwitcher(
                    plugins = availablePlugins,
                    currentPlatform = currentPlatform,
                    onSelect = viewModel::selectPlugin
                )
            }

            if (initError != null && sections.isEmpty()) {
                // P0-6：引擎初始化失败（ABI 不符/资源异常）此前是开屏直接崩，
                // 现在降级成带重试的错误态。
                ErrorBox(initError, onRetry = viewModel::retry)
            } else if (loading && sections.isEmpty()) {
                LoadingBox()
            } else if (sections.isEmpty()) {
                EmptyState(
                    message = "还没有可用的插件\n\n启动时已自动同步默认订阅源，请稍候或手动导入：\n" +
                        "· 设置 → 粘贴订阅 URL / 插件 JS\n" +
                        "· 手机浏览器访问本机接收地址推送配置",
                    actionLabel = "重新加载",
                    onAction = viewModel::load
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    item(key = "operations") {
                        OperationsRow(
                            loading = loading,
                            count = sections.size,
                            onRefresh = viewModel::load,
                            onOpenRecommend = { onOpenRecommend(null) },
                            onOpenTopList = { onOpenTopList(null) },
                            onOpenMyList = onOpenMyList
                        )
                    }
                    items(
                        sections.size,
                        // 稳定 key：旧实现用 Int 索引，刷新/换音源后焦点位置与复用会错位
                        key = { i ->
                            when (val s = sections[i]) {
                                is HomeSection.Recommend -> "rec-${s.plugin}-${s.tagTitle}-$i"
                                is HomeSection.Ranking -> "rank-${s.plugin}-${s.listTitle}-$i"
                                is HomeSection.Error -> "err-${s.plugin}-$i"
                            }
                        }
                    ) { i ->
                        val section = sections[i]
                        when (section) {
                            is HomeSection.Recommend -> {
                                SectionWithMore(
                                    title = section.tagTitle,
                                    onMore = { section.items.firstOrNull()?.plugin?.let(onOpenRecommend) }
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 28.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(section.items, key = { i, sheet -> "${sheet.plugin}|${sheet.raw.optString("id").ifBlank { sheet.title }}|$i" }) { i, sheet ->
                                        MediaCard(
                                            title = sheet.title,
                                            subtitle = section.plugin,
                                            artwork = sheet.artwork,
                                            onClick = {
                                                onOpenDetail(
                                                    DetailTarget.stamped(
                                                        sheet.plugin, DetailKind.SHEET, JSONObject(sheet.raw.toString())
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                            is HomeSection.Ranking -> {
                                SectionWithMore(
                                    title = section.listTitle,
                                    onMore = { section.items.firstOrNull()?.plugin?.let(onOpenTopList) }
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 28.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(section.items, key = { i, item -> "${item.plugin}|${item.raw.optString("id").ifBlank { item.title }}|$i" }) { i, item ->
                                        MediaCard(
                                            title = item.title,
                                            subtitle = section.plugin,
                                            artwork = item.artwork,
                                            onClick = {
                                                onOpenDetail(
                                                    DetailTarget.stamped(
                                                        item.plugin, DetailKind.TOPLIST, JSONObject(item.raw.toString())
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                             is HomeSection.Error -> {
                                 ErrorBox("${section.plugin}：${section.message}", onRetry = viewModel::load)
                             }
                         }
                     }
                 }
             }
         }
     }

    // 继续播放确认：全站统一 ModalCard 风格（覆盖在首页之上）
    if (resumeAvailable && !resumeDismissed) {
        androidx.activity.compose.BackHandler { dismissResume() }
        // 初始焦点给「继续播放」按钮：不传 initialFocus 时 ModalCard 回退到容器，
        // 容器 focusable 但不可点击——OK 键无反应、也看不到焦点框（2026-09-29 实测）。
        val resumeButtonFocus = androidx.compose.runtime.remember {
            androidx.compose.ui.focus.FocusRequester()
        }
        com.tvmusic.ui.components.ModalCard(
            title = "继续播放",
            subtitle = "检测到上次未播完的内容，是否从上次进度继续播放？",
            onDismiss = { dismissResume() },
            initialFocus = resumeButtonFocus,
            bottomBar = {
                Spacer(Modifier.weight(1f))
                com.tvmusic.ui.components.DialogTextButton("取消", { dismissResume() })
                com.tvmusic.ui.components.DialogTextButton(
                    "继续播放",
                    onClick = {
                        dismissResume()
                        PlayerManager.resumePlayback()
                    },
                    textColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.focusRequester(resumeButtonFocus)
                )
            }
        ) {}
    }
    }
}

/** 左侧常驻「正在播放」面板：大封面 / 歌名·歌手·专辑分行 / 歌词 / 细进度+时间。
 *  外壳只订阅结构性状态（screenState 已剥离每秒字段），秒级的进度/歌词行
 *  拆到 NowPlayingLive 局部订阅，ticker 不再驱动整块面板重组。 */
@Composable
private fun NowPlayingPanel(onOpenPlayer: () -> Unit) {
    val state by PlayerManager.screenState.collectAsState()
    val entry = state.current
    Column(
        modifier = Modifier
            .width(260.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "正在播放",
            fontSize = 12.sp,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 14.dp)
        )
        if (entry == null) {
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text("♪", fontSize = 48.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
            }
            Text("未在播放", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp))
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .graphicsLayer { shadowElevation = 18f }
                    .tvFocus(1.03f, shapeOverride = RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPlayer)
            ) {
                Artwork(entry.artwork, Modifier.size(200.dp))
            }
            // 歌名 / 歌手 / 专辑 分行，层级分明
            Text(
                entry.title,
                fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
            )
            Text(
                entry.artist.ifBlank { "未知歌手" },
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
            if (entry.album.isNotBlank()) {
                Text(
                    entry.album,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                )
            }
            NowPlayingLive()
        }
    }
}

/** 秒级动态区（当前歌词行 + 细进度 + 时间）：局部订阅 uiState，重组范围限定在本子树。 */
@Composable
private fun NowPlayingLive() {
    val ps by PlayerManager.uiState.collectAsState()
    // 当前歌词行：颜色/字号跟随歌词设置
    val lyricCfg by com.tvmusic.ui.theme.LyricSettings.config.collectAsState()
    val lrcText = if (ps.lrcIndex in ps.lrcLines.indices)
        ps.lrcLines[ps.lrcIndex].text else ""
    if (lrcText.isNotBlank()) {
        Text(
            lrcText,
            fontSize = lyricCfg.fontSizeSp.coerceAtMost(16).sp,
            color = com.tvmusic.ui.theme.LyricSettings.parseColor(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )
    }
    Spacer(Modifier.height(14.dp))
    // 细进度条（主色，4dp）+ 时间
    LinearProgressIndicator(
        progress = {
            if (ps.durationMs > 0) ps.positionMs.toFloat() / ps.durationMs else 0f
        },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // M11：TV 10 英尺可读性，正文小字不低于 12sp
        Text(fmtDuration(ps.positionMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fmtDuration(ps.durationMs), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 对齐 RN homeBody/Operations：推荐歌单 / 排行榜 / 我的列表，右侧附状态与刷新。 */
@Composable
private fun OperationsRow(
    loading: Boolean,
    count: Int,
    onRefresh: () -> Unit,
    onOpenRecommend: () -> Unit,
    onOpenTopList: () -> Unit,
    onOpenMyList: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 8.dp)
    ) {
        val compact = maxWidth < 900.dp
        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OperationsEntries(
                    modifier = Modifier.fillMaxWidth(),
                    onOpenRecommend = onOpenRecommend,
                    onOpenTopList = onOpenTopList,
                    onOpenMyList = onOpenMyList
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RefreshButton(loading, onRefresh)
                    SectionCountText(loading, count)
                }
            }
        } else {
            Row(
                // 高度取本行最高子项（IntrinsicSize.Min）并让三个入口 fillMaxHeight：
                // 副标题换行曾让「推荐歌单」比「排行榜」高出一截，三者必须等大等宽
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OperationsEntries(
                    modifier = Modifier.weight(1f),
                    onOpenRecommend = onOpenRecommend,
                    onOpenTopList = onOpenTopList,
                    onOpenMyList = onOpenMyList
                )
                RefreshButton(loading, onRefresh)
                SectionCountText(loading, count)
            }
        }
    }
}

@Composable
private fun OperationsEntries(
    modifier: Modifier = Modifier,
    onOpenRecommend: () -> Unit,
    onOpenTopList: () -> Unit,
    onOpenMyList: () -> Unit
) {
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionEntry("🔥", "推荐歌单", "按标签发现好歌单", Modifier.weight(1f).fillMaxHeight(), onOpenRecommend)
        ActionEntry("🏆", "排行榜", "各平台权威榜单", Modifier.weight(1f).fillMaxHeight(), onOpenTopList)
        ActionEntry("📻", "我的歌单", "历史 / 收藏", Modifier.weight(1f).fillMaxHeight(), onOpenMyList)
    }
}

@Composable
private fun RefreshButton(loading: Boolean, onRefresh: () -> Unit) {
    GlassButton(
        onClick = onRefresh,
        modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) { _ ->
        Text(
            if (loading) "⟳ 刷新…" else "⟳ 刷新",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun SectionCountText(loading: Boolean, count: Int) {
    Text(
        if (loading) "加载中…" else "$count 个板块",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ActionEntry(
    icon: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier
            .tvFocus(1.03f)
            .heightIn(min = 64.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    ) { _ ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(icon, fontSize = 22.sp)
            }
            // 标题/副标题都强制单行：副标题换行会把该卡片撑高，
            // 造成「推荐歌单」比「排行榜」大一圈（文字宽度不够时宁可省略号）
            Column {
                Text(
                    title,
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

/** 供各 Screen 获取 VM 的便捷入口（在 ViewModelStoreOwner 作用域内）。 */
@Composable
inline fun <reified VM : androidx.lifecycle.ViewModel> rememberVm(
    crossinline create: () -> VM
): VM {
    val factory = com.tvmusic.ui.common.tvViewModelFactory { create() }
    return androidx.lifecycle.viewmodel.compose.viewModel(factory = factory)
}

/** 音源切换器：横向 FilterChip 列表，选中后只加载该插件首页数据。
 *  与排行榜/推荐页的插件页签行是同一件事（同一 key 规则 + 同一 chip 样式），
 *  统一走 [PluginTabRow]，仅外层留白略有差异故用 modifier 传入。 */
@Composable
private fun PluginSwitcher(
    plugins: List<PluginRecord>,
    currentPlatform: String?,
    onSelect: (String) -> Unit
) {
    PluginTabRow(
        plugins = plugins,
        selectedPlatform = currentPlatform.orEmpty(),
        onSelect = onSelect,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    )
}
