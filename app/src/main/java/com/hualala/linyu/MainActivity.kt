package com.hualala.linyu

import com.hualala.linyu.course.*
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hualala.linyu.api.NetworkModule
import com.hualala.linyu.data.canLogoutVoluntarily
import com.hualala.linyu.ui.LinYuToast
import com.hualala.linyu.ui.LocalToastPageTitleCenter
import com.hualala.linyu.ui.LoginScreen
import com.hualala.linyu.ui.MainScreen
import com.hualala.linyu.ui.MainViewModel
import com.hualala.linyu.ui.ScreenCenteredAlertDialog
import com.hualala.linyu.ui.SuliDryerHome
import com.hualala.linyu.ui.WishDock
import com.hualala.linyu.ui.SuliGuestHome
import com.hualala.linyu.ui.SuliHeader
import com.hualala.linyu.ui.SuliService
import com.hualala.linyu.ui.warmBackdrop
import com.hualala.linyu.ui.UserScreen
import com.hualala.linyu.ui.WalletScreen
import com.hualala.linyu.ui.openDryerPage
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.CircularRevealThemeHost
import com.hualala.linyu.ui.theme.LinYuTheme
import com.hualala.linyu.ui.theme.LocalThemeMode
import com.hualala.linyu.ui.theme.LocalCumulusEnabled
import com.hualala.linyu.ui.theme.LocalCumulusBackdropScope
import com.hualala.linyu.ui.theme.LinYuThemeSpecific
import com.hualala.linyu.ui.AppBackgroundLayer
import com.hualala.linyu.utils.BackgroundManager
import com.hualala.linyu.utils.BackgroundState
import com.hualala.linyu.ui.theme.ThemeMode
import com.hualala.linyu.utils.AppLogger
import com.hualala.linyu.utils.Notifier
import com.hualala.linyu.utils.PrefsHelper
import com.hualala.linyu.data.ShowerOrderTarget
import com.hualala.linyu.data.canRetryInBackground
import com.hualala.linyu.service.SettlementRetryService
import com.hualala.linyu.card.CARD_ACTION
import com.hualala.linyu.card.CampusScreen
import com.hualala.linyu.laundry.LAUNDRY_OPEN_ACTION
import com.hualala.linyu.laundry.LaundryIsland
import com.hualala.linyu.laundry.LaundryScreen
import com.hualala.linyu.express.ExpressScreen

/** 一次「从外部跳进来」的请求：落到哪个 tab、要不要直接进使用页 */
data class NavRequest(val tab: Int, val showShower: Boolean, val showerTarget: ShowerOrderTarget? = null)

class MainActivity : ComponentActivity() {
    override fun getClassLoader(): ClassLoader = javaClass.classLoader!!
    companion object {
        /** 从小组件跳进来时要打开哪个底部 tab（0 首页 / 1 账单 / 2 我的） */
        const val EXTRA_TAB = "linyu_tab"

        /** 从「正在使用」通知点进来：直接落到使用页。见 [com.hualala.linyu.utils.Notifier.showInUse] */
        const val EXTRA_SHOW_SHOWER = "linyu_show_shower"
        private const val PENDING_NAV = "suli.pending.navigation.v1"
    }

    /**
     * 待处理的跳转请求。
     *
     * ⚠️ 不能只在 `onCreate` 里读 intent。通知的 PendingIntent 带的是
     * `FLAG_ACTIVITY_CLEAR_TOP`，App 已经在跑的时候**不会重建 Activity**，
     * 而是走 `onNewIntent`——只读 onCreate 的话，第二次点通知就没反应了。
     */
    private val navRequest = mutableStateOf<NavRequest?>(null)
    private var schoolRequest by mutableStateOf<String?>(null)
    private var cardRequest by mutableIntStateOf(0)
    private var laundryRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android restores this bundle using the host loader unless told about the shower module.
        if (intent.action == OPEN && savedInstanceState == null) schoolRequest=intent.getStringExtra("lesson").orEmpty()
        val moduleLoader = classLoader
        savedInstanceState?.classLoader = moduleLoader
        savedInstanceState?.getBundle("androidx.lifecycle.BundlableSavedStateRegistry.key")?.let { registry ->
            registry.classLoader = moduleLoader
            registry.keySet().forEach { key -> registry.getBundle(key)?.classLoader = moduleLoader }
        }
        super.onCreate(savedInstanceState)
        com.hualala.linyu.express.ExpressViewPool.preload(applicationContext)
        com.hualala.linyu.ui.DryerAppearance.register(application)
        if (savedInstanceState == null && intent.action == CARD_ACTION) cardRequest++
        if (savedInstanceState == null && intent.action == LAUNDRY_OPEN_ACTION) laundryRequest++

        // 小组件可以带参数跳进来：账单卡片 → 账单页。
        // （附近设备的「选用」已经改成在桌面后台完成，不再往这里跳了）
        navRequest.value = if (savedInstanceState == null) intent.toNavRequest()
            else savedInstanceState.getBundle(PENDING_NAV)?.let { Intent().putExtras(it).toNavRequest() }
        // 启用 edge-to-edge：让内容延伸到状态栏/导航栏下方，
        // 这样自定义背景才能铺满到状态栏（各页面用 statusBarsPadding 自保内容位置）
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        PrefsHelper.init(this)
        Notifier.ensureChannels(this)
        AppLogger.init(this)
        AppLogger.installCrashHandler(this)

        val initialThemeMode = com.hualala.linyu.ui.theme.parseThemeMode(PrefsHelper.themeMode)
        val systemDarkNow = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        updateStatusBarColor(com.hualala.linyu.ui.theme.resolveDarkTheme(initialThemeMode, systemDarkNow))

        val hasToken = PrefsHelper.isLoggedIn
        if (hasToken) {
            NetworkModule.restoreFromPrefs()
            val owner = NetworkModule.session().owner
            val now = System.currentTimeMillis()
            if (PrefsHelper.getPendingSettlements().any { it.canRetryInBackground(owner, now) }) {
                SettlementRetryService.schedule(applicationContext)
            }
        }

        BackgroundState.refresh()
        setContent {
            val themeModeState = remember {
                mutableStateOf(com.hualala.linyu.ui.theme.parseThemeMode(PrefsHelper.themeMode))
            }

            // 状态声明在动画容器之外：切换动画会切换容器内的渲染分支，
            // 状态若声明在容器内会被重建（表现为切主题后跳回首页）
            var isLoggedIn by rememberSaveable { mutableStateOf(hasToken) }
            var showLogin by rememberSaveable { mutableStateOf(false) }
            var service by rememberSaveable { mutableStateOf(SuliService.SHOWER) }
            var dryerPersonal by rememberSaveable { mutableStateOf(false) }
            var currentTab by rememberSaveable { mutableStateOf(navRequest.value?.tab ?: 0) }
            var showKickedDialog by remember { mutableStateOf(false) }
            var showLogoutConfirm by remember { mutableStateOf(false) }
            var userSettingsVisible by rememberSaveable { mutableStateOf(false) }
            var editingCards by rememberSaveable { mutableStateOf(false) }
            val tabTitleCenters = remember { mutableStateMapOf<Int, Float>() }
            val mainViewModel: MainViewModel = viewModel()
            var hub by rememberSaveable { mutableStateOf(navRequest.value==null && cardRequest==0 && laundryRequest==0) }
            var hubTab by rememberSaveable { mutableIntStateOf(0) }
            var billSource by rememberSaveable { mutableIntStateOf(0) }
            var expressFullscreen by rememberSaveable { mutableStateOf(false) }
            fun showBills(index:Int) {
                if (!mainViewModel.isShowering) { billSource=index;hubTab=3;hub=true }
            }
            var cardRoute by rememberSaveable { mutableIntStateOf(0) }
            var directShowerWallet by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(schoolRequest){
                if(schoolRequest!=null){
                    if(mainViewModel.isShowering)schoolRequest=null else hub=true
                }
            }
            LaunchedEffect(cardRequest, mainViewModel.isShowering) {
                if (mainViewModel.isShowering) {
                    hub=false
                    service = SuliService.SHOWER
                    if (cardRequest > 0) mainViewModel.toastMessage = "请先结束当前用水"
                    cardRequest = 0
                } else if (cardRequest > 0) {
                    hub=false;cardRoute=0
                    service = SuliService.CARD
                    showLogin = false
                    currentTab = 0
                    userSettingsVisible = false
                    cardRequest = 0
                }
            }

            LaunchedEffect(laundryRequest, mainViewModel.isShowering) {
                if (mainViewModel.isShowering) {
                    hub = false
                    service = SuliService.SHOWER
                    if (laundryRequest > 0) mainViewModel.toastMessage = "请先结束当前用水"
                    laundryRequest = 0
                } else if (laundryRequest > 0) {
                    hub = false
                    service = SuliService.LAUNDRY
                    showLogin = false
                    currentTab = 0
                    userSettingsVisible = false
                    laundryRequest = 0
                }
            }

            // 消费跳转请求：冷启动和「App 已在跑时再点通知」走的是同一条路
            // （后者经 onNewIntent 更新 navRequest，这里会重新触发）
            LaunchedEffect(navRequest.value, isLoggedIn) {
                val nav = navRequest.value ?: return@LaunchedEffect
                hub=false
                service = SuliService.SHOWER
                if (!isLoggedIn) return@LaunchedEffect   // 还没登录，等登进来再说
                if (nav.showShower && nav.showerTarget?.currentOrder() == null) {
                    navRequest.value = null
                    mainViewModel.toastMessage = "通知对应的订单已结束或不属于当前账号"
                    return@LaunchedEffect
                }
                if (nav.showShower) mainViewModel.restoreShowerScreen(mainViewModel.phone, nav.showerTarget)
                if(nav.tab==1 && !nav.showShower) showBills(1) else currentTab = nav.tab
                navRequest.value = null
            }

            CircularRevealThemeHost(
                themeModeState = themeModeState,
                backgroundScope = if (mainViewModel.isShowering) BackgroundManager.SCOPE_SHOWER
                    else BackgroundManager.SCOPE_HOME,
                onThemeChanged = { mode ->
                    // 动画结束：持久化主题
                    PrefsHelper.themeMode = mode.name
                },
                onThemePreview = { mode ->
                    // 内容切换点同步状态栏，避免"慢半拍"
                    val sysDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                    updateStatusBarColor(com.hualala.linyu.ui.theme.resolveDarkTheme(mode, sysDark))
                }
            ) {

                val night=com.hualala.linyu.ui.theme.AppColors.isDark
                androidx.compose.runtime.SideEffect {
                    com.hualala.linyu.ui.DryerAppearance.dark=night
                    updateStatusBarColor(night)
                }
                LaunchedEffect(mainViewModel.kickedOut, isLoggedIn) {
                    if (mainViewModel.kickedOut && !showKickedDialog && isLoggedIn) {
                        showKickedDialog = true
                    }
                }

                // 登录后启动挤号心跳；退到后台就停，避免一直在后台轮询耗电。
                // 用生命周期观察者而不是给 ViewModel 加依赖，省一个库。
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner, isLoggedIn) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                if (isLoggedIn) mainViewModel.startKickWatch()
                                // 对齐一次洗澡状态：期间可能已经在后台被关掉了
                                // （服务检测到 / 通知栏按钮），而界面还停在洗澡页
                                mainViewModel.reconcileShowerOnResume()
                                LaundryIsland.sync(this@MainActivity)
                                com.hualala.linyu.laundry.LaundryNoticeBridge.ensureListenerBound(this@MainActivity)
                                if (!hub || mainViewModel.isShowering) {
                                    runCatching { SchoolLive.refreshAsync(this@MainActivity, Store.load(this@MainActivity)) }
                                }
                            }
                            Lifecycle.Event.ON_STOP -> {
                                if (!hub || mainViewModel.isShowering) {
                                    runCatching { SchoolLive.refreshAsync(this@MainActivity, Store.load(this@MainActivity)) }
                                }
                            }
                            Lifecycle.Event.ON_PAUSE -> mainViewModel.stopKickWatch()
                            else -> {}
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    // 冷启动时可能已经处于 RESUMED（登录态是从本地恢复的），
                    // 那样就等不到下一次 ON_RESUME 了，这里补一次
                    if (isLoggedIn &&
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        mainViewModel.startKickWatch()
                    }
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        mainViewModel.stopKickWatch()
                    }
                }

                com.hualala.linyu.ui.IslandIntro(
                    this@MainActivity,
                    normalHome = hub && hubTab == 0 && !mainViewModel.isShowering &&
                        navRequest.value == null && cardRequest == 0 && laundryRequest == 0 && schoolRequest == null &&
                        !showKickedDialog && !showLogoutConfirm
                )
                com.hualala.linyu.ui.BackendStartupOverlay(
                    context = this@MainActivity,
                    projectId = NetworkModule.session().projectId,
                    userId = NetworkModule.session().userId,
                )
                if(hub && !mainViewModel.isShowering) {
                    Box(Modifier.fillMaxSize().warmBackdrop()){
                        if (!LocalCumulusEnabled.current) AppBackgroundLayer(BackgroundManager.SCOPE_HOME)
                        SchoolHub(this@MainActivity,hubTab,{hubTab=it},isLoggedIn,schoolRequest,{schoolRequest=null},mainViewModel,billSource,{billSource=it}) { label->
                            if(label=="吹风订单")openDryerPage(this@MainActivity,"orders")
                            else {
                                service=when(label){
                                    "校园卡","校园卡账单","卡设置"->SuliService.CARD
                                    "吹风","风设置"->SuliService.DRYER
                                    "洗烘"->SuliService.LAUNDRY
                                    "取件码"->SuliService.EXPRESS
                                    else->SuliService.SHOWER
                                }
                                cardRoute=when(label){"校园卡账单"->1;"卡设置"->2;else->0}
                                currentTab=when(label){"洗澡账单","洗澡钱包"->1;"水设置"->2;else->0}
                                directShowerWallet=label=="洗澡钱包"
                                dryerPersonal=label=="风设置"
                                showLogin=!isLoggedIn && currentTab!=0
                                userSettingsVisible=false
                                editingCards=false
                                if(service==SuliService.DRYER)SchoolLive.yieldToService(this@MainActivity)
                                hub=false
                            }
                        }
                    }
                } else Box(Modifier.fillMaxSize().warmBackdrop()) {
                    if (!LocalCumulusEnabled.current) AppBackgroundLayer(
                        if (mainViewModel.isShowering) BackgroundManager.SCOPE_SHOWER else BackgroundManager.SCOPE_HOME)
                    Column(Modifier.fillMaxSize()) {
                    BackHandler(!mainViewModel.isShowering){hub=true}
                    if (!mainViewModel.isShowering && !(service == SuliService.EXPRESS && expressFullscreen)) SuliHeader(
                        service = service,
                        onAccount = if(service==SuliService.CARD || service==SuliService.LAUNDRY || service==SuliService.EXPRESS || showLogin) null else ({
                            if(service==SuliService.DRYER) dryerPersonal=!dryerPersonal
                            else if(isLoggedIn) currentTab=if(currentTab==2)0 else 2 else showLogin=true
                        }),
                        onWallet = if(service==SuliService.SHOWER && !showLogin) ({
                            if(isLoggedIn)currentTab=if(currentTab==1)0 else 1 else showLogin=true
                        }) else null,
                        showBack = true,
                        onBack = {
                            if(service==SuliService.DRYER && dryerPersonal)dryerPersonal=false
                            else if(showLogin) showLogin=false
                            else if(service==SuliService.SHOWER && currentTab==1 && directShowerWallet) { directShowerWallet=false; hub=true }
                            else if(service==SuliService.SHOWER && currentTab!=0) currentTab=0
                            else hub=true
                        },
                        onService = { next ->
                            if (next != service) {
                                expressFullscreen = false
                                cardRoute=0
                                service = next
                                dryerPersonal = false
                                showLogin = false
                                currentTab = 0
                                userSettingsVisible = false
                            }
                        },
                        onOrders = if (service == SuliService.CARD || service == SuliService.LAUNDRY || service == SuliService.EXPRESS) null else ({
                            showBills(if(service==SuliService.DRYER) 2 else 1)
                        })
                    )
                    Box(Modifier.fillMaxWidth().weight(1f).let { base ->
                        if (service == SuliService.EXPRESS && expressFullscreen) base.statusBarsPadding().navigationBarsPadding()
                        else base
                    }) {
                    if (service == SuliService.CARD) {
                        CampusScreen(this@MainActivity, cardRequest,cardRoute, {showBills(0)}) { hub=true }
                    } else if (service == SuliService.LAUNDRY) {
                        LaundryScreen(this@MainActivity)
                    } else if (service == SuliService.EXPRESS) {
                        ExpressScreen(
                            activity = this@MainActivity,
                            onFullscreenChange = { expressFullscreen = it },
                            onBackToHub = { expressFullscreen = false; hub = true }
                        )
                    } else if (service == SuliService.DRYER) {
                        BackHandler(dryerPersonal) { dryerPersonal = false }
                        SuliDryerHome(this@MainActivity, dryerPersonal) { showBills(2) }
                    } else if (!isLoggedIn) {
                        BackHandler(showLogin) { showLogin = false }
                        if (!showLogin) SuliGuestHome(onLogin = { showLogin = true })
                        else LoginScreen(onLoginSuccess = { phone ->
                            // 开一次全新会话：清掉上一轮被挤号留下的标志与在途请求，
                            // 否则登录进去会立刻又被弹出去，得反复登第二次
                            mainViewModel.beginSession()
                            mainViewModel.phone = phone
                            isLoggedIn = true; showLogin = false; currentTab = 0
                        })
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // 三大主页面弹性视差左右滑移（对齐 MudLife 的交互）
                            AnimatedContent(
                                targetState = if (mainViewModel.isShowering) 0 else currentTab,
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    val springSpec = spring<IntOffset>(dampingRatio = 0.78f, stiffness = 420f)
                                    val fadeSpec = spring<Float>(stiffness = 420f)
                                    (slideInHorizontally(
                                        animationSpec = springSpec,
                                        initialOffsetX = { fullWidth -> if (forward) fullWidth else -fullWidth }
                                    ) + fadeIn(animationSpec = fadeSpec))
                                        .togetherWith(
                                            slideOutHorizontally(
                                                animationSpec = springSpec,
                                                targetOffsetX = { fullWidth -> if (forward) -fullWidth else fullWidth }
                                            ) + fadeOut(animationSpec = fadeSpec)
                                        )
                                },
                                label = "PageSpringTransition"
                            ) { tab ->
                                CompositionLocalProvider(LocalToastPageTitleCenter provides { center ->
                                    tabTitleCenters[tab] = center
                                }) {
                                    when (tab) {
                                        0 -> MainScreen(
                                            phone = mainViewModel.phone, viewModel = mainViewModel,
                                            editMode = editingCards, onEditModeChange = { editingCards = it },
                                            onOpenLaundry = {
                                                hub = false
                                                service = SuliService.LAUNDRY
                                                showLogin = false
                                                currentTab = 0
                                            }
                                        )
                                        1 -> WalletScreen(viewModel = mainViewModel)
                                        2 -> UserScreen(phone = mainViewModel.phone, viewModel = mainViewModel,
                                            onLogout = { showLogoutConfirm = true },
                                            onSettingsVisibilityChanged = { userSettingsVisible = it },
                                            editMode = editingCards, onEditModeChange = { editingCards = it })
                                    }
                                }
                            }
                        }
                    }

                    // Toast 和弹窗放在 Box 内部最上层
                    LinYuToast(
                        message = mainViewModel.toastMessage,
                        titleCenterY = {
                            when {
                                service == SuliService.DRYER -> null
                                isLoggedIn && !mainViewModel.isShowering -> tabTitleCenters[currentTab]
                                else -> null
                            }
                        },
                        onDismiss = { mainViewModel.toastMessage = null }
                    )

                    if (showKickedDialog) {
                        ScreenCenteredAlertDialog(
                            onDismissRequest = {},
                            title = { Text("登录已失效", fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                            text = {
                                Text(
                                    "账户已在别处登录，请重新登陆。",
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            confirmButton = {
                                Button(onClick = {
                                    showKickedDialog = false
                                    mainViewModel.logout(preserveActiveRecovery = true)
                                    editingCards = false
                                    isLoggedIn = false
                                }, modifier = Modifier.fillMaxWidth()) { Text("确定") }
                            }
                        )
                    }

                    if (showLogoutConfirm) {
                        val canLogout = canLogoutVoluntarily(PrefsHelper.getActiveOrders())
                        ScreenCenteredAlertDialog(
                            onDismissRequest = { showLogoutConfirm = false },
                            title = { Text(if (canLogout) "确认退出" else "无法退出") },
                            text = { Text(if (canLogout)
                                "确定退出登录？" else "设备使用中，无法退出") },
                            confirmButton = {
                                TextButton(onClick = {
                                    showLogoutConfirm = false
                                    if (canLogout) {
                                        mainViewModel.logout()
                                        editingCards = false
                                        isLoggedIn = false
                                        userSettingsVisible = false
                                    }
                                }) {
                                    Text(
                                        if (canLogout) "退出" else "返回",
                                        color = if (canLogout) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            dismissButton = if (canLogout) {
                                { TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") } }
                            } else null
                        )
                    }
                }
                    if (!mainViewModel.isShowering && !showLogin && !userSettingsVisible && !editingCards && !(service == SuliService.EXPRESS && expressFullscreen)) {
                        val selected = when {
                            service==SuliService.SHOWER && currentTab==1 -> 3
                            service==SuliService.SHOWER && currentTab==2 || service==SuliService.DRYER && dryerPersonal -> 4
                            else -> 2
                        }
                        WishDock(selected, { target ->
                            if(target==3) showBills(when(service) {
                                SuliService.CARD->0
                                SuliService.SHOWER->1
                                SuliService.DRYER->2
                                SuliService.LAUNDRY->0
                                SuliService.EXPRESS->0
                            }) else {hubTab=target;hub=true}
                        },Modifier.navigationBarsPadding())
                    }
                    }
                }
            }
        }
    }

    /** App 已经在跑时再点通知/小组件，走这里（见 [navRequest] 的注释） */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        navRequest.value?.let { nav ->
            val copy = Intent().putExtra(EXTRA_TAB, nav.tab).putExtra(EXTRA_SHOW_SHOWER, nav.showShower)
            nav.showerTarget?.putInto(copy)
            outState.putBundle(PENDING_NAV, copy.extras)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if(intent.action==OPEN) schoolRequest=intent.getStringExtra("lesson").orEmpty()
        if (intent.action == CARD_ACTION) {
            navRequest.value = null
            cardRequest++
        }
        if (intent.action == LAUNDRY_OPEN_ACTION) {
            navRequest.value = null
            laundryRequest++
        }
        intent.toNavRequest()?.let { navRequest.value = it }
    }

    /** intent 里没带任何跳转参数时返回 null，避免把用户当前的 tab 冲掉 */
    private fun Intent?.toNavRequest(): NavRequest? {
        if (this == null) return null
        val tab = getIntExtra(EXTRA_TAB, -1)
        val showShower = getBooleanExtra(EXTRA_SHOW_SHOWER, false)
        if (tab < 0 && !showShower) return null
        val target = if (showShower) ShowerOrderTarget.fromIntent(this) else null
        return NavRequest(tab = if (tab in 0..2) tab else 0, showShower = showShower, showerTarget = target)
    }

    override fun onDestroy() {
        com.hualala.linyu.express.ExpressViewPool.destroy(this)
        super.onDestroy()
    }

    private fun updateStatusBarColor(isDarkMode: Boolean) {
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        // 导航栏保持透明，让背景/底部卡片延伸到手势区域；
        // Android 10+ 的对比度保护会强行加一层不透明底色，必须关闭。
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }

        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDarkMode
            isAppearanceLightNavigationBars = !isDarkMode
        }
    }
}
