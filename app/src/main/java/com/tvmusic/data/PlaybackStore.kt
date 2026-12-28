package com.tvmusic.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.tvmusic.model.FavList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 播放历史与收藏的本地 JSON 持久化。
 *  - 历史：自动记录、去重置顶（同一首再次播放移到顶部）
 *  - 收藏：支持多个自定义收藏专辑；默认专辑 id=[DEFAULT_FAV_ID]，不可删除
 * 文件位于 app 私有目录，不依赖外部存储。
 */
class PlaybackStore(context: Context) {

    private val dir = File(context.filesDir, "playback")
    private val historyFile = File(dir, "history.json")
    private val favoritesFile = File(dir, "favorites.json")
    private val listsFile = File(dir, "favorite_lists.json")
    private val resumeFile = File(dir, "resume.json")

    /**
     * 磁盘写入统一放到单线程后台执行（保序）：
     * addHistory 由 ExoPlayer 主线程监听器在每次切歌时调用，
     * 收藏操作也来自 UI/远程端——同步写整个 JSON 文件会阻塞主线程造成切歌卡顿。
     * 内存状态仍同步更新，UI 不受影响。
     */
    private val writeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "playback-store-writer").apply { isDaemon = true }
    }

    private fun writeAsync(file: File, list: List<JSONObject>) {
        writeExecutor.execute { writeList(file, list) }
    }

    private fun saveListsAsync(lists: List<FavList>) {
        writeExecutor.execute { saveLists(lists) }
    }

    /**
     * 收藏列表写盘防抖：400ms 内的多次增删改合并为一次落盘。
     * 执行时再取最新内存快照（调度任务读 [_lists].value），中间态不写盘。
     */
    // 防抖改用独立调度线程——原 Handler(主Looper) 在远程线程调用且主线程繁忙时
    // 落盘时机不确定；ScheduledExecutor 不依赖主线程消息泵。
    private val debounceExec = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "playback-save-debounce").apply { isDaemon = true }
    }
    @Volatile
    private var pendingSave: java.util.concurrent.ScheduledFuture<*>? = null

    private fun saveListsDebounced() {
        pendingSave?.cancel(false)
        pendingSave = debounceExec.schedule({
            writeExecutor.execute { saveLists(_lists.value) }
        }, 400, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private val _history = MutableStateFlow<List<JSONObject>>(emptyList())
    val history: StateFlow<List<JSONObject>> = _history.asStateFlow()

    private val _lists = MutableStateFlow<List<FavList>>(emptyList())
    val lists: StateFlow<List<FavList>> = _lists.asStateFlow()

    /** 所有收藏专辑的合集（去重），兼容旧"我的收藏"消费方。 */
    private val _favorites = MutableStateFlow<List<JSONObject>>(emptyList())
    val favorites: StateFlow<List<JSONObject>> = _favorites.asStateFlow()

    init {
        dir.mkdirs()
        // 改为异步 IO 线程加载，避免冷启动时在主线程做磁盘 IO（STABILITY R9）
        writeExecutor.execute {
            try {
                val h = readList(historyFile)
                val l = loadLists()
                backfillPlatforms()
                publishMerged()
                // 回主线程发布，避免 StateFlow 并发赋值顺序错乱
                Handler(Looper.getMainLooper()).post {
                    _history.value = h
                    _lists.value = l
                    publishMerged()
                }
            } catch (e: Exception) {
                Log.e("PlaybackStore", "init load failed", e)
            }
        }
    }

    /**
     * 兼容旧数据：早期收藏/历史条目可能缺 platform（当时未写入来源插件名），
     * 导致"我的列表"点播放时取不到插件而失败。
     * 用同一 id（或 title+artist）在别处已知的 platform 回填，并持久化修正后的文件。
     */
    private fun backfillPlatforms() {
        // 收集已知 id -> platform 映射（仅取带 platform 的条目）
        val known = HashMap<String, String>()
        fun note(o: JSONObject) {
            val platform = o.optString("platform", "")
            if (platform.isBlank()) return
            val id = o.optString("id", "")
            if (id.isNotBlank()) known.putIfAbsent("id::$id", platform)
            known.putIfAbsent(
                "ta::${o.optString("title", "")}::${o.optString("artist", "")}",
                platform
            )
        }
        _history.value.forEach(::note)
        _lists.value.forEach { l -> l.items.forEach(::note) }
        if (known.isEmpty()) return

        fun fill(o: JSONObject): JSONObject {
            if (o.optString("platform", "").isNotBlank()) return o
            val id = o.optString("id", "")
            val platform = (if (id.isNotBlank()) known["id::$id"] else null)
                ?: known["ta::${o.optString("title", "")}::${o.optString("artist", "")}"]
                ?: return o
            return JSONObject(o.toString()).put("platform", platform)
        }

        var changed = false
        val newHistory = _history.value.map {
            val f = fill(it)
            if (f !== it) changed = true
            f
        }
        val newLists = _lists.value.map { l ->
            val items = l.items.map {
                val f = fill(it)
                if (f !== it) changed = true
                f
            }
            l.copy(items = items)
        }
        if (changed) {
            _history.value = newHistory
            writeAsync(historyFile, newHistory)
            _lists.value = newLists
            saveListsAsync(newLists)
            Log.i("PlaybackStore", "backfilled missing platform for legacy entries")
        }
    }

    /** 记录一首播放：去重后置顶。 */
    @Synchronized
    fun addHistory(item: JSONObject, max: Int = 200) {
        val key = primaryKey(item)
        val list = _history.value.toMutableList()
        list.removeAll { primaryKey(it) == key }
        list.add(0, item)
        val trimmed = if (list.size > max) list.subList(0, max) else list
        _history.value = trimmed
        writeAsync(historyFile, trimmed)
    }

    fun clearHistory() {
        _history.value = emptyList()
        writeAsync(historyFile, emptyList())
    }

    /** 批量删除历史记录（我的歌单批量管理模式用）。 */
    @Synchronized
    fun removeHistory(items: List<JSONObject>) {
        if (items.isEmpty()) return
        val keys = items.map { primaryKey(it) }.toSet()
        val list = _history.value.filterNot { primaryKey(it) in keys }
        if (list.size == _history.value.size) return
        _history.value = list
        writeAsync(historyFile, list)
    }

    /** 从指定收藏专辑批量移除条目。 */
    @Synchronized
    fun removeFromList(listId: String, items: List<JSONObject>) {
        if (items.isEmpty()) return
        val keys = items.map { primaryKey(it) }.toSet()
        val lists = _lists.value.map { l ->
            if (l.id != listId) l else l.copy(items = l.items.filterNot { primaryKey(it) in keys })
        }
        _lists.value = lists
        saveListsDebounced()
        publishMerged()
    }

    /**
     * 将多个条目批量加入指定收藏专辑（歌单"全部收藏"用）。
     * 已存在于专辑中的条目自动跳过；目标专辑不存在时落到默认专辑。
     * @return 实际新增的条目数
     */
    @Synchronized
    fun addAllToList(listId: String, items: List<JSONObject>): Int {
        if (items.isEmpty()) return 0
        val lists = _lists.value.toMutableList()
        var idx = lists.indexOfFirst { it.id == listId }
        if (idx < 0) {
            idx = lists.indexOfFirst { it.id == DEFAULT_FAV_ID }.coerceAtLeast(0)
        }
        val target = lists[idx]
        val existing = target.items.mapTo(HashSet()) { primaryKey(it) }
        var added = 0
        val newItems = target.items.toMutableList()
        for (item in items) {
            if (existing.add(primaryKey(item))) {
                newItems.add(item)
                added++
            }
        }
        if (added == 0) return 0
        lists[idx] = target.copy(items = newItems)
        _lists.value = lists
        saveListsDebounced()
        publishMerged()
        return added
    }

    /** 收藏主键集合缓存：_lists 引用不变时复用，避免每次切歌/收藏变更都全量重算。 */
    @Volatile
    private var cachedFavKeys: Set<String>? = null
    @Volatile
    private var cachedFavKeysRef: List<FavList>? = null

    private fun favKeysOf(lists: List<FavList>): Set<String> {
        val cached = cachedFavKeys
        if (cached != null && cachedFavKeysRef === lists) return cached
        val seen = HashSet<String>()
        lists.forEach { l -> l.items.forEach { seen.add(primaryKey(it)) } }
        cachedFavKeys = seen
        cachedFavKeysRef = lists
        return seen
    }

    /** 全部收藏条目的主键集合（行级收藏状态判断用）。 */
    fun favoriteKeys(): Set<String> = favKeysOf(_lists.value)

    // ---------------- 进程被杀恢复（resume.json） ----------------

    /** 恢复快照队列序列化缓存（仅 writeExecutor 线程访问）：队列不变时复用整段 JSON。 */
    private var resumeQueueRef: List<JSONObject>? = null
    private var resumeQueueJson: String? = null

    /**
     * 保存播放恢复快照：{queue:[原始条目raw数组], index:int, positionMs:long, sourceLabel?}。
     * 走统一后台线程落盘（writeAsync 同款保序语义）。
     * 队列列表引用不变时复用上次序列化结果，切歌只重写 index/position 小字段，
     * 避免大歌单每次切歌都在后台重新序列化整份队列（低配 TV 上会造成卡顿）。
     */
    fun saveResume(queue: List<JSONObject>, index: Int, positionMs: Long, sourceLabel: String?) {
        writeExecutor.execute {
            try {
                val qJson = if (queue === resumeQueueRef && resumeQueueJson != null) {
                    resumeQueueJson!!
                } else {
                    JSONArray().apply { queue.forEach { put(it) } }.toString().also {
                        resumeQueueRef = queue
                        resumeQueueJson = it
                    }
                }
                val sb = StringBuilder(qJson.length + 128)
                sb.append("{\"queue\":").append(qJson)
                    .append(",\"index\":").append(index)
                    .append(",\"positionMs\":").append(positionMs)
                if (!sourceLabel.isNullOrBlank()) {
                    sb.append(",\"sourceLabel\":").append(JSONObject.quote(sourceLabel))
                }
                sb.append('}')
                resumeFile.writeText(sb.toString(), Charsets.UTF_8)
            } catch (e: Exception) {
                Log.w("PlaybackStore", "save resume: ${e.message}")
            }
        }
    }

    /** 同步读取恢复快照；仅启动时在 IO 线程调用（文件很小，读到即整份返回）。 */
    fun loadResume(): JSONObject? {
        if (!resumeFile.exists()) return null
        return try {
            JSONObject(resumeFile.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            Log.w("PlaybackStore", "load resume: ${e.message}")
            null
        }
    }

    /** 清除恢复快照（恢复完成 / 队列清空后调用）。 */
    fun clearResume() {
        writeExecutor.execute {
            try {
                if (resumeFile.exists()) resumeFile.delete()
            } catch (e: Exception) {
                Log.w("PlaybackStore", "clear resume: ${e.message}")
            }
        }
    }

    // ---------------- 收藏专辑 ----------------

    /** 该曲目是否收藏在任意专辑中。 */
    fun isFavorite(item: JSONObject): Boolean = primaryKey(item) in favKeysOf(_lists.value)

    /** 该曲目所在专辑的 id 集合。 */
    fun favoriteListsOf(item: JSONObject): Set<String> {
        val key = primaryKey(item)
        return _lists.value.filter { l -> l.items.any { primaryKey(it) == key } }.map { it.id }.toSet()
    }

    /**
     * 在指定专辑中收藏/取消收藏该曲目。
     * 返回操作后该曲目在此专辑中的收藏状态。
     */
    @Synchronized
    fun toggleFavorite(item: JSONObject, listId: String = DEFAULT_FAV_ID): Boolean {
        val key = primaryKey(item)
        val lists = _lists.value.toMutableList()
        var idx = lists.indexOfFirst { it.id == listId }
        if (idx < 0) {
            // 目标专辑不存在时落到默认专辑，保证收藏永不丢失
            idx = lists.indexOfFirst { it.id == DEFAULT_FAV_ID }.coerceAtLeast(0)
        }
        val target = lists[idx]
        val items = target.items.toMutableList()
        val at = items.indexOfFirst { primaryKey(it) == key }
        val nowFav: Boolean
        if (at >= 0) {
            items.removeAt(at)
            nowFav = false
        } else {
            items.add(0, item)
            nowFav = true
        }
        lists[idx] = target.copy(items = items)
        _lists.value = lists
        // M1：收藏操作高频（每次收藏/取消都触发），用防抖合并写盘避免每秒多次 IO
        saveListsDebounced()
        publishMerged()
        return nowFav
    }

    /** 从所有专辑移除该曲目。 */
    @Synchronized
    fun removeFavorite(item: JSONObject) {
        val key = primaryKey(item)
        _lists.value = _lists.value.map { l -> l.copy(items = l.items.filterNot { primaryKey(it) == key }) }
        saveListsDebounced()
        publishMerged()
    }

    /** 新建收藏专辑，返回新专辑 id；名称重复时返回已有专辑 id。 */
    @Synchronized
    fun addList(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        _lists.value.firstOrNull { it.name == trimmed }?.let { return it.id }
        // 毫秒时间戳同毫秒内可撞 id，追加随机后缀保证唯一
        val id = "fav_" + System.currentTimeMillis().toString(36) + "_" + java.util.UUID.randomUUID().toString().take(6)
        _lists.value = _lists.value + FavList(id, trimmed, emptyList())
        saveListsDebounced()
        publishMerged()
        return id
    }

    /** 删除专辑（默认专辑不可删）。 */
    @Synchronized
    fun removeList(id: String) {
        if (id == DEFAULT_FAV_ID) return
        _lists.value = _lists.value.filterNot { it.id == id }
        saveListsDebounced()
        publishMerged()
    }

    /** 重命名专辑（默认专辑不可改名）。 */
    @Synchronized
    fun renameList(id: String, name: String) {
        if (id == DEFAULT_FAV_ID) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        _lists.value = _lists.value.map { if (it.id == id) it.copy(name = trimmed) else it }
        saveListsDebounced()
        publishMerged()
    }

    /** 整体替换收藏专辑（导入配置用）。 */
    @Synchronized
    fun replaceAllLists(lists: List<FavList>) {
        _lists.value = lists
        saveListsDebounced()
        publishMerged()
    }

    private fun publishMerged() {
        val seen = HashSet<String>()
        val merged = _lists.value.flatMap { it.items }.filter { seen.add(primaryKey(it)) }
        _favorites.value = merged
    }

    /** 旧版 favorites.json（平铺数组）迁移为默认专辑。 */
    private fun loadLists(): List<FavList> {
        if (listsFile.exists()) {
            try {
                val arr = JSONArray(listsFile.readText(Charsets.UTF_8))
                val lists = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val items = o.optJSONArray("items") ?: JSONArray()
                    FavList(
                        id = o.optString("id", DEFAULT_FAV_ID),
                        name = o.optString("name", "我的收藏"),
                        items = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
                    )
                }
                if (lists.isNotEmpty()) {
                    return ensureDefault(lists)
                }
            } catch (e: Exception) {
                Log.w("PlaybackStore", "read lists: ${e.message}")
            }
        }
        // 迁移旧平铺收藏
        val legacy = readList(favoritesFile)
        val lists = mutableListOf(FavList(DEFAULT_FAV_ID, "我的收藏", legacy))
        if (legacy.isNotEmpty()) {
            saveLists(lists)
        }
        return lists
    }

    private fun ensureDefault(lists: List<FavList>): List<FavList> {
        if (lists.any { it.id == DEFAULT_FAV_ID }) return lists
        return listOf(FavList(DEFAULT_FAV_ID, "我的收藏", emptyList())) + lists
    }

    private fun saveLists(lists: List<FavList>) {
        try {
            val arr = JSONArray()
            lists.forEach { arr.put(it.toJson()) }
            listsFile.writeText(arr.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w("PlaybackStore", "save lists: ${e.message}")
        }
    }

    /** 用插件 primaryKey 去重，缺省回退 title+artist。UI 层判断收藏状态也用同一规则。 */
    fun primaryKey(o: JSONObject): String = favKeyOf(o)

    private fun readList(file: File): List<JSONObject> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        } catch (e: Exception) {
            Log.w("PlaybackStore", "read ${file.name}: ${e.message}")
            emptyList()
        }
    }

    private fun writeList(file: File, list: List<JSONObject>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it) }
            file.writeText(arr.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w("PlaybackStore", "write ${file.name}: ${e.message}")
        }
    }

    companion object {
        const val DEFAULT_FAV_ID = "fav_default"

        /** 收藏主键规则：platform::id，缺失时回退 platform::标题::歌手。UI 层无实例场景（行内状态判断）也走同一规则。 */
        fun favKeyOf(o: JSONObject): String {
            val platform = o.optString("platform", "")
            val id = o.optString("id", "")
            if (id.isNotBlank()) return "$platform::$id"
            return "$platform::${o.optString("title", "")}::${o.optString("artist", "")}"
        }
    }
}
