package com.hualala.linyu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapFactory
import com.hualala.linyu.R

/** Share the atlas across cards and tab changes instead of decoding it inside each tile. */
private var cachedArt:ImageBitmap?=null
private var cachedExtraArt:ImageBitmap?=null
private var cachedExpressArt:ImageBitmap?=null
@Composable internal fun campusAtlas():ImageBitmap {
    val resources=LocalContext.current.resources
    return remember(resources) {
        cachedArt ?: BitmapFactory.decodeResource(resources,R.drawable.zz_wishdrift_campus)
            .asImageBitmap().also { cachedArt=it; it.prepareToDraw() }
    }
}
@Composable internal fun extraServiceAtlas():ImageBitmap? {
    val assets=LocalContext.current.assets
    return remember(assets) {
        cachedExtraArt ?: runCatching {
            assets.open("solu-service-extra.webp").use(BitmapFactory::decodeStream)
                ?.asImageBitmap()?.also { cachedExtraArt=it; it.prepareToDraw() }
        }.getOrNull()
    }
}
@Composable internal fun expressServiceArt():ImageBitmap? {
    val assets=LocalContext.current.assets
    return remember(assets) {
        cachedExpressArt ?: runCatching {
            assets.open("solu-service-express.png").use(BitmapFactory::decodeStream)
                ?.asImageBitmap()?.also { cachedExpressArt=it; it.prepareToDraw() }
        }.getOrNull()
    }
}
