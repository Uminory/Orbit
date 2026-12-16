package dev.uminory.orbit;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

final class LocalFile {
    static final int MAX_DATA = 8 * 1024 * 1024;
    static final long MAX_BLOB = 128L * 1024 * 1024;

    static boolean local(String url) {
        return url != null && (url.startsWith("blob:") || url.startsWith("data:"));
    }

    static String mime(String url, String hint) {
        if (url.startsWith("data:")) {
            int end = url.indexOf(',');
            if (end < 5 || end > 1024) throw new IllegalArgumentException();
            hint = url.substring(5, end);
            if (hint.isEmpty() || hint.startsWith(";")) hint = "text/plain";
        }
        if (hint == null) return "application/octet-stream";
        String type = hint.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return type.matches("[a-z0-9.+-]+/[a-z0-9.+_-]+") ? type : "application/octet-stream";
    }

    // Percent escapes represent bytes. Form decoding would corrupt '+' and binary content.
    static byte[] decode(String url) {
        int comma = url.indexOf(',');
        if (!url.startsWith("data:") || comma < 5 || comma > 1024 || url.length() > MAX_DATA)
            throw new IllegalArgumentException();
        boolean encoded = url.substring(5, comma).toLowerCase(Locale.ROOT).endsWith(";base64");
        int end = url.indexOf('#', comma);
        byte[] raw = url.substring(comma + 1, end < 0 ? url.length() : end).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(raw.length);
        for (int i = 0; i < raw.length; i++) {
            int c = raw[i] & 255;
            if (c == '%') {
                if (i + 2 >= raw.length) throw new IllegalArgumentException();
                int hi = Character.digit(raw[++i], 16), lo = Character.digit(raw[++i], 16);
                if (hi < 0 || lo < 0) throw new IllegalArgumentException();
                c = hi * 16 + lo;
            }
            if (!encoded || !(c == 32 || c == 9 || c == 10 || c == 12 || c == 13)) bytes.write(c);
        }
        return encoded ? Base64.getDecoder().decode(bytes.toByteArray()) : bytes.toByteArray();
    }
}
