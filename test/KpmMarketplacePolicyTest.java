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
        System.out.println(checks+" Java Marketplace fixed-route/origin assertions passed.");
    }
}
