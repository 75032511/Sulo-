package com.hualala.linyu.course

import java.net.URI

internal enum class LoginPage { AUTH, CALLBACK, LANDING, TABLE, PORTAL, EXPIRED, BLOCK }

private const val SSO = "/integration/kcas-sso/login"
private const val TABLE = "/integration/for-std/course-table"
private val campuses = listOf("jwctsp.kust.edu.cn", "cityjw.kust.edu.cn")

// Only the selected campus can supply course data. Both schools may use
// the main campus as their return destination after central authentication.
internal class SchoolLogin(campus: Int, private val quiet: Boolean) {
    private val host = campuses[campus]
    val table = "https://$host$TABLE"
    // Start at the protected resource, preserving the target set by the school.
    val entry = table
    val signIn = "https://$host$SSO"
    private var started = false
    private var manual = false
    private var forwarded = false

    fun beginSignIn(): Boolean {
        if (started || quiet || manual) return false
        started = true
        return true
    }

    fun forwardToTable(): Boolean {
        if (forwarded || manual) return false
        forwarded = true
        return true
    }

    fun retry(manual: Boolean = false) {
        this.manual = manual
        started = false
        forwarded = false
    }

    private fun pathOnly(url: String) = url.substringBefore('?').substringBefore('#')

    // Never send cleartext. Keep the school's return URL opaque except for its scheme.
    fun secureReturn(url: String): String? {
        if (quiet || campuses.none { pathOnly(url) == "http://$it$SSO" }) return null
        return "https" + url.substring(4)
    }

    fun page(url: String): LoginPage {
        val u = runCatching { URI(pathOnly(url)) }.getOrNull() ?: return LoginPage.BLOCK
        if (u.scheme != "https" || u.host == null || u.rawUserInfo != null ||
            u.port !in listOf(-1, 443) || u.normalize().rawPath != u.rawPath) return LoginPage.BLOCK
        if (!quiet && u.host == "cas.kmust.edu.cn") return LoginPage.AUTH
        if (u.host != host && (quiet || u.host != campuses.first())) return LoginPage.BLOCK
        val path = u.rawPath.trimEnd('/')
        return when {
            path == SSO -> if (quiet) LoginPage.BLOCK else LoginPage.CALLBACK
            path == "/integration/login" || path.startsWith("/integration/login/") -> if (quiet) LoginPage.EXPIRED else LoginPage.PORTAL
            u.host == host && (path == TABLE || path.startsWith("$TABLE/")) -> LoginPage.TABLE
            path.isEmpty() || path == "/integration" || path.startsWith("/integration/") -> LoginPage.LANDING
            else -> LoginPage.BLOCK
        }
    }

    fun canImport(url: String?) = url != null && page(url) == LoginPage.TABLE
}
