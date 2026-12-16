package dev.uminory.orbit;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

final class FileNames {
    private static final Pattern UTF8 = Pattern.compile("(?i)(?:^|;)\\s*filename\\*\\s*=\\s*UTF-8'[^']*'([^;]+)");
    private static final Pattern NAME = Pattern.compile("(?i)(?:^|;)\\s*filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]+))");

    static String disposition(String header) {
        if (header == null || header.length() > 4096) return "";
        var encoded = UTF8.matcher(header);
        if (encoded.find()) {
            try { return URLDecoder.decode(encoded.group(1).replace("+", "%2B"), "UTF-8"); }
            catch (IllegalArgumentException | java.io.UnsupportedEncodingException ignored) {}
        }
        var plain = NAME.matcher(header);
        if (!plain.find()) return "";
        return plain.group(1) == null ? plain.group(2) : plain.group(1);
    }

    static String clean(String name) {
        String safe = name.replaceAll("[\\p{C}\\\\/:*?\"<>|]", "_").trim()
                .replaceFirst("^[. ]+", "").replaceFirst("[. ]+$", "");
        return safe.getBytes(StandardCharsets.UTF_8).length <= 220 ? safe : "";
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String suggest(String anchor, String header, String suffix) {
        String name = clean(anchor);
        if (name.isEmpty() || name.equalsIgnoreCase("download") || name.equalsIgnoreCase("download.bin"))
            name = clean(disposition(header));
        if (name.isEmpty() || name.equalsIgnoreCase("download") || name.equalsIgnoreCase("download.bin"))
            name = "Orbit-" + System.currentTimeMillis();
        if (!extension(name).isEmpty()) return name;
        if (suffix == null || !suffix.matches("[a-zA-Z0-9]{1,16}")) suffix = "bin";
        return name + "." + suffix;
    }
}
