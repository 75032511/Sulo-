package com.hualala.linyu.card

import android.annotation.SuppressLint
import android.app.Activity
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.ui.cobaltHero
import android.graphics.Bitmap
import android.view.WindowManager
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.ui.theme.*
import com.hualala.linyu.ui.WarmAction
import com.hualala.linyu.ui.cumulusCard

@Composable internal fun CampusScreen(activity: Activity, request: Int, route:Int=0, bills:()->Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val s = remember { CardSession(activity.applicationContext,scope,route) }
    val owner = LocalLifecycleOwner.current
    var liveDisabled by remember { mutableStateOf(false) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _,event ->
            when(event) {
                Lifecycle.Event.ON_RESUME -> {
                    s.resume()
                    val nm = activity.getSystemService(android.app.NotificationManager::class.java)
                    liveDisabled = runCatching {
                        nm == null || !nm.areNotificationsEnabled() ||
                            (android.os.Build.VERSION.SDK_INT >= 36 && !nm.canPostPromotedNotifications())
                    }.getOrDefault(false)
                }
                Lifecycle.Event.ON_PAUSE -> s.pause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            s.dispose()
        }
    }
    val sensitive = s.page == Page.LOGIN || (s.logged && s.page != Page.DEMO)
    DisposableEffect(sensitive) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val added = !BuildConfig.ALLOW_SCREENSHOTS && sensitive && (activity.window.attributes.flags and flag) == 0
        if (added) activity.window.addFlags(flag)
        onDispose { if (added) activity.window.clearFlags(flag) }
    }
    LaunchedEffect(request) { if (request > 0) s.home() }
    BackHandler { if (s.page == Page.CODE) back() else s.home() }
    CompositionLocalProvider(LocalContentColor provides AppColors.TextPrimary) {
        if (s.rechargeHint && s.page == Page.CODE) RechargeHint(s::dismissRecharge)
        if (s.page == Page.LOGIN) {
            Login(activity,s)
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
            when (s.page) {
                Page.BILL -> BillScreen(s)
                Page.MINE -> CardProfile(activity,s,liveDisabled)
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal=19.dp),
                    contentPadding = PaddingValues(top=6.dp,bottom=16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (s.page == Page.DEMO) {
                    item { Panel {
                        Text("原子岛模拟测试",fontSize=21.sp,fontWeight=FontWeight.Bold)
                        Text(if (s.seconds > 0) s.seconds.toString()+" 秒" else s.demo,
                            fontSize=20.sp,fontWeight=FontWeight.Bold,color=AppColors.Accent)
                        Text("仅演示倒计时和消费提醒，不会扣款或写入账单。",color=AppColors.TextSecondary)
                        if (s.error.isNotEmpty()) Text(s.error)
                        Major("结束测试并返回") { s.mine() }
                        Row {
                            Minor("重新模拟") { s.simulate() }
                            Minor("只测消费结果") { s.simulate(true) }
                        }
                    } }
                } else {
                    item { Panel {
                        Text(if (s.logged) "校园卡付款码" else "昆明理工大学 · 校园卡",
                            fontSize=20.sp,fontWeight=FontWeight.Bold)
                        if (s.loading) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(if (s.logged) "正在向学校获取付款码…" else "正在检查登录状态…")
                        }
                        if (s.error.isNotBlank()) Text(s.error,color=AppColors.Accent)
                        if (s.note.isNotBlank()) Text(s.note,fontWeight=FontWeight.SemiBold)
                        val image = s.bitmap
                        if (image != null && s.seconds > 0) {
                            Image(image.asImageBitmap(),"校园卡在线付款码",
                                modifier=Modifier.widthIn(max=226.dp).fillMaxWidth().aspectRatio(1f),
                                filterQuality=FilterQuality.None)
                            Text("在线码  ·  "+s.seconds+" 秒后刷新",color=AppColors.TextSecondary)
                        }
                        if (!s.logged && !s.loading) {
                            Text("登录后可直接出示付款码，查看余额和消费记录。",color=AppColors.TextSecondary)
                            Major("校园统一认证登录") { s.login() }
                        }
                        if (s.logged && !s.loading) {
                            Major(if (image == null) "重新获取" else "刷新付款码") { s.refresh() }
                        }
                    } }
                    s.card?.let { card ->
                        item { Column(Modifier.fillMaxWidth().cobaltHero().clickable { s.refreshBalanceNow() }.padding(20.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (s.refreshingBalance) "正在刷新余额…" else "可用余额  ·  ${card.state}  ·  点按刷新",
                                        color = Color.White,
                                        style = Wishdrift.RowTitle
                                    )
                                    card.balance?.let { com.hualala.linyu.ui.RollingFen(it) }
                                        ?: Text("—",color=Color.White,style=Wishdrift.Display)
                                    if (s.book.isLow(card.balance)) Text("余额较低",color=Color.White,style=Wishdrift.Meta)
                                }
                                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                    if (LocalCumulusEnabled.current)
                                        WarmAction("充值", { s.recharge() }, Modifier.widthIn(min = 76.dp),
                                            enabled = card.state == "正常", compact = true)
                                    else Button(onClick={ s.recharge() }, enabled=card.state=="正常",
                                        colors=ButtonDefaults.buttonColors(containerColor=AppColors.Accent,contentColor=Color.White)) {
                                        Text("充值",fontWeight=FontWeight.Bold)
                                    }

                                }
                            }
                        } }
                    }
                }
                }
            }
            }
            if(s.page!=Page.DEMO) {
                Row(Modifier.fillMaxWidth().padding(horizontal=18.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                    TextButton({s.home()},enabled=s.page!=Page.CODE){Text("付款码")}
                    TextButton(bills,enabled=s.page!=Page.BILL){Text("卡账单")}
                    TextButton({s.mine()},enabled=s.page!=Page.MINE && !s.loading){Text("卡设置")}
                }
            }
        }
    }
}
@Composable internal fun Panel(body: @Composable ColumnScope.() -> Unit) {
    val cumulus = LocalCumulusEnabled.current
    Column(Modifier.fillMaxWidth().then(if(cumulus) Modifier.cumulusCard()
        else Modifier.background(AppColors.SolidSurface,RoundedCornerShape(25.dp)))
        .padding(if(cumulus) Wishdrift.CardPadding else 18.dp),verticalArrangement=Arrangement.spacedBy(12.dp),
        horizontalAlignment=Alignment.CenterHorizontally,content=body)
}
@Composable internal fun Major(text: String, action: () -> Unit) {
    if (LocalCumulusEnabled.current) {
        WarmAction(text, action)
        return
    }
    Button(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
        colors=ButtonDefaults.buttonColors(containerColor=AppColors.Accent,contentColor=Color.White)) {
        Text(text,fontSize=16.sp,fontWeight=FontWeight.Bold)
    }
}
@Composable internal fun Minor(text: String, action: () -> Unit) {
    TextButton(onClick=action) { Text(text,color=AppColors.TextPrimary,fontWeight=FontWeight.SemiBold) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable private fun Login(activity: Activity,s: CardSession) {
    var problem by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    DisposableEffect(activity) {
        val window = activity.window
        val prior = window.attributes.softInputMode
        // Keep the document at its full height. Only its scrollable tail needs extra space.
        val layout = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        window.setSoftInputMode((prior and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or layout)
        onDispose { window.setSoftInputMode(prior) }
    }
    val web = remember {
        WebView(activity).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            isSaveEnabled = false
            webViewClient = object : WebViewClient() {
                private fun checkUrl(url: String): Boolean {
                    if (!loginHost(url)) {
                        problem = "登录页跳转到了校外地址，已停止加载"
                        return true
                    }
                    val auth = callback(url) ?: return false
                    s.accept(auth)
                    return true
                }
                override fun shouldOverrideUrlLoading(v: WebView,r: WebResourceRequest): Boolean =
                    r.isForMainFrame && checkUrl(r.url.toString())
                override fun onPageStarted(v: WebView,url: String,icon: Bitmap?) {
                    loading = true
                    if (checkUrl(url)) v.stopLoading()
                }
                private fun prepareForm(v: WebView, url: String) {
                    if (schoolLoginForm(url) && schoolLoginForm(v.url.orEmpty())) {
                        v.evaluateJavascript(LOGIN_CARET, null)
                    }
                }
                override fun onPageCommitVisible(v: WebView, url: String) {
                    prepareForm(v, url)
                }
                override fun onPageFinished(v: WebView, url: String) {
                    prepareForm(v, url)
                    loading = false
                }
                override fun doUpdateVisitedHistory(v: WebView,url: String,reload: Boolean) {
                    if (checkUrl(url)) v.stopLoading()
                }
                override fun onReceivedError(v: WebView,r: WebResourceRequest,e: WebResourceError) {
                    if (r.isForMainFrame) problem = "无法加载学校登录页，请检查网络"
                }
            }
            loadUrl(LOGIN)
        }
    }
    DisposableEffect(web) {
        onDispose { web.stopLoading(); web.clearHistory(); web.destroy() }
    }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(web, keyboardOpen, loading) {
        if (!loading && schoolLoginForm(web.url.orEmpty())) {
            web.evaluateJavascript(loginKeyboardScript(keyboardOpen), null)
        }
    }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Minor("返回卡包") { s.home() }
            Minor("重新加载") { problem = ""; web.loadUrl(LOGIN) }
        }
        if (problem.isNotEmpty()) Text(problem,Modifier.padding(16.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory={web},modifier=Modifier.fillMaxSize())
            if (loading && problem.isEmpty()) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = AppColors.Accent)
            }
        }
    }
}
