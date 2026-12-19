package com.nebula.suli;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/** Keep the existing payment actions and balances. Only the choice rows are handled here. */
public final class DryerPayUi {
    private static final Map<String, Integer> ID_CACHE = new HashMap<>();

    private DryerPayUi() {}

    static int id(View v, String key) {
        Integer cached = ID_CACHE.get(key);
        if (cached != null) return cached;
        Context c = v.getContext();
        int resolved = c.getResources().getIdentifier(key, "id", c.getPackageName());
        if (resolved != 0) ID_CACHE.put(key, resolved);
        return resolved;
    }

    public static final class Amount extends TextView {
        public Amount(Context c, AttributeSet attrs) { super(c, attrs); }
        @Override public void setText(CharSequence value, BufferType type) {
            // The legacy amount includes an orange TextAppearanceSpan. Preserve every digit.
            super.setText(value == null ? "" : value.toString(), type);
            setTextColor(0xff0b5be4);
        }
    }

    /** Synchronously settle the supported payment choice before passing the user's tap through. */
    public static final class Confirm extends android.widget.Button {
        public Confirm(Context c, AttributeSet attrs) { super(c, attrs); }
        @Override public boolean performClick() {
            if (!(getParent() instanceof View)) return false;
            View choice = ((View) getParent()).findViewById(id(this, "ali_pay_layout"));
            if (!(choice instanceof Alipay)) return false;
            Alipay alipay = (Alipay) choice;
            if (alipay.pending && !alipay.ensureSelection()) return false;
            return super.performClick();
        }
    }

    public static final class Wallet extends LinearLayout {
        public Wallet(Context c, AttributeSet attrs) { super(c, attrs); }
        @Override public boolean performClick() {
            boolean handled = super.performClick();
            if (handled && getParent() instanceof View) {
                View other = ((View) getParent()).findViewById(id(this, "ali_pay_layout"));
                if (other instanceof Alipay) ((Alipay) other).markManualChoice(true);
            }
            return handled;
        }
    }

    public static final class Alipay extends RelativeLayout implements ViewTreeObserver.OnPreDrawListener, TextWatcher {
        private TextView balance;
        private boolean manualWallet;
        private boolean pending;
        private boolean watchingDraw;

        public Alipay(Context c, AttributeSet attrs) { super(c, attrs); }

        void markManualChoice(boolean walletSelected) {
            manualWallet = walletSelected;
            pending = false;
            stopWatchingDraw();
        }

        private void watchDraw() {
            if (watchingDraw) return;
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(this);
                watchingDraw = true;
            }
        }

        private void stopWatchingDraw() {
            if (!watchingDraw) return;
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) vto.removeOnPreDrawListener(this);
            watchingDraw = false;
        }

        boolean ensureSelection() {
            if (!pending) {
                stopWatchingDraw();
                return true;
            }
            if (!hasOnClickListeners() || !isShown() || !(getParent() instanceof View)) return false;
            // The old menu resets its selection after the asynchronous wallet balance response.
            // Replay only the original method-selection listener, never the checkout button.
            if (manualWallet) {
                View row = ((View) getParent()).findViewById(id(this, "account_pay_layout"));
                if (row instanceof Wallet && row.isEnabled() && row.isShown() && row.callOnClick()) {
                    pending = false;
                    stopWatchingDraw();
                    return true;
                }
                manualWallet = false;
            }
            if (isEnabled() && callOnClick()) {
                pending = false;
                stopWatchingDraw();
                return true;
            }
            return false;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!(getParent() instanceof View)) return;
            View parent = (View) getParent();
            manualWallet = false;
            View unsupported = parent.findViewById(id(this, "wechat_pay_layout"));
            if (unsupported != null) {
                unsupported.setVisibility(GONE);
                unsupported.setEnabled(false);
                unsupported.setClickable(false);
                unsupported.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            balance = parent.findViewById(id(this, "account_money"));
            if (balance != null) balance.addTextChangedListener(this);
            pending = true;
            watchDraw();
        }

        @Override public boolean performClick() {
            boolean handled = super.performClick();
            if (handled) markManualChoice(false);
            else manualWallet = false;
            return handled;
        }

        @Override public boolean onPreDraw() {
            ensureSelection();
            return true;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override public void afterTextChanged(Editable value) {
            pending = true;
            watchDraw();
            invalidate();
        }

        @Override protected void onDetachedFromWindow() {
            if (balance != null) balance.removeTextChangedListener(this);
            balance = null;
            stopWatchingDraw();
            super.onDetachedFromWindow();
        }
    }
}
