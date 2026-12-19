package com.hualala.linyu.laundry

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.hualala.linyu.QrDecoder
import com.hualala.linyu.UnifiedQrResult
import com.hualala.linyu.course.School
import com.hualala.linyu.course.decode
import com.hualala.linyu.course.encode
import com.hualala.linyu.course.services
import org.junit.Assert.*
import org.junit.Test

class LaundryModuleTest {

    private val realMachineQr = "https://q.ujing.com.cn/ucqrc/index.html?cd=760401250107000565"

    private fun qrLuminance(text: String, size: Int = 320): Pair<ByteArray, Int> {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val bytes = ByteArray(size * size) { 255.toByte() }
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (matrix.get(x, y)) bytes[y * size + x] = 0
            }
        }
        return bytes to size
    }

    @Test
    fun `parses real Ujing machine QR and builds Alipay scan URI`() {
        val parsed = UjingQrParser.parse(realMachineQr)
        assertNotNull(parsed)
        assertEquals("760401250107000565", parsed!!.deviceCode)
        assertEquals(realMachineQr, parsed.qrUrl)

        assertEquals(
            "alipays://platformapi/startapp?appId=2021002174638299",
            UjingQrParser.buildUjingHomeUri()
        )
        val alipayUri = UjingQrParser.buildAlipayScanUri(parsed.qrUrl)
        assertEquals(
            "alipays://platformapi/startapp?appId=2021002174638299&page=pages/home/home&query=qrCode%3Dhttps%253A%252F%252Fq.ujing.com.cn%252Fucqrc%252Findex.html%253Fcd%253D760401250107000565",
            alipayUri
        )
    }

    @Test
    fun `parses official Alipay washer program share link and builds direct payment URI`() {
        val renderUrl = "https://render.alipay.com/p/s/i/?scheme=alipays%3A%2F%2Fplatformapi%2Fstartapp%3FappId%3D2021002174638299%26page%3Dwasher%252Fpages%252Fprogram%252Fprogram%253F__appxPageId%253D3%2526type%253D1%2526deviceId%253D49e76700d6ef5ff9f4d647e0a28ac803%26enbsv%3D0.2.2612041135.3"
        val res = AlipayShareLinkParser.parseResolvedScheme("【U净生活】$renderUrl")
        assertTrue(res is AlipayShareResolveResult.Success)
        val parsed = (res as AlipayShareResolveResult.Success).parsed
        assertEquals("49e76700d6ef5ff9f4d647e0a28ac803", parsed.deviceId)
        assertEquals(LaundryDeviceType.WASHER, parsed.deviceType)
        assertEquals("washer/pages/program/program?type=1&deviceId=49e76700d6ef5ff9f4d647e0a28ac803", parsed.directPage)
        assertTrue(parsed.directScheme.contains("enbsv=0.2.2612041135.3"))

        val dev = LaundryDevice(code = parsed.deviceId, qrUrl = "", directPage = parsed.directPage, directScheme = parsed.directScheme)
        assertEquals(parsed.directScheme, UjingQrParser.buildAlipayLaunchUri(dev))

        val legacyDev = LaundryDevice(code = parsed.deviceId, qrUrl = "", directPage = parsed.directPage)
        val fallbackUri = UjingQrParser.buildAlipayLaunchUri(legacyDev)
        assertTrue(fallbackUri.contains("enbsv=0.2.2612041135.3"))
        assertTrue(fallbackUri.contains("chInfo=ch_share__chsub_CopyLink"))
        assertFalse(fallbackUri.contains("appClearTop"))

        val errUrl = "alipays://platformapi/startapp?appId=2021002174638299&page=washer%2Fpages%2FscanError%2FscanError%3Freason%3Dbusy"
        assertTrue(AlipayShareLinkParser.parseResolvedScheme(errUrl) is AlipayShareResolveResult.Failure)
    }

    @Test
    fun `rejects non-Ujing or malformed QR urls`() {
        assertNull(UjingQrParser.parse(null))
        assertNull(UjingQrParser.parse(""))
        assertNull(UjingQrParser.parse("https://example.com/ucqrc/index.html?cd=760401250107000565"))
        assertNull(UjingQrParser.parse("https://q.ujing.com.cn/ucqrc/index.html"))
        assertNull(UjingQrParser.parse("https://q.ujing.com.cn/ucqrc/index.html?cd=123"))
        assertNull(UjingQrParser.parse("KLCXKJ-Water,M,AABBCCDDEEFF"))
    }

    @Test
    fun `unified QR decoder distinguishes shower and laundry codes`() {
        val (laundryPlane, size) = qrLuminance(realMachineQr)
        val laundryRes = QrDecoder.decodeUnifiedCameraFrame(laundryPlane, size, size, size, 0, laundryOnly = false)
        assertTrue(laundryRes is UnifiedQrResult.LaundryQr)
        assertEquals("760401250107000565", (laundryRes as UnifiedQrResult.LaundryQr).parsed.deviceCode)

        val (showerPlane, showerSize) = qrLuminance("KLCXKJ-Water,M,AA:BB:CC:DD:EE:FF")
        val showerRes = QrDecoder.decodeUnifiedCameraFrame(showerPlane, showerSize, showerSize, showerSize, 0, laundryOnly = false)
        assertEquals(UnifiedQrResult.ShowerSn("AABBCCDDEEFF"), showerRes)

        // laundryOnly ignores shower QR codes
        val ignored = QrDecoder.decodeUnifiedCameraFrame(showerPlane, showerSize, showerSize, showerSize, 0, laundryOnly = true)
        assertNull(ignored)
    }

    @Test
    fun `notification parser recognizes Alipay and Ujing laundry events without false positives`() {
        val started = LaundryNoticeParser.parse(
            LaundryNoticeParser.ALIPAY_PACKAGE,
            "U净",
            "您的标准洗已启动，预计35分钟完成"
        )
        assertTrue(started is LaundryNoticeEvent.Started)
        assertEquals(35, (started as LaundryNoticeEvent.Started).durationMinutes)
        assertEquals("标准洗", started.modeHint)

        val remaining = LaundryNoticeParser.parse(
            LaundryNoticeParser.ALIPAY_PACKAGE,
            "U净洗衣提醒",
            "您的洗衣机还剩 5 分钟完成，请准备取衣"
        )
        assertTrue(remaining is LaundryNoticeEvent.Remaining)
        assertEquals(5, (remaining as LaundryNoticeEvent.Remaining).remainingMinutes)

        val finished = LaundryNoticeParser.parse(
            LaundryNoticeParser.UJING_PACKAGE,
            "洗涤完成",
            "衣物已洗完，请及时取衣"
        )
        assertTrue(finished is LaundryNoticeEvent.Finished)

        // Normal Alipay payment or chat message must be ignored
        assertNull(
            LaundryNoticeParser.parse(
                LaundryNoticeParser.ALIPAY_PACKAGE,
                "收款通知",
                "支付宝到账 12.50 元"
            )
        )
        assertNull(
            LaundryNoticeParser.parse(
                "com.tencent.mm",
                "U净",
                "洗衣已完成"
            )
        )
    }

    @Test
    fun `notification sync creates, calibrates, and finishes laundry orders cleanly`() {
        val t0 = 1_700_000_000_000L
        val pending = PendingLaundryLaunch("760401250107000565", "3栋1楼·2号机", realMachineQr, LaundryDeviceType.WASHER, t0)
        val initial = LaundrySnapshot(pendingLaunch = pending, autoSyncEnabled = true)

        val (afterStart, res1) = LaundryRepository.applyEventPure(
            initial,
            LaundryNoticeEvent.Started(35, "标准洗", LaundryDeviceType.WASHER),
            t0 + 20_000L
        )
        assertTrue(res1 is LaundryNoticeApplyResult.Started)
        assertEquals(1, afterStart.activeOrders.size)
        assertNull(afterStart.pendingLaunch)
        assertEquals("3栋1楼·2号机", afterStart.activeOrders.single().deviceName)
        assertEquals(LaundrySource.NOTIFICATION, afterStart.activeOrders.single().source)

        // Remaining notification recalibrates end timestamp
        val (afterRem, res2) = LaundryRepository.applyEventPure(
            afterStart,
            LaundryNoticeEvent.Remaining(4, "标准洗", LaundryDeviceType.WASHER),
            t0 + 30 * 60_000L
        )
        assertTrue(res2 is LaundryNoticeApplyResult.Updated)
        assertEquals(t0 + 34 * 60_000L, afterRem.activeOrders.single().endsAtMs)

        // Finish notification marks done immediately
        val (afterDone, res3) = LaundryRepository.applyEventPure(
            afterRem,
            LaundryNoticeEvent.Finished("标准洗", LaundryDeviceType.WASHER),
            t0 + 33 * 60_000L
        )
        assertTrue(res3 is LaundryNoticeApplyResult.MarkedDone)
        assertTrue(afterDone.activeOrders.single().doneAlerted)
        assertEquals(0L, afterDone.activeOrders.single().remainingMs(t0 + 33 * 60_000L))
    }

    @Test
    fun `next wake scheduling handles pre-alert, finish, yield recovery, and multi-machine`() {
        val now = 1_700_000_000_000L
        val fast = LaundryOrder(
            id = "o1", deviceCode = "1", deviceName = "1号机", qrUrl = "",
            modeName = "快洗", durationMinutes = 20, startedAtMs = now, endsAtMs = now + 20 * 60_000L
        )
        val slow = LaundryOrder(
            id = "o2", deviceCode = "2", deviceName = "2号机", qrUrl = "",
            modeName = "烘干", deviceType = LaundryDeviceType.DRYER,
            durationMinutes = 60, startedAtMs = now, endsAtMs = now + 60 * 60_000L
        )
        val state = LaundrySnapshot(activeOrders = listOf(fast, slow), leadAlertMinutes = 3)

        // OriginOS chronometer mode (no static minute tick): wakes at fast pre-alert (17 min)
        assertEquals(
            now + 17 * 60_000L,
            LaundryIsland.computeNextWakeMs(state, now, yielded = false, needsMinuteTick = false)
        )

        // Yielded to Shower/Card: recovers in 15s
        assertEquals(
            now + 15_000L,
            LaundryIsland.computeNextWakeMs(state, now, yielded = true, needsMinuteTick = false)
        )

        // Static chip device: wakes in 60s
        assertEquals(
            now + 60_000L,
            LaundryIsland.computeNextWakeMs(state, now, yielded = false, needsMinuteTick = true)
        )

        // Empty active list: cancels alarm
        assertNull(LaundryIsland.computeNextWakeMs(LaundrySnapshot(), now, yielded = false, needsMinuteTick = false))
    }

    @Test
    fun `old 4_2 school storage migrates cleanly to include Laundry service`() {
        assertTrue("洗烘" in services)
        val encoded = encode(School())
        // Simulate 4.2 saved JSON without "洗烘" in order
        val legacyJson = encoded.replace("\"洗烘\",", "")
        val migrated = decode(legacyJson)
        assertTrue("洗烘" in migrated.options.order)
    }
}
