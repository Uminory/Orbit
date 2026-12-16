package dev.uminory.orbit;

public final class NavigationCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) throws java.io.IOException {
        // Optional local snapshot of https://www.google.com/supported_domains
        if (args.length == 1) {
            var domains = java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]));
            check(!domains.isEmpty());
            for (String domain : domains) {
                String account = "https://accounts" + domain;
                check(Policy.internal(account + "/CheckCookie"));
                check(!Policy.workspace(account));
                check(!Policy.microphone(Policy.HOME, account));
                check(!Policy.internal(account + ".example.org/"));
                check(!Policy.internal("https://other.accounts" + domain));
            }
            System.out.println("Checked " + domains.size() + " Google domains");
        }
        for (String host : new String[]{"accounts.google.com", "accounts.youtube.com",
                "accounts.google.com.tw", "accounts.google.co.jp", "accounts.google.com.hk",
                "accounts.google.com.sg", "accounts.google.co.uk", "gds.google.com", "myaccount.google.com", "consent.google.com"}) {
            String url = "https://" + host + ":443/check";
            check(Policy.internal(url));
            check(!Policy.workspace(url));
        }
        for (String u : new String[]{"http://antigravity.google.com", "file:///x", "intent://example",
                "https://example.org@accounts.google.com", "https://accounts.google.com:8080",
                "https://accounts.google.com.example.org", "javascript:alert(1)", "data:text/plain,x",
                "https://accounts.google.com.tw.example.org", "https://accounts.google.zip",
                "https://accounts.google.co.uk@evil.example", "https://notaccounts.google.com.tw",
                "https://accounts.google.com.tw:8443", "http://accounts.google.co.jp",
                "https://accounts.google.foo.uk", "https://accounts.google.com.tw.evil",
                "https://accounts.google.com.tw.", "https://accounts.goog1e.com.tw",
                "https://example.com", "https://sites.google.com", null})
            check(!Policy.internal(u));
        check(Policy.internal("https://ACCOUNTS.GOOGLE.COM.TW/CheckCookie?continue=x"));
        check(Policy.workspace(Policy.HOME + "u/1/"));
        check(!Policy.workspace(Policy.HOME + "oauth/callback"));
        check(Policy.retryable("GET", Policy.HOME + "u/1/tasks/123"));
        check(!Policy.retryable("POST", Policy.HOME + "u/1/tasks/123"));
        check(!Policy.retryable("GET", Policy.HOME + "oauth/callback"));
        check(!Policy.retryable("GET", "https://accounts.google.com.tw/check"));
        check(!Policy.retryable("GET", "https://example.com"));
        check(!Policy.retryable("GET", null));
        String voice = "https://antigravity.static.usercontent.goog";
        check(Policy.microphone(Policy.HOME, voice));
        check(Policy.microphone(Policy.HOME + "u/1/", voice + ":443/"));
        check(!Policy.internal(voice));
        check(!Policy.microphone(voice, voice));
        check(!Policy.microphone("https://accounts.google.com", voice));
        check(!Policy.microphone(Policy.HOME + "oauth/callback", voice));
        for (String denied : new String[]{voice + ".example.org", voice + ":8443", voice + "/x",
                "https://other.static.usercontent.goog", "https://x.antigravity.static.usercontent.goog",
                "http://antigravity.static.usercontent.goog", "https://user@antigravity.static.usercontent.goog"})
            check(!Policy.microphone(Policy.HOME, denied));
        check(Policy.microphone(Policy.HOME, "https://antigravity.google.com"));
        check(Policy.microphone(Policy.HOME + "u/1/", "https://antigravity.google.com:443/"));
        for (String origin : new String[]{null, "null", "file:///x", "https://accounts.google.com",
                "https://accounts.google.com.tw", "http://antigravity.google.com",
                "https://antigravity.google.com.example.org", "https://voice.antigravity.google.com",
                "https://example.org@antigravity.google.com", "https://antigravity.google.com:8443",
                Policy.HOME + "path", Policy.HOME + "?x", Policy.HOME + "#x"})
            check(!Policy.microphone(Policy.HOME, origin));
        check(!Policy.microphone("https://accounts.google.com/", Policy.HOME));
        check(!Policy.microphone(Policy.HOME + "oauth/callback", Policy.HOME));
        check(!Policy.microphone(null, Policy.HOME));
        check(Policy.browserUA("Android 14; Pixel; wv) Version/4.0 Chrome/140.1 Mobile")
                .equals("Android 14; Pixel) Chrome/140.1 Mobile"));
        check(Policy.browserUA("Unchanged").equals("Unchanged"));
    }
}
