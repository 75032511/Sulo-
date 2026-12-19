package com.hualala.linyu.express

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.fairycrane.handycode.HandyCodeView
import com.fairycrane.handycode.WebAssets
import com.hualala.linyu.ui.theme.AppColors
import java.util.WeakHashMap

/** Keeps one warm HandyCodeView per Activity so re-entering 取件码 is instantaneous. */
internal object ExpressViewPool {
    private val cache = WeakHashMap<Activity, HandyCodeView>()

    fun preload(context: Context) {
        WebAssets.preload(context.assets)
    }

    fun obtain(activity: Activity): HandyCodeView {
        val view = cache.getOrPut(activity) { HandyCodeView(activity) }
        (view.parent as? ViewGroup)?.removeView(view)
        return view
    }

    fun destroy(activity: Activity) {
        val view = cache.remove(activity) ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        view.onHostDestroy()
    }
}

@Composable
internal fun ExpressScreen(
    activity: Activity,
    onFullscreenChange: (Boolean) -> Unit,
    onBackToHub: () -> Unit
) {
    val isDark = AppColors.isDark
    val view = remember(activity) {
        ExpressViewPool.obtain(activity).apply {
            setDarkMode(isDark)
        }
    }

    LaunchedEffect(isDark, view) {
        view.setDarkMode(isDark)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, view) {
        view.setOnFullscreenChangeListener { onFullscreenChange(it) }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.onHostResume()
                Lifecycle.Event.ON_PAUSE -> view.onHostPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            view.onHostResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            view.setOnFullscreenChangeListener(null)
            view.onHostPause()
            onFullscreenChange(false)
        }
    }

    BackHandler(enabled = true) {
        if (!view.handleBackPress()) {
            onBackToHub()
        }
    }

    AndroidView(
        factory = {
            (view.parent as? ViewGroup)?.removeView(view)
            view
        },
        modifier = Modifier.fillMaxSize()
    )
}
