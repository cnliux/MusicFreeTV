package com.tvmusic

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvmusic.core.TvMusicApp
import com.tvmusic.player.PlayerManager
import com.tvmusic.ui.components.AppTitleBar
import com.tvmusic.ui.components.GlassButton
import com.tvmusic.ui.components.MiniPlayerHost
import com.tvmusic.ui.components.tvFocus
import com.tvmusic.ui.home.HomeScreen
import com.tvmusic.ui.home.HomeViewModel
import com.tvmusic.ui.player.PlayerScreen
import com.tvmusic.ui.recommend.RecommendScreen
import com.tvmusic.ui.recommend.RecommendViewModel
import com.tvmusic.ui.search.SearchScreen
import com.tvmusic.ui.search.SearchViewModel
import com.tvmusic.ui.setting.SettingsScreen
import com.tvmusic.ui.setting.SettingsViewModel
import com.tvmusic.ui.sheet.SheetScreen
import com.tvmusic.model.SheetTarget
import com.tvmusic.ui.sheet.SheetViewModel
import com.tvmusic.ui.toplist.TopListScreen
import com.tvmusic.ui.toplist.TopListViewModel

class MainActivity : ComponentActivity() {

    /** 无操作达配置时长且正在播放时自动进入播放器页（电视待机显示）。true 由 Compose 侧消费后复位。 */
    private val autoNavigateToPlayer = androidx.compose.runtime.mutableStateOf(false)

    private val idleHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val idleRunnable = object : Runnable {
        override fun run() {
            // 开关与时长每次 tick 重新读取：远程管理后台改动即时生效
            if (com.tvmusic.config.IdleSettings.isEnabled &&
                PlayerManager.uiState.value.isPlaying
            ) autoNavigateToPlayer.value = true
            idleHandler.postDelayed(this, com.tvmusic.config.IdleSettings.intervalMs)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        idleHandler.postDelayed(idleRunnable, com.tvmusic.config.IdleSettings.intervalMs)
        setContent {
            // M7：全站 AsyncImage 走统一 ImageLoader（内存上限 15% + 50MB 磁盘缓存）
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.runtime.CompositionLocalProvider(
                coil.compose.LocalImageLoader provides com.tvmusic.net.AppImageLoader.get(ctx)
            ) {
                com.tvmusic.ui.theme.MusicFreeTheme {
                    App()
                }
            }
        }
    }

    /** 遥控器按键/触屏等任何交互都会回调：重置无操作计时。 */
    override fun onUserInteraction() {
        idleHandler.removeCallbacks(idleRunnable)
        idleHandler.postDelayed(idleRunnable, com.tvmusic.config.IdleSettings.intervalMs)
    }

    override fun onDestroy() {
        super.onDestroy()
        idleHandler.removeCallbacks(idleRunnable)
    }

    /** 遥控器/耳机媒体键：不依赖 MediaSession 是否已连接，直接驱动播放器。 */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                android.view.KeyEvent.KEYCODE_HEADSETHOOK -> {
                    PlayerManager.playPause()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    PlayerManager.resume()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_STOP -> {
                    PlayerManager.pause()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    PlayerManager.next()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    PlayerManager.prev()
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    PlayerManager.seekRelative(10_000)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    PlayerManager.seekRelative(-10_000)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    @Composable
    fun App() {
        val navController = rememberNavController()
        val context = LocalContext.current
        val app = TvMusicApp.from(context)

        val needed = navController.currentBackStackEntryAsState().value
        val route = needed?.destination?.route
        val tabKey = when (route) {
            "search" -> "search"
            "settings" -> "settings"
            "mylist" -> "mylist"
            "home", null -> "home"
            // 二级/详情页（recommend/toplist/sheet/player）不高亮任何页签
            else -> ""
        }

        // 焦点兜底槽（F11）：全屏根节点拿到焦点（对话框关闭/页面销毁后的自动归位）时，
        // 立即重定向到当前页面注册的兜底目标（子页=返回按钮，播放页=主控制按钮，
        // 主页=当前页签）。全屏焦点节点=遥控器死区+Android 7 系统白圈，绝不能停留。
        val focusFallback = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null)
        }
        // 当前选中页签的 FocusRequester 槽：内容区最顶行按 UP 回当前页签
        val activeTabFocus = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<androidx.compose.ui.focus.FocusRequester?>(null)
        }
        androidx.compose.runtime.CompositionLocalProvider(
            com.tvmusic.ui.components.LocalFocusFallback provides focusFallback,
            com.tvmusic.ui.components.LocalActiveTabFocus provides activeTabFocus
        ) {
        // 主界面按返回：弹退出确认，避免遥控器返回键一按就直接退出应用
        val showExitDialog = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        androidx.activity.compose.BackHandler(enabled = route == "home" || route == null) {
            showExitDialog.value = true
        }
        // 退出弹层「退出」按钮的初始焦点目标（弹层关闭后焦点由根节点兜底重定向归位）
        val exitButtonFocus = androidx.compose.runtime.remember {
            androidx.compose.ui.focus.FocusRequester()
        }
        // 内容区焦点状态（F11）：内层观察者（根 focusable 之内）的 hasFocus=true 表示
        // 焦点在真实内容节点上（弹框按钮/页签/列表等）；根 focusable 自身拿到焦点
        // （孤儿归位/TV 系统默认焦点）或整树无焦点时它为 false。全屏根节点=遥控器死区
        // +Android 7 白圈，绝不能停留，由下方观察器立即重定向到兜底目标。
        val rootContentFocus = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        // 焦点观察器（F11）：内容区无焦点时把焦点送回兜底目标。覆盖三类场景：
        // ①根 focusable 抢到焦点（孤儿归位/TV 系统默认焦点；事件回调检测存在顺序竞态：
        //   弹框关闭后有约 20ms"整树无焦点"窗口，期间事件回调里 outer=false，tick 永不
        //   触发——2026-09-29 实测焦点滞留根节点死区）②冷启动尚无焦点 ③弹框打开瞬间
        //   initialFocus 尚未挂上。真实内容节点（含弹框按钮）持有焦点时绝不抢占。
        // P0-2：弹层现在是 Dialog 独立窗口，主窗口必然"整树无焦点"（焦点在弹层窗口），
        // 此时观察器若继续抢焦点会把焦点从弹层拽回底页/顶栏页签（弹框开着 OK 却作用
        // 在背后）。ModalWindows.anyOpen 为真时整段停手，由弹层自己的 initialFocus 负责。
        androidx.compose.runtime.LaunchedEffect(Unit) {
            while (true) {
                if (!com.tvmusic.ui.components.ModalWindows.anyOpen && !rootContentFocus.value) {
                    val target = focusFallback.value
                    if (target != null) {
                        try {
                            target.requestFocus()
                        } catch (_: IllegalStateException) {
                        }
                    }
                }
                kotlinx.coroutines.delay(200)
            }
        }

        // 无操作 60 秒且正在播放：自动进入播放器页（已在播放页则只消费标记不导航）
        androidx.compose.runtime.LaunchedEffect(autoNavigateToPlayer.value) {
            if (autoNavigateToPlayer.value) {
                autoNavigateToPlayer.value = false
                if (route != "player") {
                    navController.navigate("player") { launchSingleTop = true }
                }
            }
        }

        // 根节点不再 focusable（F11 根治）：全屏 focusable 节点=遥控器死区+Android 7 白圈
        // （TV 系统默认焦点会落在它上面）。删除后焦点丢失时整树无焦点，
        // 由上方观察器重定向到兜底目标（2026-09-29 真机全路径验证通过）。
        // 注意：遥控器（keyevent）路径一切正常；仅 input tap（touch mode）会让
        // requestFocus 静默失效，但任意实体按键即恢复——TV 产品只走遥控器，无影响。
        Box(
            Modifier
                .onFocusChanged { rootContentFocus.value = it.hasFocus }
                .fillMaxSize()
        ) {
         Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // 播放页全屏沉浸：顶栏不参与组合，避免被播放页背景盖住后仍可被焦点导航命中（隐藏页签抢焦点）
            if (route != "player") {
            AppTitleBar(
                selected = tabKey,
                onSelect = { key ->
                    when (key) {
                        // M16：inclusive=false——回首页时若栈内已有 home 实例则复用（保留滚动位置），
                        // 与其他页签行为一致；原 inclusive=true 每次重建导致首页状态丢失。
                        "home" -> navController.navigate("home") {
                             popUpTo(navController.graph.startDestinationId) { inclusive = false }
                             launchSingleTop = true
                         }
                        // launchSingleTop：重复点同一页签不再叠层（叠层会让返回键"按了没反应"）
                        "search" -> navController.navigate("search") { launchSingleTop = true }
                        "settings" -> navController.navigate("settings") { launchSingleTop = true }
                        "mylist" -> navController.navigate("mylist") { launchSingleTop = true }
                    }
                }
            )
            }

                            Box(Modifier.weight(1f).fillMaxWidth()) {
                // 进出场过渡：页面切换不再硬切，遥控器操作有明确的视觉反馈
                NavHost(
                    navController,
                    startDestination = "home",
                    // 页面切换用短 tween（220ms）替代默认 spring：低配 TV 上更跟手、不掉帧
                    enterTransition = {
                        slideInHorizontally(initialOffsetX = { it / 4 }, animationSpec = tween(220)) +
                            fadeIn(animationSpec = tween(220))
                    },
                    exitTransition = { fadeOut(animationSpec = tween(160)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                    popExitTransition = {
                        slideOutHorizontally(targetOffsetX = { it / 4 }, animationSpec = tween(220)) +
                            fadeOut(animationSpec = tween(220))
                    }
                ) {
                    composable("home") {
                        val vm = com.tvmusic.ui.home.rememberVm { HomeViewModel(app) }
                        HomeScreen(
                            viewModel = vm,
                            onOpenDetail = { target ->
                                SheetTarget.set(target)
                                navController.navigate("sheet")
                            },
                            onOpenRecommend = { platform ->
                                navController.navigate(
                                    if (platform != null) {
                                        "recommend?platform=${Uri.encode(platform)}"
                                    } else "recommend"
                                ) { launchSingleTop = true }
                            },
                            onOpenTopList = { platform ->
                                navController.navigate(
                                    if (platform != null) {
                                        "toplist?platform=${Uri.encode(platform)}"
                                    } else "toplist"
                                ) { launchSingleTop = true }
                            },
                            onOpenPlayer = {
                                navController.navigate("player") { launchSingleTop = true }
                            },
                            onOpenMyList = {
                                navController.navigate("mylist") { launchSingleTop = true }
                            }
                        )
                    }
                    composable("search") {
                        val vm = com.tvmusic.ui.home.rememberVm { SearchViewModel(app) }
                        SearchScreen(
                            viewModel = vm,
                            onOpenDetail = { target ->
                                SheetTarget.set(target)
                                navController.navigate("sheet")
                            }
                        )
                    }
                    composable("sheet") {
                        val vm = com.tvmusic.ui.home.rememberVm { SheetViewModel(app) }
                        SheetScreen(vm, onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = "recommend?platform={platform}",
                        arguments = listOf(
                            navArgument("platform") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        val platform = backStackEntry.arguments?.getString("platform")
                        val vm = com.tvmusic.ui.home.rememberVm {
                            RecommendViewModel(app, platform)
                        }
                        RecommendScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenDetail = { target ->
                                SheetTarget.set(target)
                                navController.navigate("sheet")
                            }
                        )
                    }
                    composable(
                        route = "toplist?platform={platform}",
                        arguments = listOf(
                            navArgument("platform") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { backStackEntry ->
                        val platform = backStackEntry.arguments?.getString("platform")
                        val vm = com.tvmusic.ui.home.rememberVm {
                            TopListViewModel(app, platform)
                        }
                        TopListScreen(
                            viewModel = vm,
                            onBack = { navController.popBackStack() },
                            onOpenDetail = { target ->
                                SheetTarget.set(target)
                                navController.navigate("sheet")
                            }
                        )
                    }
                    composable("player") {
                        PlayerScreen(onBack = { navController.popBackStack() })
                    }
                    composable("mylist") {
                        com.tvmusic.ui.mylist.MyListScreen(
                            playback = app.playback,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("settings") {
                        val vm = com.tvmusic.ui.home.rememberVm { SettingsViewModel(app) }
                        SettingsScreen(viewModel = vm)
                    }
                }

                }

            // 迷你播放条：订阅收敛到独立 composable 内部——uiState 每秒刷新只重组
            // MiniPlayerHost 自身，不再让 App()/AppTitleBar/NavHost 跟着每秒重组。
            MiniPlayerHost(
                visible = route != "player",
                onOpenPlayer = {
                    navController.navigate("player") { launchSingleTop = true }
                }
            )
        }

        // P0-8：上次异常退出提示（崩溃日志只写不读 → 开发者永远拿不到）。
        // 只在"有新崩溃且用户还没确认"时弹一次；且必须等页面无其它弹层（anyOpen）
        // 才弹，避免和「继续播放」弹框叠在一起（P0-5 同类问题）。
        val crashPrompt = androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())
        }
        val crashKeepFocus = androidx.compose.runtime.remember {
            androidx.compose.ui.focus.FocusRequester()
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val application = context.applicationContext as? android.app.Application ?: return@LaunchedEffect
            var quiet = 0
            while (crashPrompt.value.isEmpty()) {
                val onHome = route == "home" || route == null
                // 必须"连续两拍没有弹层"且"最近 1.5 秒没有弹层开过"才提示。只判 anyOpen
                // 会被冷启动的时序坑骗到：首拍时 HomeScreen 还没组合、「继续播放」弹框尚未
                // 创建，anyOpen=false → 崩溃提示先开，等弹框后开就把提示压在底下（实测
                // dumpsys 里 #7=提示、#8=继续播放，遥控器先看到的是没反应的死弹框）。
                val idle = !com.tvmusic.ui.components.ModalWindows.anyOpen &&
                    System.currentTimeMillis() -
                        com.tvmusic.ui.components.ModalWindows.lastOpenedAtMillis() > 1500L
                quiet = if (onHome && idle) quiet + 1 else 0
                if (quiet >= 2 && com.tvmusic.core.CrashReporter.pendingPrompt(application)) {
                    crashPrompt.value = com.tvmusic.core.CrashReporter
                        .listCrashes(application).map { it.name }
                }
                kotlinx.coroutines.delay(1200)
            }
        }

        // 退出确认对话框：全站统一 ModalCard 风格
        if (showExitDialog.value) {
            com.tvmusic.ui.components.ExitConfirmDialog(
                onDismiss = { showExitDialog.value = false },
                onExit = {
                    showExitDialog.value = false
                    // 先无条件暂停：ExoPlayer 由 PlayerManager 单例持有，
                    // 仅 stopService 不会停播，进程存活时音频会继续放（与提示文案矛盾）
                    com.tvmusic.player.PlayerManager.pause()
                    // 先解绑会话控制器：bound service 不解绑会保住进程，stopService 也无效
                    com.tvmusic.player.PlayerManager.disconnectSession()
                    context.stopService(
                        android.content.Intent(context, com.tvmusic.player.PlaybackService::class.java)
                    )
                    context.stopService(
                        android.content.Intent(context, com.tvmusic.remote.RemoteConfigService::class.java)
                    )
                    (context as? android.app.Activity)?.finishAffinity()
                },
                initialFocus = exitButtonFocus
            )
        }

        // P0-8：崩溃提示弹层。日志只留在本机 filesDir/crash，需用户选择"保留待导出"
        // 或直接清除；确认后写 ack 标记，之后不再打扰。
        if (crashPrompt.value.isNotEmpty()) {
            com.tvmusic.ui.components.CrashPromptDialog(
                crashes = crashPrompt.value,
                onDismiss = {
                    com.tvmusic.core.CrashReporter.markPromptHandled(
                        context.applicationContext as android.app.Application
                    )
                    crashPrompt.value = emptyList()
                },
                onClear = {
                    val application = context.applicationContext as android.app.Application
                    com.tvmusic.core.CrashReporter.clearAll(application)
                    com.tvmusic.core.CrashReporter.markPromptHandled(application)
                    crashPrompt.value = emptyList()
                },
                onKeep = {
                    com.tvmusic.core.CrashReporter.markPromptHandled(
                        context.applicationContext as android.app.Application
                    )
                    crashPrompt.value = emptyList()
                },
                initialFocus = crashKeepFocus
            )
        }
        }
    }
}
}
