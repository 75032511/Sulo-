package com.hualala.linyu.card

import org.junit.Assert.*
import org.junit.Test

class LoginCaretTest {
    @Test fun loginPageOnly() {
        assertTrue(schoolLoginForm("https://cas.kmust.edu.cn/lyuapServer/login?service=example"))
        assertTrue(schoolLoginForm("https://cas.kmust.edu.cn:443/lyuapServer/login/"))
        for (url in listOf(LOGIN,ROOT,"","http://cas.kmust.edu.cn/lyuapServer/login",
                "https://cas.kmust.edu.cn/lyuapServer/logout","https://cas.kmust.edu.cn/lyuapServer/login/other",
                "https://cas.kmust.edu.cn.evil.example/lyuapServer/login","https://cas.kmust.edu.cn:8443/lyuapServer/login",
                "https://example.org@cas.kmust.edu.cn/lyuapServer/login")) assertFalse(schoolLoginForm(url))
    }
    @Test fun coversTheThreeSchoolInputs() {
        for (id in listOf("userName","password","captcha")) {
            assertTrue(LOGIN_CARET.contains("el.id === '$id'"))
        }
    }
    @Test fun caretOnly() {
        listOf(".value",".data","fetch(","XMLHttpRequest","console.","localStorage","sessionStorage",
            "document.cookie","postMessage","submit(",".click(").forEach { assertFalse(LOGIN_CARET.contains(it)) }
        assertTrue(LOGIN_CARET.contains("setSelectionRange"))
    }
    @Test fun handlesCompositionAndAsyncRepair() {
        listOf("compositionstart","compositionend","insertCompositionText","insertFromComposition",
            "deleteContentBackward","requestAnimationFrame").forEach { assertTrue(LOGIN_CARET.contains(it)) }
        assertFalse(LOGIN_CARET.contains("setTimeout(clear"))
    }
}
