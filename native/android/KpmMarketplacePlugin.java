package com.kpm.marketplace;

import android.app.Activity;
import android.content.Intent;
import com.getcapacitor.Bridge;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Open live KPM within a separate native Activity (no remote Capacitor bridge).
 */
@CapacitorPlugin(name = "KpmMarketplace")
public final class KpmMarketplacePlugin extends Plugin {
    @PluginMethod public void openMarketplace(PluginCall call) {
        final int argumentCount = call.getData() == null ? 0 : call.getData().length();
        final Activity activity = getActivity();
        final Bridge bridge = getBridge();
        if (argumentCount != 0 || activity == null || bridge == null) {
            call.reject("Open Marketplace from the bundled KPM app.");
            return;
        }
        activity.runOnUiThread(() -> {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    call.reject("Open Marketplace from the bundled KPM app.");
                    return;
                }
                KpmMarketplacePolicy.browserTarget(bridge.getWebView().getUrl(), argumentCount);
                activity.startActivity(new Intent(activity,KpmMarketplaceActivity.class));
                call.resolve();
            } catch (Exception e) {
                call.reject("The Marketplace could not be opened. Try again.");
            }
        });
    }
}
