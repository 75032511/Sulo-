package com.hualala.linyu.laundry

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast

enum class LaundryLaunchOutcome {
    ALIPAY_OPENED,
    UJING_APP_OPENED,
    FALLBACK_CLIPBOARD
}

object LaundryLauncher {
    const val ALIPAY_PKG = LaundryNoticeParser.ALIPAY_PACKAGE
    const val UJING_PKG = LaundryNoticeParser.UJING_PACKAGE

    fun isPackageInstalled(ctx: Context, pkg: String): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    }.getOrDefault(false)

    fun openUjingHome(ctx: Context): LaundryLaunchOutcome {
        LaundryRepository.markQuickLaunch(ctx)
        val alipayUri = Uri.parse(UjingQrParser.buildUjingHomeUri())
        val alipayIntent = Intent(Intent.ACTION_VIEW, alipayUri).apply {
            setPackage(ALIPAY_PKG)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedAlipay = runCatching {
            ctx.startActivity(alipayIntent)
            true
        }.getOrElse {
            runCatching {
                val generic = Intent(Intent.ACTION_VIEW, alipayUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (generic.resolveActivity(ctx.packageManager) != null) {
                    ctx.startActivity(generic)
                    true
                } else false
            }.getOrDefault(false)
        }
        if (openedAlipay) return LaundryLaunchOutcome.ALIPAY_OPENED

        val ujingIntent = runCatching {
            ctx.packageManager.getLaunchIntentForPackage(UJING_PKG)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }.getOrNull()
        if (ujingIntent != null && runCatching { ctx.startActivity(ujingIntent); true }.getOrDefault(false)) {
            Toast.makeText(ctx, "未检测到支付宝，已为你打开 U净 App", Toast.LENGTH_SHORT).show()
            return LaundryLaunchOutcome.UJING_APP_OPENED
        }

        Toast.makeText(ctx, "未检测到支付宝或 U净 App", Toast.LENGTH_SHORT).show()
        return LaundryLaunchOutcome.FALLBACK_CLIPBOARD
    }

    fun launch(ctx: Context, device: LaundryDevice): LaundryLaunchOutcome {
        LaundryRepository.markPendingLaunch(ctx, device)

        // 1. Primary path: Direct program/payment page when bound, else official U净 mini-program scan URI.
        val alipayUri = Uri.parse(UjingQrParser.buildAlipayLaunchUri(device))
        val alipayIntent = Intent(Intent.ACTION_VIEW, alipayUri).apply {
            setPackage(ALIPAY_PKG)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedAlipay = runCatching {
            ctx.startActivity(alipayIntent)
            true
        }.getOrElse {
            // Retry without explicit package in case OEM restrictions block setPackage but resolve scheme.
            runCatching {
                val generic = Intent(Intent.ACTION_VIEW, alipayUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (generic.resolveActivity(ctx.packageManager) != null) {
                    ctx.startActivity(generic)
                    true
                } else false
            }.getOrDefault(false)
        }
        if (openedAlipay) {
            return LaundryLaunchOutcome.ALIPAY_OPENED
        }

        // 2. Fallback: launch U净 app if installed + copy QR URL to clipboard
        copyToClipboard(ctx, device.qrUrl.ifBlank { device.directPage.orEmpty() })
        val ujingIntent = runCatching {
            ctx.packageManager.getLaunchIntentForPackage(UJING_PKG)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }.getOrNull()
        if (ujingIntent != null && runCatching { ctx.startActivity(ujingIntent); true }.getOrDefault(false)) {
            Toast.makeText(ctx, "未检测到支付宝，已打开 U净并复制设备链接", Toast.LENGTH_LONG).show()
            return LaundryLaunchOutcome.UJING_APP_OPENED
        }

        // 3. Final fallback: open link or notify user
        Toast.makeText(ctx, "未检测到支付宝或 U净，已复制设备链接", Toast.LENGTH_LONG).show()
        return LaundryLaunchOutcome.FALLBACK_CLIPBOARD
    }

    private fun copyToClipboard(ctx: Context, text: String) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("U净洗烘设备", text))
        }
    }
}
