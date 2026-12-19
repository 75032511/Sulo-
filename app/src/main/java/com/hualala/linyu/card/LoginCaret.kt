package com.hualala.linyu.card

import java.net.URI

internal fun schoolLoginForm(url: String): Boolean {
    if (!loginHost(url)) return false
    val uri = URI(url)
    return uri.host == "cas.kmust.edu.cn" && uri.rawPath.trimEnd('/') == "/lyuapServer/login"
}

// Some WebView/IME combinations restore a stale caret after a keystroke.
// Keep only caret offsets. Never access field contents, key text or the form submission.
internal const val LOGIN_CARET = """
(() => {
    if (location.origin !== 'https://cas.kmust.edu.cn' ||
        !['/lyuapServer/login','/lyuapServer/login/'].includes(location.pathname) ||
        window.__suliCaretInstalled) return;
    window.__suliCaretInstalled = true;
    // Keep the same form origin with and without the keyboard. A zero translation
    // preserves the school's positioning context for the form background.
    const style = document.createElement('style');
    style.textContent = `
        [class*="index-mobileContent-"] {
            overflow-anchor: none !important;
            scroll-behavior: auto !important;
        }
        html.suli-keyboard [class*="index-mobileContent-"]::after {
            display: block;
            content: "";
            height: 55vh;
        }
        [class*="index-mobileContent-"] > [class*="index-mobileForm-"] {
            transform: translateY(0) !important;
            margin-top: 0 !important;
            padding-top: 16px !important;
        }
    `;
    (document.head || document.documentElement).appendChild(style);
    const field = el => el instanceof HTMLInputElement &&
        (((el.id === 'userName' || el.id === 'captcha') && el.type === 'text') ||
         (el.id === 'password' && (el.type === 'password' || el.type === 'text')));
    // Don't allow automatic focus scrolling to push the selected control off the
    // top of the form. A real swipe always takes priority.
    let anchor = null;
    function release() { anchor = null; }
    function align() {
        if (!anchor || performance.now() > anchor.until ||
            document.activeElement !== anchor.el) return release();
        const { el, pane, top } = anchor;
        if (pane.scrollTop > top && el.getBoundingClientRect().top <
                pane.getBoundingClientRect().top + el.offsetHeight) pane.scrollTop = top;
    }
    function pin(el) {
        if (!field(el)) return release();
        const pane = el.closest('[class*="index-mobileContent-"]');
        if (!pane) return;
        anchor = { el, pane, top: Math.max(0, Math.min(pane.scrollTop,
            pane.scrollTop + el.getBoundingClientRect().top - pane.getBoundingClientRect().top - 8)),
            until: performance.now() + 1200 };
        requestAnimationFrame(align);
    }
    document.addEventListener('focusin', e => pin(e.target), true);
    document.addEventListener('scroll', align, true);
    for (const event of ['touchmove','wheel','focusout']) {
        document.addEventListener(event, release, { capture:true, passive:true });
    }
    // A typing run ends on editing or navigation intent, not after a fixed typing speed.
    // Never force the caret to the end: typing in the middle advances from that point.
    let current = null, offset = 0, before = null, del = null,
        composing = false, compStart = 0, compEnd = 0, rafId = 0, timerId = 0;
    function cancelScheduled() {
        if (rafId) { cancelAnimationFrame(rafId); rafId = 0; }
        if (timerId) { clearTimeout(timerId); timerId = 0; }
    }
    function clear() {
        cancelScheduled();
        current = before = del = null;
        offset = 0;
        composing = false;
        compStart = compEnd = 0;
    }
    function repair() {
        const el = current;
        if (!el || composing) return;
        if (el !== document.activeElement || !field(el) ||
            el.selectionStart !== el.selectionEnd || el.selectionEnd > offset) return clear();
        if (el.selectionEnd === offset) return;
        el.setSelectionRange(offset, offset);
        // The browser may clamp the offset. Do not fight a field length limit.
        if (el.selectionEnd !== offset) clear();
    }
    function scheduleRepair() {
        queueMicrotask(repair);
        if (!rafId) rafId = requestAnimationFrame(() => { rafId = 0; repair(); });
        if (!timerId) timerId = setTimeout(() => { timerId = 0; repair(); }, 0);
    }
    for (const type of ['pointerdown','touchstart','focusout','paste','cut','drop',
                        'contextmenu','visibilitychange','reset']) {
        document.addEventListener(type, clear, true);
    }
    window.addEventListener('blur', clear);
    window.addEventListener('pagehide', clear);
    const navKeys = ['ArrowLeft','ArrowRight','ArrowUp','ArrowDown','Home','End',
                     'Backspace','Delete','Tab','PageUp','PageDown','Escape'];
    document.addEventListener('keydown', e => {
        if (e.ctrlKey || e.metaKey || e.altKey ||
            navKeys.includes(e.code) || navKeys.includes(e.key)) clear();
    }, true);
    document.addEventListener('compositionstart', e => {
        const el = e.target;
        if (!field(el)) return clear();
        repair();
        const start = el.selectionStart;
        clear();
        composing = true;
        current = el;
        compStart = start;
        compEnd = start;
    }, true);
    document.addEventListener('compositionend', e => {
        const el = e.target;
        if (!composing || current !== el || !field(el)) return clear();
        composing = false;
        if (el.selectionStart !== el.selectionEnd) return clear();
        offset = el.selectionEnd > compStart ? el.selectionEnd : Math.max(compEnd, compStart + 1);
        scheduleRepair();
    }, true);
    document.addEventListener('beforeinput', e => {
        const el = e.target;
        if (!field(el)) return clear();
        if (e.isComposing || e.inputType === 'insertCompositionText') {
            if (!composing || current !== el) {
                repair();
                const start = el.selectionStart;
                clear();
                composing = true;
                current = el;
                compStart = start;
                compEnd = start;
            }
            return;
        }
        if (e.inputType === 'deleteContentBackward') {
            clear();
            del = { el, target: el.selectionStart === el.selectionEnd ? Math.max(0, el.selectionStart - 1) : el.selectionStart };
            return;
        }
        if (e.inputType === 'insertText' || e.inputType === 'insertFromComposition' || !e.inputType) {
            repair();
            clear();
            before = { el, start: el.selectionStart };
        } else clear();
    }, true);
    document.addEventListener('input', e => {
        const el = e.target;
        if (!field(el) || el.selectionStart !== el.selectionEnd) return clear();
        if (e.isComposing || e.inputType === 'insertCompositionText') {
            if (composing && current === el && el.selectionEnd > compEnd) compEnd = el.selectionEnd;
            return;
        }
        if (e.inputType === 'deleteContentBackward') {
            const target = del && del.el === el ? del.target : null;
            clear();
            current = el;
            offset = el.selectionEnd === 0 && target !== null && target > 0 ? target : el.selectionEnd;
            scheduleRepair();
            return;
        }
        if (e.inputType && e.inputType !== 'insertText' && e.inputType !== 'insertFromComposition') return clear();
        const prev = current === el ? offset : null;
        const start = before && before.el === el ? before.start : null;
        clear();
        current = el;
        offset = el.selectionEnd;
        // Usually the input event already carries the correct post-insert position,
        // including multi-character inserts. Handle an earlier synchronous rewind too.
        if (start !== null && offset <= start) {
            offset = start + 1;
        } else if (start === null && prev !== null && offset < prev) {
            offset = prev;
        }
        scheduleRepair();
    }, true);
    document.addEventListener('selectionchange', repair, true);
})();
"""

internal fun loginKeyboardScript(open: Boolean) =
    "if (window.__suliCaretInstalled) document.documentElement.classList.toggle('suli-keyboard', $open);"
