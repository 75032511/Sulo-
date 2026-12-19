package com.hualala.linyu.course

import org.junit.Test
import org.junit.Assert.*

class SchoolLoginTest {
    private val main = "https://jwctsp.kust.edu.cn/integration"
    private val city = "https://cityjw.kust.edu.cn/integration"
    private val cas = "https://cas.kmust.edu.cn/lyuapServer/login"
    @Test fun usesOfficialStudentLogin() {
        assertEquals("$main/kcas-sso/login", SchoolLogin(0,false).signIn)
        assertEquals("$city/kcas-sso/login", SchoolLogin(1,false).signIn)
    }
    @Test fun quietSyncNeverOpensSignIn() {
        val route=SchoolLogin(1,true)
        assertEquals("$city/for-std/course-table",route.entry)
        assertEquals(LoginPage.BLOCK,route.page(cas))
        assertEquals(LoginPage.EXPIRED,route.page("$city/login?refer=abc"))
        assertEquals(LoginPage.BLOCK,route.page("$city/kcas-sso/login"))
    }
    @Test fun schoolLandingReturnsToSelectedCampusOnly() {
        val route=SchoolLogin(1,false)
        assertEquals(LoginPage.AUTH,route.page(cas))
        assertEquals(LoginPage.CALLBACK,route.page("$main/kcas-sso/login"))
        assertEquals(LoginPage.LANDING,route.page("$main/home"))
        assertEquals("$city/for-std/course-table",route.table)
        assertFalse(route.canImport("$main/for-std/course-table"))
        assertTrue(route.canImport(route.table+"?term=2"))
        assertFalse(route.canImport(cas))
        assertFalse(route.canImport("$city/login?refer=/integration/for-std/course-table"))
    }
    @Test fun upgradeOnlyTheSchoolCallback() {
        val route=SchoolLogin(1,false)
        assertEquals("$main/kcas-sso/login?example=1%2F2",route.secureReturn("http://jwctsp.kust.edu.cn/integration/kcas-sso/login?example=1%2F2"))
        assertNull(route.secureReturn("http://jwctsp.kust.edu.cn/integration/login"))
        assertNull(route.secureReturn("http://jwctsp.kust.edu.cn.example.org/integration/kcas-sso/login"))
        assertNull(route.secureReturn("http://jwctsp.kust.edu.cn@unrelated.test/integration/kcas-sso/login"))
        assertNull(SchoolLogin(0,true).secureReturn("http://jwctsp.kust.edu.cn/integration/kcas-sso/login"))
    }
    @Test fun startsWithTheOriginalTargetAndAllowsTheIntermediatePortal(){
        val route=SchoolLogin(0,false)
        assertEquals("$main/for-std/course-table",route.entry)
        assertEquals(LoginPage.PORTAL,route.page("$main/login?refer=/integration/for-std/course-table"))
        assertEquals(LoginPage.PORTAL,route.page("$main/login/"))
        assertTrue(route.beginSignIn())
        assertFalse(route.beginSignIn())
        assertFalse(route.canImport("$main/login"))
    }
    @Test fun manualModeLeavesSchoolNavigationAlone(){
        val route=SchoolLogin(0,false)
        route.retry(manual=true)
        assertFalse(route.beginSignIn())
        assertFalse(route.forwardToTable())
        assertTrue(route.canImport(route.table))
        route.retry()
        assertTrue(route.beginSignIn())
        assertTrue(route.forwardToTable())
    }
    @Test fun silentSyncDoesNotFollowTheLoginForm(){
        val route=SchoolLogin(0,true)
        assertFalse(route.beginSignIn())
        assertEquals(LoginPage.EXPIRED,route.page("$main/login?refer=/integration/for-std/course-table"))
    }
    @Test fun sharedCallbackCannotSelectAnotherSchool(){
        val route=SchoolLogin(1,false)
        assertEquals("$city/for-std/course-table",route.entry)
        assertEquals(LoginPage.PORTAL,route.page("$city/login"))
        assertEquals(LoginPage.CALLBACK,route.page("$main/kcas-sso/login?example=1"))
        assertFalse(route.canImport("$main/for-std/course-table"))
    }
    @Test fun noRedirectLoops(){
        val route=SchoolLogin(0,false)
        assertTrue(route.forwardToTable())
        assertFalse(route.forwardToTable())
        route.retry()
        assertTrue(route.forwardToTable())
    }
    @Test fun chenggongRedirectSequence(){
        val route=SchoolLogin(0,false)
        val origin="$main/login?refer=%2Fintegration%2Ffor-std%2Fcourse-table"
        assertEquals(LoginPage.PORTAL,route.page(origin))
        assertTrue(route.beginSignIn())
        assertEquals(LoginPage.CALLBACK,route.page(route.signIn))
        assertEquals(LoginPage.AUTH,route.page("https://cas.kmust.edu.cn/lyuapServer/"))
        assertEquals(LoginPage.AUTH,route.page(cas))
        val returned=route.secureReturn("http://jwctsp.kust.edu.cn/integration/kcas-sso/login?example=1")!!
        assertFalse(route.canImport(returned))
        assertEquals(LoginPage.CALLBACK,route.page(returned))
        assertEquals(LoginPage.LANDING,route.page("$main/home"))
        assertTrue(route.forwardToTable())
        assertTrue(route.canImport(route.table))
        assertEquals(LoginPage.PORTAL,route.page(origin))
        assertFalse(route.beginSignIn())
        assertFalse(route.forwardToTable())
    }

    @Test fun blockedDestinations(){
        val route=SchoolLogin(0,false)
        for(link in listOf("http://cas.kmust.edu.cn/lyuapServer/","https://jwctsp.kust.edu.cn.other.test/integration/home",
            "https://cas.kmust.edu.cn:8080/","file:///tmp/","https://example.test","https://unknown@jwctsp.kust.edu.cn/integration/home"))
            assertEquals(LoginPage.BLOCK, route.page(link))
    }
}