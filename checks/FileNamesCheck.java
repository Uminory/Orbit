package dev.uminory.orbit;

public final class FileNamesCheck {
    public static void main(String[] args) {
        check("中文 笔记.md", "attachment; filename=download.bin", "bin", "中文 笔记.md");
        check("", "attachment; filename=\"a;b.txt\"", "bin", "a;b.txt");
        check("", "attachment; filename=x.bin; filename*=UTF-8''%E4%B8%AD+.md", "bin", "中+.md");
        check("draft", null, "txt", "draft.txt");
        check("result.tar.gz", null, null, "result.tar.gz");
        check("../a\u202E.txt", null, "txt", "_a_.txt");
        if (!FileNames.suggest("", null, "md").matches("Orbit-[0-9]+[.]md")) throw new AssertionError();
    }
    private static void check(String anchor, String header, String ext, String expected) {
        String result = FileNames.suggest(anchor, header, ext);
        if (!expected.equals(result)) throw new AssertionError(result);
    }
}
