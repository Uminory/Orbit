package dev.uminory.orbit;

public final class NavigationCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) {
        for (String host : new String[]{"accounts.google.com", "accounts.youtube.com",
                "gds.google.com", "myaccount.google.com", "consent.google.com"}) {
            String url = "https://" + host + ":443/check";
            check(Policy.internal(url));
            check(!Policy.workspace(url));
        }
        for (String u : new String[]{"http://antigravity.google.com", "file:///x", "intent://example",
                "https://example.org@accounts.google.com", "https://accounts.google.com:8080",
                "https://accounts.google.com.example.org", "javascript:alert(1)", "data:text/plain,x",
                "https://example.com", "https://sites.google.com", null})
            check(!Policy.internal(u));
        check(Policy.workspace(Policy.HOME + "u/1/"));
        check(!Policy.workspace(Policy.HOME + "oauth/callback"));
        check(Policy.browserUA("Android 14; Pixel; wv) Version/4.0 Chrome/140.1 Mobile")
                .equals("Android 14; Pixel) Chrome/140.1 Mobile"));
        check(Policy.browserUA("Unchanged").equals("Unchanged"));
    }
}
