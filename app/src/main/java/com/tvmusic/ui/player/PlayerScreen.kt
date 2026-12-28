package com.tvmusic.ui.player

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import com.tvmusic.player.PlayMode
import com.tvmusic.ui.common.fmtDuration
import com.tvmusic.player.PlayerManager
import com.tvmusic.player.PlayerUiState
import com.tvmusic.ui.components.Artwork
import com.tvmusic.ui.components.DialogTextButton
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.LyricLineBlock
import com.tvmusic.ui.components.ModalCard
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.ui.components.tvFocusFallback
import com.tvmusic.ui.components.tvInitialFocus
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.tvmusic.ui.components.ModalVisibility
import com.tvmusic.ui.components.FadeVisibility
import com.tvmusic.ui.components.FavListPickRow

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(onBack: () -> Unit) {
    // 订阅结构性状态（不含每秒刷新的进度/歌词），ticker 不再触发整屏重组；
    // 进度条与歌词各自内部再订阅 uiState，重组范围被限定在各自子树。
    val state by PlayerManager.screenState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val playback = com.tvmusic.core.TvMusicApp.from(context).playback
    val lists by playback.lists.collectAsState()
    var showFavDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showNameDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showSleepDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showEqDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // 弹层关闭后把焦点还给打开它的按钮（而不是跳回主播放键）：遥控器连续操作更顺手。
    val favFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val sleepFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val eqFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val playFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val restoreFocus = com.tvmusic.ui.components.rememberModalFocusReturn()

    Box(Modifier.fillMaxSize()) {
        // 背景：模糊封面 + 暗色蒙层
        if (state.current != null) {
            // 全屏模糊只在支持 RenderEffect 的 Android 12+ 开启；低版本/低配盒子直接
            // 用缩放封面 + 深色蒙层，避免无效模糊或掉帧。
            val blurModifier = if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(32.dp) else Modifier
            Artwork(
                state.current!!.artwork,
                Modifier.fillMaxSize().then(blurModifier).scale(1.2f)
            )
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f)))
        } else {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        }

        // 视频渲染层：当前条目含视频轨时全屏显示（控件仍浮在其上）
        if (state.isVideo) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false // TV 上用应用自己的 d-pad 控制条
                        resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { it.player = PlayerManager.player },
                onRelease = { it.player = null }
            )
        }

        if (state.current == null) {
            val emptyBackFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "暂无播放",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 18.sp
                )
                Spacer(Modifier.height(16.dp))
                GlassButton(
                    onClick = onBack,
                    modifier = Modifier.tvInitialFocus(emptyBackFocus).tvFocusFallback(emptyBackFocus),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) { _ ->
                    Text("返回", color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
                }
            }
            return@Box
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.fillMaxWidth()) {
                // 上：左圆形旋转封面 + 右逐行歌词（weight 推到底部）
                Row(Modifier.weight(1f).padding(horizontal = 56.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tokens = com.tvmusic.ui.theme.LocalThemeTokens.current
                    // 视频模式隐藏大封面：画面已全屏，封面只会在视频上挡视线
                    if (!state.isVideo) {
                        // 封面形状（circle=黑胶圆盘 / square=方形圆角）+ 转速 + 方向，均可远程配置。
                        // 必须 collectAsState：远程改完要立刻在播放页生效，
                        // 之前用普通 getter 读（非响应式），改完不重组，要等切歌/重进才看得到。
                        val coverShape by com.tvmusic.config.MetaSettings.coverShapeFlow.collectAsState()
                        val coverSpinMs by com.tvmusic.config.MetaSettings.coverSpinMsFlow.collectAsState()
                        val coverSpinDir by com.tvmusic.config.MetaSettings.coverSpinDirFlow.collectAsState()
                        val isCircle = coverShape != com.tvmusic.config.MetaSettings.COVER_SHAPE_SQUARE
                        val spinEnabled = coverSpinMs > 0
                        // 帧驱动旋转，不用 rememberInfiniteTransition：后者的 animationSpec 只在首次
                        // 组合时固定，远程改转速/方向后动画不重启（"旋转耗时无效"的根因）。
                        // 每帧按耗时推进角度，暂停冻结（从当前角度继续），时长/方向改动即时生效。
                        val rotation = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
                        val spinDirFactor = if (coverSpinDir == com.tvmusic.config.MetaSettings.SPIN_DIR_CCW) -1f else 1f
                        LaunchedEffect(coverSpinMs, coverSpinDir, spinEnabled, state.isPlaying) {
                            if (!spinEnabled || !state.isPlaying) return@LaunchedEffect
                            val msPerTurn = coverSpinMs.coerceIn(1, 120_000).toFloat()
                            var last = androidx.compose.runtime.withFrameNanos { it }
                            while (true) {
                                androidx.compose.runtime.withFrameNanos { now ->
                                    val dt = now - last
                                    last = now
                                    rotation.floatValue = (rotation.floatValue + dt / (msPerTurn * 1_000_000f) * 360f * spinDirFactor) % 360f
                                }
                            }
                        }
                        val coverShapeShape = if (isCircle) CircleShape else RoundedCornerShape(16.dp)
                        /* 封面裁剪用 Modifier.clip（draw 阶段 outline 裁剪），不再用 graphicsLayer 的
                           shape+clip——后者在 Android 7 真机上会整个失效（2026-09-29 实测：圆形遮罩
                           不生效，封面渲染成倾斜的方形圆角）。方形圆角模式同样旋转整个封面内容。 */
                        Box(
                            modifier = Modifier
                                .size(300.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    // M12：封面阴影强度跟随主题 token（focusGlow 大的主题阴影也更强）
                                    // 基础 8dp + 主题 glow 的一半，使玻璃/霓虹主题的悬浮感更强
                                    .shadow((8f + tokens.focusGlow.value * 0.5f).dp, coverShapeShape)
                                    .clip(coverShapeShape)
                                    .graphicsLayer {
                                        rotationZ = if (spinEnabled && state.isPlaying) rotation.floatValue else 0f
                                    }
                                    // 封面不再作为焦点节点：遥控器 UP 从控制条落到进度条（可快进/快退），
                                    // 不会误聚焦封面后按 OK 直接退出播放页；触摸点击仍可返回。
                                    .pointerInput(Unit) { detectTapGestures { onBack() } }
                            ) {
                                Artwork(state.current!!.artwork, Modifier.fillMaxSize())
                                if (state.buffering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.align(Alignment.Center).size(36.dp),
                                        strokeWidth = 3.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(48.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = state.current!!.title,
                            fontSize = 30.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.current!!.artist} · ${state.current!!.album}",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        state.error?.let {
                            Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 10.dp))
                        }
                        // 逐行歌词（内嵌于播放页布局，非悬浮层；悬浮层仅用于非播放页）
                        // 视频模式不渲染歌词：画面与歌词叠加不可读
                        if (!state.isVideo) {
                            Spacer(Modifier.height(20.dp))
                            PlayerLyricLines(modifier = Modifier.fillMaxWidth().weight(1f))
                        } else {
                            Spacer(Modifier.fillMaxWidth().weight(1f))
                        }
                    }
                }

                // 下：控制条贴最底（进度 + 时间 + 全部控制按钮）；进度每秒刷新只在卡片内部重组
                ProgressSection(onSeek = { PlayerManager.seek(it) }, downFocus = playFocus)
                // 按键分三组：状态（收藏/循环）· 主控（快退/上下首/播放/快进）· 功能（倍速/定时/音效/返回），
                // 组内紧凑、组间留大间距，d-pad 焦点沿行序自然移动。
                // 提示区（歌词兜底/音源切换）叠加在 Box 左侧，不占按钮组空间、不影响其居中位置。
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().padding(top = 0.dp, bottom = 4.dp, start = 56.dp, end = 56.dp)
                ) {
                    val compactControls = maxWidth < 900.dp
                    Column(
                        modifier = Modifier.align(Alignment.CenterStart).width(130.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NoticePill(state.sourceNotice)
                        NoticePill(state.lyricNotice)
                    }
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    // 来源标签（收藏按钮左侧）：插件名 · 歌单名；已换源时右上角固定显示实际取流插件
                    state.sourceLabel?.takeIf { it.isNotBlank() }?.let { src ->
                        val parts = src.split(" · ", limit = 2)
                        Column(
                            horizontalAlignment = androidx.compose.ui.Alignment.End,
                            modifier = Modifier.widthIn(max = if (compactControls) 120.dp else 200.dp)
                        ) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                                Text(
                                    text = parts.getOrNull(0) ?: "",
                                    fontSize = 14.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                                )
                                // 换源标记：固定常驻（非 toast），如「bilibili」
                                state.playingVia?.takeIf { it.isNotBlank() }?.let { via ->
                                    Text(
                                        text = via,
                                        // M11：TV 10 英尺可读性，正文小字不低于 12sp
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = parts.getOrNull(1) ?: "",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                    }
                    // 状态组
                    RoundCtrlButton(
                        if (state.isFavorite) "♥" else "♡",
                        size = 40.dp, iconSize = 20.sp, filled = false,
                        desc = "收藏",
                        modifier = Modifier.focusRequester(favFocus),
                        onClick = { showFavDialog = true }
                    )
                    RoundCtrlButton(
                        playModeIcon(state.playMode), size = 40.dp, iconSize = 18.sp, filled = false,
                        desc = "循环模式"
                    ) {
                        PlayerManager.cyclePlayMode()
                    }
                    // 组间分隔线：半透明主题线色，视觉层次更清晰
                    Box(Modifier.width(12.dp).height(36.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))
                    // 主控组
                    RoundCtrlButton("⏪", size = 40.dp, iconSize = 18.sp, filled = false, desc = "快退30秒") {
                        PlayerManager.seekRelative(-30_000)
                    }
                    RoundCtrlButton("⏮", size = 48.dp, iconSize = 24.sp, filled = false, desc = "上一首") { PlayerManager.prev() }
                    RoundCtrlButton(
                        if (state.isPlaying) "⏸" else "▶",
                        size = 60.dp, iconSize = 28.sp, filled = true,
                        desc = if (state.isPlaying) "暂停" else "播放",
                        initialFocus = true, // H10：进入播放页焦点落在主按钮，遥控器立即可操作
                        focusRequester = playFocus
                    ) { PlayerManager.playPause() }
                    RoundCtrlButton("⏭", size = 48.dp, iconSize = 24.sp, filled = false, desc = "下一首") { PlayerManager.next() }
                    RoundCtrlButton("⏩", size = 40.dp, iconSize = 18.sp, filled = false, desc = "快进30秒") {
                        PlayerManager.seekRelative(30_000)
                    }
                    Box(Modifier.width(12.dp).height(36.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))
                    // 功能组
                    // 倍速：点击循环 0.75/1/1.25/1.5/2.0，非 1x 时高亮
                    RoundCtrlButton(
                        speedLabel(state.speed),
                        size = 40.dp,
                        iconSize = 13.sp,
                        filled = state.speed != 1f,
                        desc = "倍速"
                    ) { PlayerManager.cycleSpeed() }
                    // 定时关闭：启用时显示剩余分钟（独立订阅 sleepRemainingMs，不带动整屏重组）
                    SleepTimerButton(modifier = Modifier.focusRequester(sleepFocus)) { showSleepDialog = true }
                    // 音效：均衡器 / 低音增强
                    RoundCtrlButton(
                        "音效",
                        size = 40.dp,
                        iconSize = 13.sp,
                        filled = state.eqEnabled,
                        desc = "音效设置",
                        modifier = Modifier.focusRequester(eqFocus)
                    ) { showEqDialog = true }
                    RoundCtrlButton("↩", size = 40.dp, iconSize = 20.sp, filled = false, desc = "返回", onClick = onBack)
                    }
                }
            }
        }

        // 收藏到哪个专辑
        ModalVisibility(showFavDialog) {
            val entry = state.current
            FavAlbumDialog(
                lists = lists,
                inLists = entry?.let { playback.favoriteListsOf(it.raw) } ?: emptySet(),
                onDismiss = { showFavDialog = false; restoreFocus(favFocus) },
                onToggle = { id -> entry?.let { playback.toggleFavorite(it.raw, id) } },
                onNewAlbum = {
                    showFavDialog = false
                    showNameDialog = true
                }
            )
        }
        ModalVisibility(showSleepDialog) {
            SleepTimerDialog(
                onDismiss = { showSleepDialog = false; restoreFocus(sleepFocus) },
                onSelect = { minutes ->
                    PlayerManager.setSleepTimer(minutes)
                    showSleepDialog = false
                    restoreFocus(sleepFocus)
                }
            )
        }
        ModalVisibility(showEqDialog) {
            EqDialog(state = state, onDismiss = { showEqDialog = false; restoreFocus(eqFocus) })
        }
        ModalVisibility(showNameDialog) {
            com.tvmusic.ui.mylist.AlbumNameDialog(
                title = "新建收藏专辑",
                initial = "",
                onDismiss = {
                    showNameDialog = false
                    showFavDialog = true
                },
                onConfirm = { name ->
                    val id = playback.addList(name)
                    showNameDialog = false
                    if (id != null) {
                        state.current?.let { playback.toggleFavorite(it.raw, id) }
                    }
                    showFavDialog = true
                }
            )
        }
    }
}

/** 控制条左侧提示胶囊：歌词兜底与换源各占一行、互不覆盖；空文本不渲染不占位。 */
@Composable
private fun NoticePill(text: String?) {
    FadeVisibility(!text.isNullOrBlank()) {
        Text(
            text = text ?: "",
            fontSize = 12.sp,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                // 半透明主题 surface 作为底色，跟随主题变化（玻璃主题下更协调）
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** 倍速按钮文案：1x 显示"倍速"，其余显示如"1.25x"。 */
private fun speedLabel(speed: Float): String {
    if (kotlin.math.abs(speed - 1f) < 0.01f) return "倍速"
    val s = speed.toString().trimEnd('0').trimEnd('.')
    return "${s}x"
}

/** 定时关闭按钮：只订阅 sleepRemainingMs（distinctUntilChanged），倒计时变化才重组本按钮。 */
@Composable
private fun SleepTimerButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val remaining by androidx.compose.runtime.remember {
        PlayerManager.uiState
            .map { it.sleepRemainingMs }
            .distinctUntilChanged()
    }.collectAsState(initial = PlayerManager.uiState.value.sleepRemainingMs)
    RoundCtrlButton(
        if (remaining > 0) "${remaining / 60_000}m" else "🌙",
        size = 40.dp,
        iconSize = 15.sp,
        filled = remaining > 0,
        desc = "定时关闭",
        modifier = modifier
    ) { onClick() }
}

/** 控制按钮：玻璃胶囊（无底色符号+玻璃底座），filled=主色符号（播放/暂停）；焦点样式走统一 tvFocus。
 *  initialFocus=true 时请求初始焦点（H10：播放页进入后遥控器立即可操作，不再"无响应"）。 */
@Composable
private fun RoundCtrlButton(
    symbol: String,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.TextUnit,
    filled: Boolean,
    desc: String = symbol,
    initialFocus: Boolean = false,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // 初始焦点抢占与焦点兜底注册共用同一个 FocusRequester（同节点双挂只有最后一个生效）
    val fallbackFr = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val fr = focusRequester ?: fallbackFr
    GlassButton(
        onClick = onClick,
        modifier = modifier
            .size(size)
            .let { if (initialFocus) it.tvInitialFocus(fr).tvFocusFallback(fr) else it }
            .semantics { contentDescription = desc },
        contentPadding = PaddingValues(0.dp)
    ) { _ ->
        Text(
            symbol,
            // 主按钮（播放/暂停）用主色符号强调，其余常规色
            color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontSize = iconSize
        )
    }
}

private fun playModeIcon(mode: PlayMode): String = when (mode) {
    // M11：改用更简洁的纯符号，emoji 在不同字体下渲染差异大，TV 远距离读符号更稳定
    PlayMode.ORDER -> "↺"
    PlayMode.LOOP_ONE -> "↻"
    PlayMode.SHUFFLE -> "⇄"
}
