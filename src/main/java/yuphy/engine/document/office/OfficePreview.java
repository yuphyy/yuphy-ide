// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import yuphy.engine.document.preview.PreviewPage;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Reads only the parts needed to draw a single view. All relationships stay inside the archive. */
public final class OfficePreview {
    private static final int MAX_XML = 4_000_000;
    private static final int MAX_PICTURE = 12_000_000;
    private static final int MAX_EDGE = 1800;
    private static final int MAX_PICTURES = 32;
    private final ZipFile zip;
    private final PartLinks links;
    private int pictures;

    private OfficePreview(ZipFile zip, String part) throws IOException {
        this.zip = zip;
        links = PartLinks.of(zip, part);
    }

    public static PreviewPage read(Path file, String extension, int requested) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            return switch (extension) {
                case "docx", "docm" -> {
                    String part = "word/document.xml";
                    OfficePreview source = new OfficePreview(zip, part);
                    yield new WordPreview(source, requested).draw(source.xml(part));
                }
                case "pptx", "pptm" -> {
                    List<String> slides = SlidesText.slides(zip);
                    if (slides.isEmpty()) throw new IOException("empty presentation");
                    int number = Math.clamp(requested, 1, slides.size());
                    String part = slides.get(number - 1);
                    OfficePreview source = new OfficePreview(zip, part);
                    var slide = new SlidePreview(source, source.xml("ppt/presentation.xml"));
                    yield new PreviewPage.Picture(
                            number, slides.size(), slide.draw(source.xml(part)));
                }
                case "xlsx", "xlsm" -> WorkbookText.preview(zip, requested);
                default -> throw new IOException("unknown document");
            };
        }
    }

    Element layout() throws IOException {
        for (String part : links.all())
            if (part.startsWith("ppt/slideLayouts/") && zip.getEntry(part) != null)
                return xml(part);
        return null;
    }

    private Element xml(String part) throws IOException {
        var entry = zip.getEntry(part);
        if (entry == null || entry.getSize() > MAX_XML) throw new IOException("unavailable part");
        try (InputStream input = zip.getInputStream(entry)) {
            byte[] data = input.readNBytes(MAX_XML + 1);
            if (data.length > MAX_XML) throw new IOException("large XML part");
            return Xml.parse(data).getDocumentElement();
        }
    }

    BufferedImage image(Element blip) throws IOException {
        String target = links.target(blip.getAttributeNS(Xml.RELATIONSHIPS, "embed"));
        if (target == null) return null;
        var entry = zip.getEntry(target);
        if (entry == null || entry.getSize() > MAX_PICTURE || ++pictures > MAX_PICTURES)
            return null;
        try (var stream = zip.getInputStream(entry);
                var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int edge = Math.max(reader.getWidth(0), reader.getHeight(0));
                if (edge > 32_768) return null;
                int step = Math.max(1, Math.ceilDiv(edge, MAX_EDGE));
                var parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, parameters);
            } finally {
                reader.dispose();
            }
        }
    }

    static Element first(Element parent, String name) {
        if (parent == null) return null;
        return (Element) parent.getElementsByTagNameNS("*", name).item(0);
    }

    static List<Element> children(Element parent, String name) {
        List<Element> out = new ArrayList<>();
        if (parent == null) return out;
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && (name == null || name.equals(e.getLocalName())))
                out.add(e);
        return out;
    }

    static String attribute(Element e, String key) {
        if (e == null) return "";
        return e.hasAttribute(key) ? e.getAttribute(key) : e.getAttributeNS(Xml.WORD, key);
    }

    static int number(Element e, String key, int fallback) {
        String value = attribute(e, key);
        if (value.isEmpty()) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            // Office also allows dimensions in named units.
            return fallback;
        }
    }

    static String text(Element parent) {
        var out = new StringBuilder();
        var nodes = parent.getElementsByTagNameNS("*", "t");
        for (int i = 0; i < nodes.getLength(); i++) out.append(nodes.item(i).getTextContent());
        return out.toString();
    }
}
