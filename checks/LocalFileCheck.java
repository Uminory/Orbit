package dev.uminory.orbit;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class LocalFileCheck {
    public static void main(String[] args) {
        if (LocalFile.blobProblem("blob:https://antigravity.google.com/id") != null)
            throw new AssertionError();
        for (String prefix : new String[]{"blob:null/", "blob:nullx/", "blob:http://example.com/",
                "blob:https://other.example/", "blob:https://antigravity.google.com:8080/"}) {
            String problem = LocalFile.blobProblem(prefix + "SECRET?token=SECRET");
            if (problem == null || problem.contains("SECRET") ||
                    problem.startsWith("blob:null/") != prefix.equals("blob:null/"))
                throw new AssertionError(prefix);
        }
        check("data:,%E4%B8%AD+x%23#discard", "中+x#".getBytes(StandardCharsets.UTF_8));
        check("data:application/octet-stream,%00%FF%80", new byte[]{0,-1,-128});
        check("data:application/octet-stream;BASE64,%2B%2F8%3D", new byte[]{-5,-1});
        check("data:text/plain;charset=UTF-8;base64,YQ%0A%3D%3D", new byte[]{97});
        check("data:,", new byte[0]);
        for (String bad : new String[]{"https://example.com", "data:,a%", "data:,a%xx", "data:;base64,*"}) {
            try { LocalFile.decode(bad); throw new AssertionError(); }
            catch (IllegalArgumentException expected) {}
        }
        if (LocalFile.local("file:///x") || LocalFile.local("http://example.com") ||
                !LocalFile.local("blob:https://antigravity.google.com/id")) throw new AssertionError();
    }

    private static void check(String url, byte[] bytes) {
        if (!Arrays.equals(bytes, LocalFile.decode(url))) throw new AssertionError(url);
    }
}
