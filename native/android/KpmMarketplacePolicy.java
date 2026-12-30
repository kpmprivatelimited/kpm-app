package com.kpm.marketplace;

import java.net.URI;

/**
 * A public, exact browser route only. No account tokens, arbitrary URL,
 * URI extras or native HTTP transport. This is intentionally not a webview sync.
 */
public final class KpmMarketplacePolicy {
    private KpmMarketplacePolicy() {}
    public static final String MARKETPLACE_URL = "https://kpmprivatelimited.github.io/KPM-design/?shopping=1";

    // The existing bundled Android HTML uses https://localhost and hash navigation.
    // No remote site, alternate port, encoded path, query, userinfo or other local file is accepted.
    public static boolean isLocalShell(String url) {
        if (url == null || url.length() > 4096) return false;
        try {
            URI u = new URI(url);
            String path = u.getRawPath();
            return "https".equals(u.getScheme()) && "localhost".equals(u.getHost())
                    && (u.getPort() == -1 || u.getPort() == 443)
                    && u.getRawUserInfo() == null && u.getRawQuery() == null
                    && ("/".equals(path) || "/index.html".equals(path) || "".equals(path));
        } catch (Exception e) {
            return false;
        }
    }

    /** The public URL is fixed, never constructed from input or a browser session. */
    public static String browserTarget(String shellUrl, int argumentCount) {
        if (argumentCount != 0 || !isLocalShell(shellUrl)) {
            throw new IllegalArgumentException("Open Marketplace from the bundled KPM app.");
        }
        return MARKETPLACE_URL;
    }
}
