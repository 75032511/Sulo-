package com.nebula.suli;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class EntryActivity extends Activity {
    static final String SHOWER = "com.hualala.linyu.MainActivity";
    static final String DRYER_ENTRY = "com.nebula.ui.activity.SplashActivity";
    static final String DRYER_HOME = "com.nebula.ui.activity.Main2Activity";
    private static final String CHOOSING = "suli.entry.choosing";
    // Deliberately process-local: a fresh launch should try the full home again.
    private static boolean dryerOnly;
    private boolean failedDuringInstantiation;
    private boolean choosing;

    static EntryActivity afterModuleFailure() {
        EntryActivity activity = new EntryActivity();
        activity.failedDuringInstantiation = true;
        return activity;
    }

    static boolean isDryerOnly() {
        return dryerOnly;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (failedDuringInstantiation || (state != null && state.getBoolean(CHOOSING))) {
            showModuleUnavailable();
        } else {
            openHome();
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(CHOOSING, choosing);
    }

    private void openHome() {
        dryerOnly = false;
        try {
            // MainActivity is singleTop. A recovery page instantiated under that
            // identity must leave its slot before another attempt at MainActivity.
            if (failedDuringInstantiation) {
                startActivity(new Intent(this, EntryActivity.class));
                finish();
                return;
            }
            ModuleProvider.showerLoader().loadClass(SHOWER);
            startActivity(new Intent().setClassName(getPackageName(), SHOWER));
            finish();
        } catch (ClassNotFoundException | LinkageError | RuntimeException failure) {
            Log.w("SuliModules", "Could not open shower home", failure);
            showModuleUnavailable();
        }
    }

    private void openDryer() {
        dryerOnly = true;
        try {
            startActivity(new Intent().setClassName(getPackageName(), DRYER_ENTRY));
            finish();
        } catch (RuntimeException | LinkageError failure) {
            dryerOnly = false;
            Log.w("SuliModules", "Could not open dryer entry", failure);
            Toast.makeText(this, "吹风入口也未能打开，请返回后重试。", Toast.LENGTH_LONG).show();
        }
    }

    private void showModuleUnavailable() {
        choosing = true;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        page.setPadding(padding, padding, padding, padding);
        TextView message = new TextView(this);
        message.setText("洗澡模块暂时无法打开。你可以重试，或者先使用吹风功能。");
        message.setGravity(Gravity.CENTER);
        message.setTextSize(18);
        page.addView(message, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        Button retry = new Button(this);
        retry.setText("重试洗澡模块");
        retry.setOnClickListener(v -> openHome());
        page.addView(retry);
        Button dryer = new Button(this);
        dryer.setText("继续使用吹风");
        dryer.setOnClickListener(v -> openDryer());
        page.addView(dryer);
        setContentView(page);
    }
}
