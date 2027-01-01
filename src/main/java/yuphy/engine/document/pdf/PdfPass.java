// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.rendering.*;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import yuphy.engine.common.Cancel;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.List;

/** One open PDF per traversal. The caller requests individual pages and owns the lifetime. */
public final class PdfPass implements AutoCloseable {
    public static final long SCRATCH = 248L << 20;
    private static final long MEMORY = 8L << 20;
    private static final int MAX_PIXELS = 2_000_000;
    private static final int MAX_GLYPHS = 50_000;
    private static final int MAX_OPERATORS = 200_000;
    private final Path directory;
    private final PDDocument document;
    private final Cancel cancel;
    private final Extractor extractor;

    public PdfPass(Path file, Cancel cancel) throws IOException {
        cancel.check();
        this.cancel = cancel;
        directory = Files.createTempDirectory("yuphy-pdf-");
        PDDocument opened = null;
        try {
            var memory = PdfDocuments.memory(directory, MEMORY, SCRATCH);
            document = opened = PDDocument.load(file.toFile(), memory);
            cancel.check();
            if (!document.getCurrentAccessPermission().canExtractContent())
                throw new IOException("the author of the PDF has forbidden copying its text");
            if (count() < 1) throw new IOException("empty PDF");
            extractor = new Extractor();
        } catch (IOException | RuntimeException failure) {
            try {
                if (opened != null) opened.close();
            } finally {
                clean();
            }
            if (failure instanceof InvalidPasswordException)
                throw new IOException("the PDF is protected with a password");
            throw failure;
        }
    }

    public int count() {
        return document.getNumberOfPages();
    }

    public String fields() throws IOException {
        cancel.check();
        return PdfForm.describe(document);
    }

    public String text(int number) throws IOException {
        cancel.check();
        if (number < 1 || number > count()) throw new IOException("No such PDF page");
        var page = document.getPage(number - 1);
        return page.hasContents() ? extractor.read(page) : "";
    }

    public BufferedImage picture(int number) throws IOException {
        cancel.check();
        if (number < 1 || number > count()) throw new IOException("No such PDF page");
        var box = document.getPage(number - 1).getCropBox();
        double width = box.getWidth(), height = box.getHeight();
        if (!(width > 0 && height > 0 && width <= 32768 && height <= 32768))
            throw new IOException("invalid page dimensions");
        float scale =
                (float)
                        Math.min(
                                Math.min(4, 1800 / Math.max(width, height)),
                                Math.sqrt((MAX_PIXELS - 1) / (width * height)));
        var renderer =
                new PDFRenderer(document) {
                    @Override
                    protected PageDrawer createPageDrawer(PageDrawerParameters parameters)
                            throws IOException {
                        return new PageDrawer(parameters) {
                            private int operations;

                            @Override
                            protected void processOperator(Operator op, List<COSBase> operands)
                                    throws IOException {
                                if (++operations > MAX_OPERATORS) throw new TooLarge();
                                if ((operations & 255) == 0) cancel.check();
                                super.processOperator(op, operands);
                            }

                            @Override
                            public void drawImage(PDImage image) throws IOException {
                                cancel.check();
                                int w = image.getWidth(), h = image.getHeight();
                                if (w < 1
                                        || h < 1
                                        || w > 32768
                                        || h > 32768
                                        || (long) w * h > 32_000_000) throw new TooLarge();
                                super.drawImage(image);
                            }
                        };
                    }
                };
        renderer.setSubsamplingAllowed(true);
        try {
            var result = renderer.renderImage(number - 1, scale);
            cancel.check();
            if ((long) result.getWidth() * result.getHeight() > MAX_PIXELS) throw new TooLarge();
            return result;
        } catch (TooLarge e) {
            throw new IOException("PDF image exceeds the limit");
        }
    }

    private static final class TooLarge extends RuntimeException {}

    /** PDFTextStripper.getText loops over the entire page tree even for a one-page range. */
    private final class Extractor extends PDFTextStripper {
        private int glyphs, operators;

        Extractor() throws IOException {
            setSortByPosition(true);
            setLineSeparator("\n");
            // Direct processPage calls keep PDFBox's internal page index at zero.
            setStartPage(0);
            document = PdfPass.this.document;
        }

        String read(PDPage page) throws IOException {
            glyphs = operators = 0;
            output = new StringWriter();
            try {
                processPage(page);
                cancel.check();
                return output.toString().strip();
            } catch (TooLarge e) {
                throw new IOException("PDF page exceeds the text limit");
            } finally {
                output = null;
                charactersByArticle.clear();
            }
        }

        @Override
        protected void processOperator(Operator op, List<COSBase> operands) throws IOException {
            if (++operators > MAX_OPERATORS) throw new TooLarge();
            if ((operators & 255) == 0) cancel.check();
            super.processOperator(op, operands);
        }

        @Override
        protected void processTextPosition(TextPosition position) {
            String value = position.getUnicode();
            glyphs += value == null ? 1 : Math.max(1, value.length());
            if (glyphs > MAX_GLYPHS) throw new TooLarge();
            if ((glyphs & 255) == 0) cancel.check();
            super.processTextPosition(position);
        }
    }

    private void clean() throws IOException {
        try (var files = Files.newDirectoryStream(directory, "PDFBox*.tmp")) {
            for (var path : files) Files.deleteIfExists(path);
        }
        Files.deleteIfExists(directory);
    }

    @Override
    public void close() throws IOException {
        try {
            document.close();
        } finally {
            clean();
        }
    }
}
