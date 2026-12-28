// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import yuphy.engine.file.TextFile;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** One bounded, in-memory result of a user command. No command or process handle is retained. */
public final class TerminalText {
    private final byte[] bytes;

    TerminalText(byte[] bytes) {
        this.bytes = bytes;
    }

    public record Reading(String text, String encoding, boolean uncertain) {}

    public Reading read(Charset explicit) {
        return read(bytes, explicit, Shell.nativeCharset());
    }

    static Reading read(byte[] bytes, Charset explicit, Charset fallback) {
        if (explicit != null)
            return new Reading(Shell.clean(new String(bytes, explicit)), explicit.name(), false);
        String utf = TextFile.strict(bytes, StandardCharsets.UTF_8);
        if (utf != null) return new Reading(Shell.clean(utf), "UTF-8", false);
        boolean russian =
                fallback.name().equalsIgnoreCase("windows-1251") && Charset.isSupported("IBM866");
        Charset oem = russian ? Charset.forName("IBM866") : fallback;
        var result = new StringBuilder();
        boolean uncertain = false;
        String name = null;
        for (int start = 0; start < bytes.length; ) {
            int end = start;
            boolean ascii = true;
            while (end < bytes.length) {
                byte b = bytes[end++];
                if (b < 0) ascii = false;
                if (b == '\n') break;
            }
            byte[] line = Arrays.copyOfRange(bytes, start, end);
            start = end;
            String value = TextFile.strict(line, StandardCharsets.UTF_8);
            Charset chosen = StandardCharsets.UTF_8;
            if (value == null) {
                chosen = fallback;
                value = new String(line, fallback);
                if (russian) {
                    String console = new String(line, oem);
                    int difference = score(value) - score(console);
                    if (difference == 0) uncertain = true;
                    // Keep the established console default on a tie.
                    if (difference <= 0) {
                        chosen = oem;
                        value = console;
                    }
                }
            }
            if (!ascii) name = name == null || name.equals(chosen.name()) ? chosen.name() : "mixed";
            result.append(value);
        }
        return new Reading(Shell.clean(result.toString()), name, uncertain);
    }

    // OEM letters interpreted as ANSI give punctuation inside words. The reverse gives box
    // drawing glyphs inside words. Entire borders, however, are legitimate console output.
    private static int score(String line) {
        int score = 0, boxes = 0, letters = 0;
        boolean lower = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch >= 0x2500 && ch <= 0x259f) boxes++;
            else if (ch >= 0x0410 && ch <= 0x044f || ch == 0x0451 || ch == 0x0401) {
                letters++;
                score += lower && Character.isUpperCase(ch) ? -3 : 2;
            } else if (ch >= 128) score -= 4;
            lower = Character.isLowerCase(ch);
        }
        return score + (letters == 0 || boxes >= 3 && boxes > letters ? boxes * 3 : -boxes * 6);
    }
}
