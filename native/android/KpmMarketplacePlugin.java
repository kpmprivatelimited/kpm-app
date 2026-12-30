package com.kpm.marketplace;

import android.app.Activity;
import android.content.Intent;
import androidx.browser.customtabs.CustomTabsIntent;
import android.net.Uri;
import com.getcapacitor.Bridge;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Browser handoff to the actual KPM Marketplace. Remote web content runs
 * outside the Capacitor WebView, with no native bridge or app session transfer.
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
                final String target = KpmMarketplacePolicy.browserTarget(
                    bridge.getWebView().getUrl(), argumentCount);
                // Android's standard browser/web handler. Exactly one fixed public
                // HTTPS link. No headers, bearer, cookies, extras, or read grants.
                CustomTabsIntent tab = new CustomTabsIntent.Builder().setShowTitle(true).build();
                tab.launchUrl(activity, Uri.parse(target));
                // This acknowledges launch only, not successful web login or payment.
                call.resolve();
            } catch (Exception e) {
                call.reject("The Marketplace browser could not be opened. Try again.");
            }
        });
    }
}
