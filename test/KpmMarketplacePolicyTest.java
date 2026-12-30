package com.kpm.marketplace;

public final class KpmMarketplacePolicyTest {
    private static int checks = 0;
    private static void check(boolean okay, String label) {
        if (!okay) throw new AssertionError(label);
        checks++;
    }
    private static void reject(String url, int args) {
        try {
            KpmMarketplacePolicy.browserTarget(url, args);
            throw new AssertionError("Unexpectedly accepted a disallowed shell or arguments");
        } catch (IllegalArgumentException expected) { checks++; }
    }
    public static void main(String[] args) {
        final String expected = "https://kpmprivatelimited.github.io/KPM-design/?shopping=1";
        for (String page : new String[]{
            "https://localhost", "https://localhost/", "https://localhost/index.html",
            "https://localhost:443/#account", "https://localhost/#cart", "https://localhost/index.html#https://evil.test"
        }) {
            check(KpmMarketplacePolicy.isLocalShell(page), "valid local shell");
            check(expected.equals(KpmMarketplacePolicy.browserTarget(page, 0)), "fixed public URL");
        }
        for (String page : new String[]{
            null, "", "http://localhost/", "file:///index.html", "content://localhost/",
            "javascript:alert(1)", "https://localhost.evil.test/", "https://evil.test@localhost/",
            "https://localhost@evil.test/", "https://localhost:444/", "https://127.0.0.1/",
            "https://localhost/other.html", "https://localhost/%69ndex.html",
            "https://localhost/index.html?url=https://evil.test", "https://localhost/../index.html",
            "https://kpmprivatelimited.github.io/KPM-design/?shopping=1", "https://localhost\\evil.test/",
            "https://localhost//", "https://localhost:0/", "https://localhost/?token=secret"
        }) reject(page, 0);
        reject("https://localhost/", 1);
        reject("https://localhost/", 2);
        reject("https://localhost/", -1);
        for(String url:new String[]{"https://kpmprivatelimited.github.io/KPM-design/","https://kpmprivatelimited.github.io/KPM-design/customer/#tab-documents","https://kpmprivatelimited.github.io/KPM-design/admin/?login-view=superadmin"})check(KpmMarketplacePolicy.isTrustedSite(url),"trusted project path");
        for(String url:new String[]{"http://kpmprivatelimited.github.io/KPM-design/","https://kpmprivatelimited.github.io/other/","https://kpmprivatelimited.github.io/KPM-design/../other/","https://kpmprivatelimited.github.io/KPM-design/%2e%2e/other/","https://kpmprivatelimited.github.io.evil.test/KPM-design/","https://evil.test@kpmprivatelimited.github.io/KPM-design/","https://kpmprivatelimited.github.io:444/KPM-design/","file:///KPM-design/","javascript:alert(1)","https://kpmprivatelimited.github.io/KPM-design-evil/"})check(!KpmMarketplacePolicy.isTrustedSite(url),"blocked unsafe path");
        check(KpmMarketplacePolicy.isTrustedBlob("blob:https://kpmprivatelimited.github.io/12345678-1234-1234-1234-123456789abc"),"trusted document blob");
        check(!KpmMarketplacePolicy.isTrustedBlob("blob:https://evil.test/12345678-1234-1234-1234-123456789abc"),"blocked foreign blob");
        check(KpmMarketplacePolicy.isExternalAction("upi://pay?pa=example@upi&am=1.00"),"explicit UPI external action");
        check(!KpmMarketplacePolicy.isExternalAction("intent://evil/#Intent;end"),"arbitrary intent denied");
        check("application/octet-stream".equals(KpmMarketplacePolicy.safeMime("text/html")),"unsafe MIME treated as file");
        check(KpmMarketplacePolicy.isIdleAccountSurface("https://kpmprivatelimited.github.io/KPM-design/customer/#tab-profile"),"idle customer profile");
        check(KpmMarketplacePolicy.isIdleAccountSurface("https://kpmprivatelimited.github.io/KPM-design/admin/#tab-settings"),"idle admin settings");
        check(!KpmMarketplacePolicy.isAccountSurface("https://kpmprivatelimited.github.io/KPM-design/customer/checkout/"),"checkout never settings");
        check(!KpmMarketplacePolicy.isIdleAccountSurface("https://kpmprivatelimited.github.io/KPM-design/admin/#tab-payments"),"payment tab not idle");
        check(!KpmMarketplacePolicy.isIdleAccountSurface("https://kpmprivatelimited.github.io/KPM-design/customer/#tab-orders"),"orders tab not idle");
        System.out.println(checks+" Java Marketplace fixed-route/origin assertions passed.");
    }
}
