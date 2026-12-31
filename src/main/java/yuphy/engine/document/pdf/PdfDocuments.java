// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Pictures;
import yuphy.engine.document.preview.PreviewPage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.IntStream;

/** Reads, makes and puts together PDF files with Apache PDFBox. */
public final class PdfDocuments {
    /** In letters. */
    private static final int MAX_TEXT = 3_000_000;

    /** A page with fewer letters is probably a picture. */
    private static final int LETTERS_ON_PAGE = 3;

    /** PDFBox tells about every unusual font; only failures matter. */
    private static final List<Logger> LOGS =
            List.of(Logger.getLogger("org.apache.pdfbox"), Logger.getLogger("org.apache.fontbox"));

    static {
        for (Logger log : LOGS) log.setLevel(Level.SEVERE);
    }

    /**
     * Pages of a file for a new one.
     *
     * @param pages from 1; null for all
     * @param rotate in degrees, clockwise
     */
    public record Part(Path file, List<Integer> pages, int rotate) {}

    private PdfDocuments() {}

    private static final int LONG_EDGE = 1800;

    /** Let PDFBox build its system font index while Office is still exporting the first file. */
    public static void preparePreview() {
        PDType1Font.HELVETICA.getName();
    }

    public static PreviewPage.Picture preview(Path file, int requested) throws IOException {
        try (PDDocument document = open(file)) {
            return preview(document, requested);
        }
    }

    public static PreviewPage.Picture preview(byte[] data, int requested) throws IOException {
        try (PDDocument document = PDDocument.load(data)) {
            return preview(document, requested);
        }
    }

    private static PreviewPage.Picture preview(PDDocument document, int requested)
            throws IOException {
        int count = document.getNumberOfPages();
        if (count == 0) throw new IOException("empty PDF");
        int number = Math.clamp(requested, 1, count);
        var box = document.getPage(number - 1).getCropBox();
        float edge = Math.max(box.getWidth(), box.getHeight());
        if (!(box.getWidth() > 0 && box.getHeight() > 0 && Float.isFinite(edge)))
            throw new IOException("invalid page dimensions");
        PDFRenderer renderer = new PDFRenderer(document);
        renderer.setSubsamplingAllowed(true);
        return new PreviewPage.Picture(
                number, count, renderer.renderImage(number - 1, Math.min(4f, LONG_EDGE / edge)));
    }

    private static PDDocument open(Path file) throws IOException {
        try {
            return PDDocument.load(file.toFile());
        } catch (InvalidPasswordException e) {
            throw new IOException("the PDF is protected with a password");
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }

    /** Text of the pages, each after a line "=== Page N ===", and the fields of a form. */
    public static String text(Path file) throws IOException {
        StringBuilder result = new StringBuilder();
        read(
                file,
                0,
                new yuphy.engine.common.Cancel(),
                text -> {
                    result.append(text);
                    return true;
                });
        return result.toString().strip();
    }

    @FunctionalInterface
    public interface PageSink {
        boolean accept(String text) throws IOException;
    }

    /** Page zero is the legacy whole-document view. A single page never includes form data. */
    public static boolean read(
            Path file, int selected, yuphy.engine.common.Cancel cancel, PageSink sink)
            throws IOException {
        cancel.check();
        try (PDDocument document =
                PDDocument.load(
                        file.toFile(),
                        org.apache.pdfbox.io.MemoryUsageSetting.setupMainMemoryOnly(
                                8L * 1024 * 1024))) {
            if (!document.getCurrentAccessPermission().canExtractContent())
                throw new IOException("the author of the PDF has forbidden copying its text");
            int pages = document.getNumberOfPages();
            if (selected < 0 || selected > pages) throw new IOException("No such PDF page");
            int letters = 0, length = 0;
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            for (int i = selected == 0 ? 1 : selected;
                    i <= (selected == 0 ? pages : selected);
                    i++) {
                cancel.check();
                if (length >= MAX_TEXT) return false;
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                String page = stripper.getText(document).strip();
                letters += page.length();
                String text = "=== Page " + i + " ===\n" + page + "\n\n";
                length += text.length();
                if (!sink.accept(text)) return false;
            }
            if (selected != 0) return true;
            if (letters < pages * LETTERS_ON_PAGE
                    && !sink.accept(
                            "(There is almost no text in this PDF: its "
                                    + pages
                                    + " page(s) are probably scanned pictures, and the program"
                                    + " cannot recognize them.)\n")) return false;
            cancel.check();
            String fields = PdfForm.describe(document);
            return fields.isEmpty() || sink.accept("=== Form fields ===\n" + fields);
        } catch (InvalidPasswordException e) {
            throw new IOException("the PDF is protected with a password");
        }
    }

    /**
     * @param notes gets what the document could not take in
     */
    public static byte[] create(List<Block> blocks, Pictures pictures, List<String> notes)
            throws IOException {
        try (PDDocument document = new PDDocument()) {
            PdfWriter writer = new PdfWriter(document, pictures, notes);
            for (Block block : blocks) writer.add(block);
            writer.finish();
            return save(document);
        }
    }

    /** Joins, splits, reorders and turns pages. */
    public static byte[] assemble(List<Part> parts) throws IOException {
        List<PDDocument> sources = new ArrayList<>();
        try (PDDocument out = new PDDocument()) {
            for (Part part : parts) {
                PDDocument source = open(part.file());
                sources.add(source); // the pages are read from it when the result is saved
                for (int number : numbers(part, source.getNumberOfPages()))
                    addPage(out, source.getPage(number - 1), part.rotate());
            }
            if (out.getNumberOfPages() == 0)
                throw new IOException("the new PDF would have no pages");
            return save(out);
        } finally {
            for (PDDocument source : sources) source.close();
        }
    }

    private static List<Integer> numbers(Part part, int count) throws IOException {
        if (part.pages() == null) return IntStream.rangeClosed(1, count).boxed().toList();
        for (int number : part.pages())
            if (number < 1 || number > count)
                throw new IOException(
                        "%s has only %s page(s), there is no page %s"
                                .formatted(part.file().getFileName(), count, number));
        return part.pages();
    }

    private static void addPage(PDDocument to, PDPage page, int rotate) throws IOException {
        PDPage copy = to.importPage(page);
        copy.setResources(page.getResources());
        copy.setRotation(Math.floorMod(page.getRotation() + rotate, 360));
    }

    /** Fills in a form. */
    public static byte[] fill(Path file, Map<String, String> fields) throws IOException {
        try (PDDocument document = open(file)) {
            new PdfForm(document).fill(fields);
            return save(document);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }
}
