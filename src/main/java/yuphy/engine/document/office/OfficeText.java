// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Plain text from .docx, .xlsx and .pptx. */
public final class OfficeText {
    /** In letters. */
    static final int MAX_TEXT = 3_000_000;

    private OfficeText() {}

    /**
     * @param extension without the point, in small letters
     */
    public static boolean canRead(String extension) {
        return switch (extension) {
            case "docx", "docm", "xlsx", "xlsm", "pptx", "pptm" -> true;
            default -> false;
        };
    }

    /**
     * @param extension tells the kind of the file: a saved copy may have another name
     */
    public static String extract(Path file, String extension) throws IOException {
        String text;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            text =
                    switch (extension) {
                        case "docx", "docm" -> tidy(WordText.of(zip));
                        case "pptx", "pptm" -> tidy(SlidesText.of(zip));
                        case "xlsx", "xlsm" -> WorkbookText.of(zip);
                        default -> throw new IOException("unknown kind of document");
                    };
        }
        text = text.strip();
        return text.length() > MAX_TEXT
                ? text.substring(0, MAX_TEXT) + "\n[... text cut: the file is too long ...]"
                : text;
    }

    /** Without the marks after the last cell of a row and without rows of empty lines. */
    private static String tidy(String text) {
        return text.replaceAll(" *\\| *(?=\\r?\\n|$)", "")
                .replaceAll(" +\\| ", " | ")
                .replaceAll("(\\r?\\n){3,}", "\n\n");
    }
}
