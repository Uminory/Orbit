package dev.uminory.orbit;

import java.net.URI;
import java.util.Locale;

final class Policy {
    static final String SITE = "antigravity.google.com";
    static final String HOME = "https://" + SITE + "/";

    static String host(String url) {
        if (url == null) return "";
        try {
            URI u = URI.create(url);
            if ("https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null
                    && u.getRawUserInfo() == null && (u.getPort() == -1 || u.getPort() == 443))
                return u.getHost().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {}
        return "";
    }

    static boolean login(String host) {
        return switch (host) {
            case "accounts.google.com", "accounts.youtube.com", "gds.google.com",
                 "myaccount.google.com", "accounts.googleusercontent.com",
                 "signin.google.com", "consent.google.com" -> true;
            default -> false;
        };
    }

    static boolean internal(String url) {
        String h = host(url);
        return SITE.equals(h) || login(h);
    }

    static boolean workspace(String url) {
        if (!SITE.equals(host(url))) return false;
        String path = URI.create(url).getPath();
        return !path.startsWith("/oauth") && !path.startsWith("/signin")
                && !path.startsWith("/continue");
    }

    static String browserUA(String ua) {
        return ua.replace("; wv)", ")").replaceAll(" Version/[0-9.]+(?= |$)", "");
    }
}
