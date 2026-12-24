// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document;

import yuphy.engine.common.Product;
import yuphy.engine.document.content.MarkdownParser;
import yuphy.engine.document.content.Pictures;
import yuphy.engine.document.office.OfficeText;
import yuphy.engine.document.office.SlidesWriter;
import yuphy.engine.document.office.WordWriter;
import yuphy.engine.document.office.WorkbookWriter;
import yuphy.engine.document.pdf.PdfDocuments;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Documents: what the agent reads as text and writes as Markdown. */
public final class Documents {
    private static final Pattern WORDS =
            Pattern.compile(
                    "(?iu)docx|xlsx|pptx|\\bpdf\\b|\\bpdf-|пдф|\\b(word|excel|powerpoint)\\b|ворд|э[кг]?[сз]ел|презентаци");

    private Documents() {}

    /** The conversation is about documents: the tools for them are worth offering. */
    public static boolean areMentioned(String text) {
        return text != null && WORDS.matcher(text).find();
    }

    /** Without the point, in small letters; empty when there is none. */
    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** A document that is made from Markdown rather than written as text. */
    public static boolean canCreate(String name) {
        return switch (extension(name)) {
            case "docx", "xlsx", "pptx", "pdf" -> true;
            default -> false;
        };
    }

    /** Older and macro formats: some of them can be read, but none can be written. */
    public static boolean isForeign(String name) {
        return switch (extension(name)) {
            case "doc", "xls", "ppt", "docm", "xlsm", "pptm", "odt", "ods", "odp", "rtf" -> true;
            default -> false;
        };
    }

    /** A file whose text {@link #text} can take out. */
    public static boolean canRead(String name) {
        String extension = extension(name);
        return extension.equals("pdf") || OfficeText.canRead(extension);
    }

    /**
     * Text of a document, or null when the file is not one.
     *
     * @param name tells the kind of the file: a saved copy may have another name
     */
    public static String text(Path file, String name) throws IOException {
        if (!canRead(name)) return null;
        String extension = extension(name);
        return extension.equals("pdf")
                ? PdfDocuments.text(file)
                : OfficeText.extract(file, extension);
    }

    /** Text of a document from its contents, or null when it is not one or is damaged. */
    public static String text(byte[] contents, String name) {
        if (!canRead(name)) return null;
        try {
            Path file = Files.createTempFile(Product.ID, "." + extension(name));
            try {
                Files.write(file, contents);
                return text(file, name);
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Makes a document from Markdown.
     *
     * @param notes gets what the document could not take in, for the model
     */
    public static byte[] create(String name, String content, Pictures pictures, List<String> notes)
            throws IOException {
        return switch (extension(name)) {
            case "docx" -> WordWriter.create(MarkdownParser.parse(content), pictures, notes);
            case "xlsx" -> WorkbookWriter.create(content);
            case "pptx" -> SlidesWriter.create(content, pictures, notes);
            case "pdf" -> PdfDocuments.create(MarkdownParser.parse(content), pictures, notes);
            default -> throw new IOException("unknown kind of document");
        };
    }
}
