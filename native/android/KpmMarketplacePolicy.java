package com.kpm.marketplace;

import java.net.URI;

/**
 * A public, exact live-site route only. No account tokens, arbitrary URL,
 * URI extras or native HTTP transport. The remote view has no native bridge.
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
    public static boolean isTrustedSite(String raw) {
        if(raw==null||raw.length()>8192)return false;
        try{
            URI u=new URI(raw);String path=u.getPath();
            if(!"https".equals(u.getScheme())||!"kpmprivatelimited.github.io".equals(u.getHost())||u.getRawUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||path==null)return false;
            if(path.contains("\\")||!path.startsWith("/KPM-design/")&&!path.equals("/KPM-design"))return false;
            for(String part:path.split("/"))if(part.equals(".")||part.equals(".."))return false;
            return true;
        }catch(Exception e){return false;}
    }
    public static boolean isAccountSurface(String raw){
        if(!isTrustedSite(raw))return false;
        try{String path=new URI(raw).getPath();return path.matches("/KPM-design/(customer|partner|admin)(/|/index\\.html)?");}catch(Exception e){return false;}
    }
    public static boolean isIdleAccountSurface(String raw){
        if(!isAccountSurface(raw))return false;
        try{String fragment=new URI(raw).getFragment();return fragment==null||fragment.isEmpty()||fragment.matches("(tab-)?(overview|profile|dashboard|settings)");}catch(Exception e){return false;}
    }
    public static boolean isTrustedOrigin(String raw){return "https://kpmprivatelimited.github.io".equals(raw)||"https://kpmprivatelimited.github.io/".equals(raw);}
    public static boolean isTrustedBlob(String raw){
        if(raw==null||raw.length()>2048||!raw.startsWith("blob:"))return false;
        try{URI u=new URI(raw.substring(5));return "https".equals(u.getScheme())&&"kpmprivatelimited.github.io".equals(u.getHost())&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getRawQuery()==null&&u.getRawFragment()==null&&u.getPath().matches("/[a-f0-9-]{36}");}catch(Exception e){return false;}
    }
    public static boolean isExternalHttps(String raw){
        if(raw==null||raw.length()>8192)return false;
        try{URI u=new URI(raw);return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443);}catch(Exception e){return false;}
    }
    public static boolean isExternalAction(String raw){
        if(raw==null||raw.length()>4096)return false;
        try{URI u=new URI(raw);return ("upi".equals(u.getScheme())&&"pay".equals(u.getHost())&&u.getRawQuery()!=null&&u.getRawUserInfo()==null&&u.getPort()==-1)||("mailto".equals(u.getScheme())&&u.getRawSchemeSpecificPart().contains("@"))||("tel".equals(u.getScheme())&&u.getRawSchemeSpecificPart().matches("[+0-9() -]{3,40}"));}catch(Exception e){return false;}
    }
    public static String externalLabel(String raw){try{URI u=new URI(raw);return "upi".equals(u.getScheme())?"Open your UPI app. Verify recipient and amount before paying.":("https".equals(u.getScheme())?u.getHost():"Your selected external app");}catch(Exception e){return "External service";}}
    public static String safeMime(String mime){
        if(mime==null)return "application/octet-stream";
        String m=mime.toLowerCase(java.util.Locale.ROOT).split(";")[0].trim();
        return m.matches("(application/(pdf|octet-stream|vnd\\.[a-z0-9.+-]+)|text/(plain|csv)|image/(jpeg|png|webp)|audio/(webm|mp4|mpeg)|video/(webm|mp4))")?m:"application/octet-stream";
    }
    public static String safeFilename(String name){
        if(name==null)return "KPM-download";
        String n=name.replaceAll("[^a-zA-Z0-9._ -]","_").replaceAll("^\\.+","");
        return n.isEmpty()?"KPM-download":n.substring(0,Math.min(120,n.length()));
    }
}
