// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import yuphy.engine.document.content.Markdown.Run;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.TreeSet;

/** Fonts of a new document. */
final class PdfFonts {
    private static final String PLAIN = "Inter_400Regular";

    final PDType0Font plain, bold, italic, mono;

    /** Signs the fonts do not have. */
    private final TreeSet<String> missing = new TreeSet<>();

    PdfFonts(PDDocument document) throws IOException {
        plain = load(document, PLAIN, true);
        bold = load(document, "Inter_600SemiBold", true);
        italic = load(document, "Inter_400Regular_Italic", true);
        mono = load(document, "JetBrainsMono_400Regular", true);
    }

    /** With all its letters: people will type into the document. */
    static PDType0Font whole(PDDocument document) throws IOException {
        return load(document, PLAIN, false);
    }

    /**
     * @param onlyUsed takes in only the letters the document has
     */
    private static PDType0Font load(PDDocument document, String name, boolean onlyUsed)
            throws IOException {
        try (InputStream in = PdfFonts.class.getResourceAsStream("/fonts/" + name + ".ttf")) {
            if (in == null) throw new IOException("the program has no font " + name);
            return PDType0Font.load(document, in, onlyUsed);
        }
    }

    PDType0Font of(Run run, boolean heading) {
        if (run.code()) return mono;
        if (run.bold() || heading) return bold;
        return run.italic() ? italic : plain;
    }

    /**
     * The font cannot show everything: emoji and hieroglyphs are left out rather than break the
     * document.
     */
    String known(String text, PDType0Font font) {
        StringBuilder out = new StringBuilder();
        text.codePoints().filter(c -> !isInvisible(c)).forEach(c -> out.append(known(c, font)));
        return out.toString();
    }

    private static boolean isInvisible(int c) {
        return c < 32 || c == 0xFE0F || c == 0x200D;
    }

    private String known(int c, PDType0Font font) {
        String sign = Character.toString(c);
        try {
            font.encode(sign);
            return sign;
        } catch (IOException | IllegalArgumentException e) {
            return switch (c) {
                case 0x2610 -> "[ ]";
                case 0x2611, 0x2705, 0x2714 -> "[x]";
                case 0x00A0, 0x202F, 0x2009 -> " ";
                default -> {
                    missing.add(sign);
                    yield "";
                }
            };
        }
    }

    List<String> missing() {
        return List.copyOf(missing);
    }
}
