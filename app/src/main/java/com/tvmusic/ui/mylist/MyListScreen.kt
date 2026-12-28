package com.tvmusic.ui.mylist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvmusic.data.PlaybackStore
import com.tvmusic.player.PlayerManager
import com.tvmusic.player.QueueEntry
import com.tvmusic.ui.components.Artwork
import com.tvmusic.ui.components.BackTopBar
import com.tvmusic.ui.components.ChipRow
import com.tvmusic.ui.components.DialogTextButton
import com.tvmusic.ui.components.EmptyState
import com.tvmusic.ui.components.FilterChip
import com.tvmusic.ui.components.focusUpToActiveTab
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.ModalCard
import com.tvmusic.ui.components.SmallActionButton
import com.tvmusic.ui.components.SongRow
import com.tvmusic.ui.components.tvFocus
import org.json.JSONObject
import com.tvmusic.ui.components.ModalVisibility

/** rememberSaveable 用：进程重建/转屏后仍保持"勾选了哪些条目"。 */
private val setStringSaver = Saver<Set<String>, List<String>>(
    save = { it.toList() },
    restore = { it.toSet() }
)

/** 我的列表：当前播放队列 / 播放历史 / 多个自定义收藏专辑。 */
@Composable
fun MyListScreen(
    playback: PlaybackStore,
    onBack: () -> Unit
) {
    val history by playback.history.collectAsState()
    val lists by playback.lists.collectAsState()
    val playerState by PlayerManager.screenState.collectAsState()

    // null = 播放历史；QUEUE_ID = 当前播放队列；其他 = 所选收藏专辑 id。
    // 注意：rememberSaveable 恢复后 id 可能指向已删除的专辑（进程重建期间用户/清理逻辑删过），
    // 单独删除专辑处有重置，这里再兜底：专辑被清除（批量/外部写入）时回到播放历史页签。
    var selectedListId by rememberSaveable { mutableStateOf<String?>(null) }
    var showNameDialog by rememberSaveable { mutableStateOf<String?>(null) } // null=不显示；""=新建；其他=重命名的当前名称
    // 批量管理模式：勾选条目后一次性删除（历史 / 收藏专辑通用）
    var batchMode by rememberSaveable { mutableStateOf(false) }
    var checkedKeys by rememberSaveable(stateSaver = setStringSaver) { mutableStateOf(setOf<String>()) }
    val newAlbumFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val moreFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val batchManageFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val selectAllFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var restoreBatchManageFocus by remember { mutableStateOf(false) }
    val restoreFocus = com.tvmusic.ui.components.rememberModalFocusReturn()
    var nameDialogOpener by remember { mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null) }
    var showMoreDialog by rememberSaveable { mutableStateOf(false) }

    val queue = playerState.queue
    val isQueue = selectedListId == QUEUE_ID
    // 进程重建/转屏恢复的 selectedListId 可能指向已不存在的收藏专辑，悬空时重置为 null（播放历史）
    val currentList = lists.firstOrNull { it.id == selectedListId }
    if (!isQueue && selectedListId != null && currentList == null) {
        selectedListId = null
    }
    val list = when {
        isQueue -> emptyList()
        selectedListId == null -> history
        else -> currentList?.items ?: emptyList()
    }

    // 条目稳定 key：与 PlaybackStore 主键同规则（platform+id，缺失时回退 标题+歌手）。
    // 直接复用 PlaybackStore.favKeyOf，避免本地再写一份重复实现导致规则漂移。
    fun itemKey(item: JSONObject): String = PlaybackStore.favKeyOf(item)

    Column(Modifier.fillMaxSize()) {
        BackTopBar(title = "我的歌单", onBack = onBack)

        ChipRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).focusUpToActiveTab(),
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilterChip("播放列表 (${queue.size})", isQueue, onClick = { selectedListId = QUEUE_ID })
            FilterChip("播放历史 (${history.size})", selectedListId == null, onClick = { selectedListId = null })
            lists.forEach { fl ->
                FilterChip("${fl.name} (${fl.items.size})", selectedListId == fl.id, onClick = { selectedListId = fl.id })
            }
            FilterChip(
                label = "＋ 新建专辑",
                selected = false,
                onClick = {
                    nameDialogOpener = newAlbumFocus
                    showNameDialog = ""
                },
                modifier = Modifier.focusRequester(newAlbumFocus)
            )
        }

        // 切换页签时退出批量模式，避免勾选状态跨列表残留
        androidx.compose.runtime.LaunchedEffect(selectedListId) {
            batchMode = false
            checkedKeys = emptySet()
        }

        // 进入/退出批量模式时操作条按钮会整体替换，焦点必须显式落到新按钮上，
        // 否则 Compose 会把焦点甩到顶栏页签（实测进入批量模式后焦点跳到「首页」）。
        androidx.compose.runtime.LaunchedEffect(batchMode) {
            if (batchMode) {
                kotlinx.coroutines.delay(80)
                runCatching { selectAllFocus.requestFocus() }
            } else if (restoreBatchManageFocus) {
                kotlinx.coroutines.delay(80)
                runCatching { batchManageFocus.requestFocus() }
                restoreBatchManageFocus = false
            }
        }

        // 播放全部 + 当前专辑操作条（队列页签没有播放全部——它本身就是队列）
        if (!isQueue && list.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (batchMode) {
                    val allChecked = list.isNotEmpty() && list.all { itemKey(it) in checkedKeys }
                    SmallActionButton(
                        label = if (allChecked) "取消全选" else "全选",
                        modifier = Modifier.focusRequester(selectAllFocus)
                    ) {
                        checkedKeys = if (allChecked) emptySet() else list.map(::itemKey).toSet()
                    }
                    if (checkedKeys.isNotEmpty()) {
                        SmallActionButton(label = "删除选中 (${checkedKeys.size})") {
                            val targets = list.filter { itemKey(it) in checkedKeys }
                            val lid = selectedListId
                            if (lid != null) playback.removeFromList(lid, targets)
                            else playback.removeHistory(targets)
                            batchMode = false
                            checkedKeys = emptySet()
                            restoreBatchManageFocus = true
                        }
                    }
                    SmallActionButton(label = "完成") {
                        batchMode = false
                        checkedKeys = emptySet()
                        restoreBatchManageFocus = true
                    }
                } else {
                    GlassButton(
                        onClick = { playAll(list, currentList?.name ?: "播放记录") },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                    ) { _ ->
                        Text(
                            "▶ 播放全部 (${list.size})",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 17.sp
                        )
                    }
                    SmallActionButton(
                        label = "批量管理",
                        modifier = Modifier.focusRequester(batchManageFocus)
                    ) {
                        batchMode = true
                        checkedKeys = emptySet()
                    }
                    SmallActionButton(
                        label = "更多",
                        modifier = Modifier.focusRequester(moreFocus)
                    ) {
                        showMoreDialog = true
                    }
                }
            }
        }

        if (isQueue) {
            if (queue.isEmpty()) {
                EmptyState("当前没有播放队列，去播放一首歌或一个歌单吧")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    itemsIndexed(
                        queue,
                        // 稳定 key：用来源插件+条目 id；id 缺失（少数插件）退回索引保证唯一
key = { i, e ->
                             val id = e.raw.optString(
                                 "id",
                                 e.raw.optString("songmid", e.raw.optString("lid", ""))
                             )
                             "q-${e.plugin}-$id-$i"
                         }
                    ) { index, entry ->
                        val isCurrent = index == playerState.queueIndex
                        SongRow(
                            index = index,
                            title = entry.title,
                            artist = "${entry.artist} · ${entry.plugin}",
                            artwork = entry.artwork,
                            onClick = { PlayerManager.skipTo(index) },
                            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                            titleColor = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            subtitleColor = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            outerPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp),
                            bodyPadding = PaddingValues(12.dp),
                            bodyTrailing = {
                                if (isCurrent) {
                                    Text(
                                        "正在播放",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        )
                    }
                }
            }
        } else if (list.isEmpty()) {
            EmptyState(
                when {
                    selectedListId == null -> "还没有播放记录，去首页搜一首歌吧"
                    else -> "这个专辑还没有歌，播放时点 ♡ 收藏到它"
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                items(list, key = { item ->
                    // 稳定 key：与 PlaybackStore 主键同规则（platform+id，缺失时回退 标题+歌手），
                    // 替代原先的 toString().hashCode()（Int 可碰撞，且类型与其他页面 key 不一致）；
                    // 历史记录入库时已按主键去重，列表内不会出现重复 key
                    itemKey(item)
                }) { item ->
                    val key = itemKey(item)
                    val checked = key in checkedKeys
                    val title = item.optString("title", "未知")
                    val artist = item.optString("artist", "")
                    val plugin = item.optString("platform", "")
                    val artwork = item.optString("artwork", "").ifBlank { item.optString("coverImg", "") }
                    SongRow(
                        title = title,
                        artist = "$artist · $plugin",
                        artwork = artwork,
                        onClick = {
                            if (batchMode) {
                                checkedKeys = if (key in checkedKeys) checkedKeys - key else checkedKeys + key
                            } else {
                                playItem(item, currentList?.name ?: "播放记录")
                            }
                        },
                        leading = {
                            if (batchMode) {
                                Text(
                                    if (checked) "☑" else "☐",
                                    fontSize = 20.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(end = 12.dp)
                                )
                            }
                        },
                        containerColor = if (checked) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        outerPadding = PaddingValues(horizontal = 28.dp, vertical = 6.dp),
                        bodyPadding = PaddingValues(12.dp),
                        trailing = {
                            if (!batchMode && selectedListId != null) {
                                GlassButton(
                                    onClick = {
                                        val lid = selectedListId
                                        if (lid != null) playback.toggleFavorite(item, lid)
                                    },
                                    modifier = Modifier.padding(start = 8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) { _ ->
                                    Text("移除", color = MaterialTheme.colorScheme.error, fontSize = 16.sp)
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    // 更多操作弹层：重命名 / 删除专辑 / 一键清空（清空保留两步确认）
    ModalVisibility(showMoreDialog) {
        MoreActionsDialog(
            canRename = currentList != null && currentList.id != PlaybackStore.DEFAULT_FAV_ID,
            canDeleteAlbum = currentList != null && currentList.id != PlaybackStore.DEFAULT_FAV_ID,
            onDismiss = {
                showMoreDialog = false
                restoreFocus(moreFocus)
            },
            onClear = {
                val lid = selectedListId
                if (lid == null) playback.clearHistory()
                else playback.removeFromList(lid, list)
                checkedKeys = emptySet()
                showMoreDialog = false
                restoreFocus(moreFocus)
            },
            onRename = {
                showMoreDialog = false
                nameDialogOpener = moreFocus
                showNameDialog = currentList?.name ?: ""
            },
            onDeleteAlbum = {
                currentList?.let { playback.removeList(it.id) }
                selectedListId = null
                showMoreDialog = false
                restoreFocus(moreFocus)
            }
        )
    }

    // 新建 / 重命名专辑对话框
    ModalVisibility(showNameDialog != null) {
        showNameDialog?.let { initial ->
            AlbumNameDialog(
                title = if (initial.isEmpty()) "新建收藏专辑" else "重命名专辑",
                initial = initial,
                onDismiss = {
                    showNameDialog = null
                    restoreFocus(nameDialogOpener ?: newAlbumFocus)
                },
                onConfirm = { name ->
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        if (initial.isEmpty()) {
                            val id = playback.addList(trimmed)
                            if (id != null) selectedListId = id
                        } else {
                            currentList?.let { playback.renameList(it.id, trimmed) }
                        }
                    }
                    showNameDialog = null
                    restoreFocus(nameDialogOpener ?: newAlbumFocus)
                }
            )
        }
    }
}

private const val QUEUE_ID = "__queue__"


/** 播放单首：把该条目作为单元素队列送入 PlayerManager。 */
private fun playItem(item: JSONObject, sourceName: String) {
    val plugin = item.optString("platform", "")
    if (plugin.isBlank()) return
    val entry = QueueEntry(plugin, item)
    PlayerManager.play(plugin, entry, listOf(entry), 0, source = "$plugin · $sourceName")
}

/** 播放整个列表：所有有效条目组成队列，从第一首开始播。 */
private fun playAll(items: List<JSONObject>, sourceName: String) {
    val entries = items.mapNotNull { item ->
        val plugin = item.optString("platform", "")
        if (plugin.isBlank()) null else QueueEntry(plugin, item)
    }
    if (entries.isEmpty()) return
    PlayerManager.play(entries[0].plugin, entries[0], entries, 0, source = "${entries[0].plugin} · $sourceName")
}
