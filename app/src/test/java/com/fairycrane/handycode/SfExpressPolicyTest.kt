package com.fairycrane.handycode

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SfExpressPolicyTest {

    @Test
    fun logoutSitesForSfPreservesExistingPages() {
        assertArrayEquals(
            arrayOf("taobao.com", "tmall.com", "alipay.com", "cainiao.com", "alibaba.com"),
            LogoutSites.forPage(1)
        )
        assertArrayEquals(arrayOf("pinduoduo.net"), LogoutSites.forPage(2))
        assertArrayEquals(arrayOf("jd.com"), LogoutSites.forPage(3))
        assertArrayEquals(arrayOf("sf-express.com"), LogoutSites.forPage(4))
    }

    @Test
    fun sfUrlPolicyAcceptsOfficialAndRejectsSpoofedOrUnsafeUrls() {
        val officialEntry = "https://mcs-mimp-web.sf-express.com/origin/a/mimp-member-right/campusZoneId"
        assertEquals(officialEntry, SfPage.ENTRY)

        assertTrue(SfPage.isSfAllowed(officialEntry))
        assertTrue(SfPage.isSfAllowed("https://mcs-mimp-web.sf-express.com/login?path=%2Forigin%2Fa%2Fmimp-member-right%2FcampusZoneId"))
        assertTrue(SfPage.isSfAllowed("https://sf-express.com/"))

        assertTrue(SfPage.isSfIdentityUrl(officialEntry))
        assertTrue(SfPage.isSfIdentityUrl("https://mcs-mimp-web.sf-express.com/origin/a/mimp-member-right/campusZoneId/"))
        assertFalse(SfPage.isSfIdentityUrl("https://mcs-mimp-web.sf-express.com/login"))

        assertTrue(SfPage.isSfLoginUrl("https://mcs-mimp-web.sf-express.com/login?path=1"))
        assertFalse(SfPage.isSfLoginUrl(officialEntry))

        assertFalse(SfPage.isSfAllowed("http://mcs-mimp-web.sf-express.com/origin/a/mimp-member-right/campusZoneId"))
        assertFalse(SfPage.isSfAllowed("weixin://dl/business/?t=123"))
        assertFalse(SfPage.isSfAllowed("sfexpress://open"))
        assertFalse(SfPage.isSfAllowed("https://evil.com/campusZoneId"))
        assertFalse(SfPage.isSfAllowed("https://sf-express.com.evil.com/origin/a/mimp-member-right/campusZoneId"))
        assertFalse(SfPage.isSfAllowed("https://user@mcs-mimp-web.sf-express.com/login"))
    }

    @Test
    fun handyCodeConstantsAndScanVisibilityIncludeSf() {
        assertEquals("sf", HandyCodeView.PLATFORM_SF)
        assertTrue(ScanCodeVisibility.SCRIPT.contains("hc-sf-identity"))
        assertTrue(ScanCodeVisibility.SCRIPT.contains(".hc-sf-barcode"))
    }

    @Test
    fun sfSwipeBlockingProtectsLoginAndSliderVerification() {
        val identityUrl = SfPage.ENTRY
        val loginUrl = "https://mcs-mimp-web.sf-express.com/login?path=%2Forigin%2Fa%2Fmimp-member-right%2FcampusZoneId"

        assertTrue(SfPage.shouldBlockSwipe(false, false, false, identityUrl))
        assertTrue(SfPage.shouldBlockSwipe(true, true, false, identityUrl))
        assertTrue(SfPage.shouldBlockSwipe(true, false, true, identityUrl))
        assertTrue(SfPage.shouldBlockSwipe(true, false, false, loginUrl))
        assertFalse(SfPage.shouldBlockSwipe(true, false, false, identityUrl))
    }
}
