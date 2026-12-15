package dev.uminory.orbit;

// Host-side smoke check. Run against compiled app classes with android.jar and GeckoView on classpath.
public final class NavigationCheck {
    public static void main(String[] args) {
        for(String u:new String[]{"https://antigravity.google.com/u/1/","https://accounts.google.com:443/signin"})
            if(MainActivity.host(u).isEmpty()) throw new AssertionError(u);
        for(String u:new String[]{"http://antigravity.google.com","file:///x","intent://example",
                "https://example.org@accounts.google.com","https://accounts.google.com:8080",
                "https://accounts.google.com.example.org","javascript:alert(1)","data:text/plain,x"}){
            String h=MainActivity.host(u);
            if(MainActivity.LOGIN.equals(h)||MainActivity.SITE.equals(h)) throw new AssertionError(u);
        }
    }
}
