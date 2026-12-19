package com.hualala.linyu.course

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.gson.JsonParser
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.card.LOGIN_CARET
import com.hualala.linyu.card.loginKeyboardScript
import com.hualala.linyu.card.schoolLoginForm
import kotlinx.coroutines.*

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable fun Desk.CampusImport(a:Activity,j:WebJob){
    val route = remember(j) { SchoolLogin(j.campus, j.quiet) }
    var info by remember { mutableStateOf("正在打开校园统一认证…") }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf(false) }
    var navigation by remember { mutableIntStateOf(0) }
    var disposed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf(false) }
    var portalForwarded by remember { mutableStateOf(false) }
    var landingHandled by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(LoginPage.TABLE) }
    var busy by remember{mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    var terms by remember { mutableStateOf<ImportTerms?>(null) }
    var which by remember{mutableStateOf(j.termId)}
    val isolated=remember{runCatching{WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)}.getOrDefault(false)}
    if(!isolated){
        LaunchedEffect(Unit){status="请更新 Android 系统 WebView，以支持教务身份隔离";job=null;if(!j.quiet)msg(status)}
        return
    }
    fun fail(reason:String){
        if(disposed) return
        busy=false
        loading=false
        problem=true
        info=reason
        if(j.quiet && job==j){status="未能同步，沿用离线课表 · 可手动登录";job=null}
    }
    val view=remember{
        WebView(a).apply{
            WebViewCompat.setProfile(this,"school-"+school.profile.id)
            isSaveEnabled=false
            settings.apply{
                javaScriptEnabled=true
                domStorageEnabled=true
                allowFileAccess=false
                allowContentAccess=false
                mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
            if(!j.quiet) webChromeClient=WebChromeClient()
            webViewClient=object:WebViewClient(){
                private fun block(v:WebView,link:String):Boolean {
                    val upgrade=route.secureReturn(link)
                    if(upgrade!=null){
                        v.loadUrl(upgrade)
                        return true
                    }
                    when(route.page(link)){
                        LoginPage.BLOCK -> fail("无法打开此跳转，请重新进入学校统一认证")
                        LoginPage.EXPIRED -> fail("需要重新登录教务")
                        else -> return false
                    }
                    return true
                }
                override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean =
                    r.isForMainFrame && block(v,r.url.toString())

                override fun onPageStarted(v:WebView,link:String,icon:Bitmap?){
                    navigation++
                    landingHandled=false
                    portalForwarded=false
                    ready=false
                    busy=false
                    terms=null
                    loading=true
                    problem=false
                    val page=route.page(link)
                    step=page
                    if(page==LoginPage.BLOCK || page==LoginPage.EXPIRED){
                        v.stopLoading()
                        block(v,link)
                        return
                    }
                    info=when(page){
                        LoginPage.AUTH -> "请在学校页面完成统一身份认证"
                        LoginPage.TABLE -> "正在连接个人课表…"
                        LoginPage.PORTAL -> "正在打开师生登录…"
                        else -> "正在连接学校教务…"
                    }
                }

                private fun caret(v:WebView,link:String){
                    if(!j.quiet && schoolLoginForm(link) && schoolLoginForm(v.url.orEmpty()))
                        v.evaluateJavascript(LOGIN_CARET,null)
                }
                // Page commit and page finish can both arrive for one navigation.
                // Only the first portal visit may auto-open the university SSO.
                private fun portal(v:WebView) {
                    if(portalForwarded || disposed || j.quiet)return
                    portalForwarded=true
                    step=LoginPage.PORTAL
                    if(!route.beginSignIn()){
                        loading=false
                        info="教务返回了登录页。请点「师生登录」，完成认证后再打开「个人课表」。"
                        return
                    }
                    info="正在进入学校统一认证…"
                    val seen=navigation
                    v.post {
                        if(!disposed && !problem && !manual && seen==navigation &&
                            route.page(v.url.orEmpty())==LoginPage.PORTAL){
                            // Use the same HTTPS destination as the official 师生登录 button,
                            // retaining the current browser profile and school session.
                            v.loadUrl(route.signIn)
                        }
                    }
                }
                override fun onPageCommitVisible(v:WebView,link:String){
                    if(disposed)return
                    caret(v,link)
                    if(route.page(link)==LoginPage.PORTAL && route.page(v.url.orEmpty())==LoginPage.PORTAL)portal(v)
                }

                override fun onPageFinished(v:WebView,link:String){
                    if(disposed || problem)return
                    val current=route.page(v.url.orEmpty())
                    if(current!=route.page(link))return
                    loading=false
                    step=current
                    when(current){
                        LoginPage.PORTAL -> portal(v)
                        LoginPage.AUTH -> {
                            info="请点学校表单内的登录按钮，完成认证后会自动打开课表"
                            caret(v,link)
                        }
                        LoginPage.TABLE -> if(!ready){
                            ready=true
                            which=j.termId
                            busy=true
                        }
                        LoginPage.CALLBACK, LoginPage.LANDING -> {
                            if(landingHandled)return
                            landingHandled=true
                            info="请先完成学校页面提示，再进入个人课表"
                            if(manual)return
                            val seen=navigation
                            scope.launch {
                                // Leave time for redirects and the school's own role selection.
                                delay(2000)
                                if(disposed || problem || manual || seen!=navigation ||
                                    route.page(v.url.orEmpty())!=current)return@launch
                                if(route.forwardToTable()){
                                    info="正在打开个人课表…"
                                    v.loadUrl(route.table)
                                }else if(j.quiet)fail("教务未返回个人课表")
                                else info="请完成教务身份选择，再点「个人课表」"
                            }
                        }
                        LoginPage.EXPIRED, LoginPage.BLOCK -> fail("教务登录未完成，请重试")
                    }
                }
                override fun onReceivedError(v:WebView,r:WebResourceRequest,e:WebResourceError){
                    if(!r.isForMainFrame || disposed)return
                    val why=when(e.errorCode){
                        WebViewClient.ERROR_TIMEOUT -> "连接超时"
                        WebViewClient.ERROR_HOST_LOOKUP -> "无法解析学校域名"
                        WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "安全连接失败"
                        WebViewClient.ERROR_REDIRECT_LOOP -> "学校重定向次数过多"
                        else -> "页面连接失败（"+e.errorCode+"）"
                    }
                    fail(why+"，可重试或使用学校原页")
                }
                override fun onReceivedHttpError(v:WebView,r:WebResourceRequest,response:WebResourceResponse){
                    if(r.isForMainFrame && response.statusCode>=400)fail("学校页面暂时不可用（HTTP "+response.statusCode+"），请稍后重试")
                }
            }
        }
    }
    DisposableEffect(view){
        val window=a.window
        val flag=WindowManager.LayoutParams.FLAG_SECURE
        val add=!BuildConfig.ALLOW_SCREENSHOTS && !j.quiet && window.attributes.flags and flag==0
        val prior=window.attributes.softInputMode
        if(add)window.addFlags(flag)
        if(!j.quiet)window.setSoftInputMode(
            (prior and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        )
        view.loadUrl(route.entry)
        onDispose{
            disposed=true
            if(!j.quiet)window.setSoftInputMode(prior)
            if(add)window.clearFlags(flag)
            view.webViewClient=WebViewClient()
            view.stopLoading()
            view.destroy()
        }
    }
    val keyboardOpen=WindowInsets.ime.getBottom(LocalDensity.current)>0
    LaunchedEffect(view,keyboardOpen,loading,navigation){
        if(!j.quiet && !loading && schoolLoginForm(view.url.orEmpty()))
            view.evaluateJavascript(loginKeyboardScript(keyboardOpen),null)
    }
    LaunchedEffect(navigation,loading){
        if(loading && !j.quiet){
            delay(15000)
            if(loading) info="加载较慢，可点「师生登录」直达认证，或选择「学校原页」"
        }
    }
    LaunchedEffect(j){if(j.quiet){delay(45000);if(job==j)fail("超时")}}
    LaunchedEffect(busy,which,navigation){
        if(!busy || !ready || !route.canImport(view.url))return@LaunchedEffect
        problem=false
        info=if(which.isBlank())"正在读取学期…" else "正在读取已发布课表…"
        val target=which
        require(target.matches(Regex("[0-9]{0,16}")))
        view.evaluateJavascript(script.replace("TERM_ID",target),null)
        repeat(180){
            delay(250)
            if(!route.canImport(view.url))return@LaunchedEffect
            val reply=CompletableDeferred<String>()
            view.evaluateJavascript("window.suliResult || null"){reply.complete(it?:"null")}
            val json=reply.await()
            if(json!="null" && route.canImport(view.url)){
                runCatching{
                    require(json.length<=1_500_000)
                    val data=JsonParser.parseString(json).asJsonObject
                    when{
                        data.has("error")->fail(data["error"].asString)
                        data.has("terms")->{
                            terms=ImportTerms.parse(data.getAsJsonArray("terms"))
                            info="核对后再保存"
                            busy=false
                        }
                        else->preview(Imports.kust(json).copy(remote=j.campus.toString()+"/"+target),j.quiet)
                    }
                }.onFailure{fail("教务数据格式发生变化，已保留原课表")}
                return@LaunchedEffect
            }
        }
        fail("读取超时，请检查登录状态")
    }
    if(!j.quiet){
        fun restart(original:Boolean){
            navigation++
            manual=original
            route.retry(manual=original)
            problem=false
            busy=false
            ready=false
            loading=true
            info=if(original)"请在学校原页选择「师生登录」" else "正在连接教务…"
            view.stopLoading()
            view.loadUrl(route.entry)
        }
        BackHandler{job=null}
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()){
            Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                TextButton({job=null}){Text("返回")}
                if(!ready && (step!=LoginPage.AUTH || problem || loading))TextButton({
                    route.retry(manual)
                    route.beginSignIn()
                    problem=false
                    view.loadUrl(route.signIn)
                }){Text("师生登录")}
                TextButton({view.loadUrl(route.table)}){Text("个人课表")}
                if(ready)TextButton({terms=null;which="";busy=true},enabled=!busy){Text(if(terms==null)"读取学期" else "刷新学期")}
                TextButton({restart(!manual)}){Text(if(manual)"自动跳转" else "学校原页")}
                if(problem)TextButton({restart(false)}){Text("重试")}
            }
            val campus=if(j.campus==0)"呈贡" else "迎新"
            val stage=when(step){
                LoginPage.AUTH -> "统一认证"
                LoginPage.TABLE -> "个人课表"
                LoginPage.CALLBACK -> "认证返回"
                LoginPage.LANDING -> "教务首页"
                else -> "教务入口"
            }
            Text("$campus · $stage   $info",Modifier.padding(horizontal=14.dp),fontSize=13.sp)
            if(ready) terms?.let { choices ->
                ImportPanel(choices, busy, { terms=choices.select(it) }) {
                    if(!busy){
                        which=choices.current.id
                        busy=true
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)){
                AndroidView({view},Modifier.fillMaxSize())
                if(loading || busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    } else AndroidView({view},Modifier.size(1.dp))
}

@Composable
private fun ImportPanel(
    choices: ImportTerms,
    busy: Boolean,
    select: (String) -> Unit,
    start: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal=14.dp, vertical=6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Text("导入学期  " + choices.current.label, Modifier.weight(1f),
                style=MaterialTheme.typography.titleSmall)
            if(choices.items.size > 1) {
                Box {
                    TextButton(onClick={expanded=true}, enabled=!busy) { Text("切换学期") }
                    DropdownMenu(expanded=expanded, onDismissRequest={expanded=false}) {
                        choices.items.forEach { item ->
                            DropdownMenuItem(
                                text={Text((if(item.id==choices.current.id) "✓  " else "") + item.label)},
                                onClick={expanded=false;select(item.id)}
                            )
                        }
                    }
                }
            }
        }
        Button(
            onClick=start,
            enabled=!busy,
            modifier=Modifier.fillMaxWidth().padding(top=6.dp).heightIn(min=48.dp)
        ) {
            Text(if(busy) "正在读取课表…" else "一键导入课表",fontSize=16.sp)
        }
    }
}
