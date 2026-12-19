package com.hualala.linyu.card

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDateTime

class CampusTest {
    private fun payload(body: String) = Decode.data(200,"""{"code":200,"data":$body}""")
    private val testCode = "00001020304050607080"
    private val start = LocalDateTime.parse("2026-12-12T10:00:00").atZone(zone).toInstant().toEpochMilli()
    private val old = Record("2026-12-12 09:30:00","A","4",1200,true)
    private val now = Record("2026-12-12 10:00:03","B","4",600,true)
    private fun match(row: Record) = confirmed(listOf(old),listOf(row,old),start,start+5000)
    @Test fun onlySchoolHttps() {
        assertTrue(loginHost(LOGIN))
        assertTrue(loginHost("https://cas.kmust.edu.cn/lyuapServer/login"))
        assertFalse(loginHost("https://other.kmust.edu.cn/login"))
        for (bad in listOf("http://$HOST","https://$HOST.evil.test","https://$HOST@evil.test",
            "https://evil.test@$HOST","https://$HOST:444","file:///login","javascript:alert(1)")) {
            assertFalse(loginHost(bad))
        }
    }
    @Test fun loginQueryAndFragment() {
        assertEquals("example-value",callback("$ROOT/plat-pc/?name=loginTransit&synjones-auth=example-value"))
        assertEquals("example-value",callback("$ROOT/plat-pc/#/login?synjones-auth=example-value"))
        assertNull(callback("$ROOT/other?synjones-auth=example-value"))
        assertNull(callback("https://other.kust.edu.cn/plat-pc/?synjones-auth=example-value"))
        assertNull(callback("$ROOT/plat-pc/?synjones-auth=example-value%0a"))
        assertNull(callback("$ROOT/plat-pc/?synjones-auth=sample-value&synjones-auth=other-value"))
    }
    @Test(expected=Expired::class) fun httpExpired() { Decode.data(401,"") }
    @Test fun rateLimitIsNotReportedAsALogout() {
        val e = runCatching { Decode.data(429,"") }.exceptionOrNull()
        assertTrue(e is CardProblem && e.hint.contains("频繁"))
    }
    @Test(expected=Expired::class) fun serviceExpired() { Decode.data(200,"""{"code":"401"}""") }
    @Test(expected=CardProblem::class) fun noCard() { Decode.card(payload("""{"card":[]}""")) }
    @Test fun cardPriority() {
        val c = Decode.card(payload("""{"card":[{"account":"001","elec_accamt":0,"db_balance":500,"barflag":"1","lostflag":"0"}]}"""))
        assertEquals("001",c.account)
        assertEquals("正常",c.state)
        assertEquals(0L,c.balance)
        assertEquals("¥0.05",money(5))
    }
    @Test fun freezeAndFallback() {
        val c = Decode.card(payload("""{"card":[{"account":123,"db_balance":"3020","freezeflag":1}]}"""))
        assertEquals(3020L,c.balance)
        assertEquals("已冻结",c.state)
    }
    @Test fun issuerDecidesQrAvailability() {
        assertEquals("正常",Decode.card(payload("""{"card":[{"account":"1","barflag":0}]}""")).state)
        assertEquals("已挂失",Decode.card(payload("""{"card":[{"account":"1","barflag":0,"lostflag":1}]}""")).state)
    }
    @Test(expected=CardProblem::class) fun cannotRequestLost() {
        CampusApi("test").code(CampusCard("1",0,"已挂失","")) {0}
    }
    @Test fun expiryUsesMonotonicTime() {
        val c = Decode.code(payload("""{"retcode":0,"barcode":["$testCode","another-code"],"expires":"48"}"""),12000)
        assertEquals(testCode,c.value)
        assertEquals(48,c.left(12000))
        assertEquals(1,c.left(59999))
        assertEquals(0,c.left(60000))
        assertEquals(0,c.left(90000))
    }
    @Test(expected=CardProblem::class) fun expiredCode() {
        Decode.code(payload("""{"retcode":0,"barcode":["$testCode"],"expires":0}"""),0)
    }
    @Test(expected=CardProblem::class) fun refusedCode() {
        Decode.code(payload("""{"retcode":"1","barcode":["$testCode"]}"""),0)
    }
    @Test fun qrRoundTrip() {
        val bits = matrix(testCode)
        val colors = IntArray(bits.width*bits.height) { if(bits[it%bits.width,it/bits.width]) -16777216 else -1 }
        val source = RGBLuminanceSource(bits.width,bits.height,colors)
        assertEquals(testCode,QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
    }
    @Test fun transactionTypeAndCents() {
        val rows = Decode.records(payload("""{"records":[{"typeId":4,"tranamt":"1200","resume":"餐厅"},{"typeId":"2","tranamt":5000}]}"""))
        assertTrue(rows.first().expense)
        assertEquals("¥12.00",money(rows.first().cents))
        assertFalse(rows[1].expense)
        assertEquals(5005,Decode.total(payload("""{"day1":5000,"day2":"5"}""")))
    }
    @Test fun newPayment() { assertEquals(now,match(now)) }
    @Test fun noDuplicate() { assertNull(match(old)) }
    @Test fun noUnrelatedPayment() {
        assertNull(match(now.copy(type="3",expense=false)))
        assertNull(match(now.copy(cents=0)))
    }
    @Test fun noLateOrFuture() {
        assertNull(match(now.copy(time="2026-12-12 09:59:30")))
        assertNull(match(now.copy(time="2026-12-12 10:01:00")))
        assertNull(match(now.copy(time="invalid")))
    }
    @Test fun acceptsFirstAndMultiNewTransactions() {
        assertEquals(now, confirmed(emptyList(),listOf(now),start,start+5000))
        assertEquals(now, confirmed(listOf(old),listOf(now),start,start+5000))
        assertEquals(now, confirmed(listOf(old),listOf(now,now.copy(cents=100),old),start,start+5000))
    }
}
