package com.nebula.suli;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Adapts the host's return-home and notification routes to the shared homepage. */
public final class DryerHomeReturnActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent home = new Intent().setClassName(getPackageName(), EntryActivity.SHOWER)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Bundle notification = getIntent().getBundleExtra("notification_key");
        String order = notification == null ? null : notification.getString("mOrderId");
        if (order != null && !order.isEmpty()) {
            // Old host links have no trustworthy account binding; open the verified
            // current user's list rather than dispatching an unbound order ID.
            startActivities(new Intent[]{home, DryerOrderRouteActivity.ownOrdersIntent(this)});
        } else {
            startActivity(home);
        }
        finish();
        overridePendingTransition(0, 0);
    }

}
