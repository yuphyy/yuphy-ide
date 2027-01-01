// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/** Text of a presentation with the notes of the speaker. */
final class SlidesText {
    private static final String PRESENTATION = "ppt/presentation.xml";
    private static final String SLIDE = "ppt/slides/slide\\d+\\.xml";

    private SlidesText() {}

    static String of(ZipFile zip) throws IOException {
        StringBuilder out = new StringBuilder();
        int number = 0;
        for (String slide : slides(zip)) {
            out.append("=== Slide ").append(++number).append(" ===\n");
            out.append(MarkupText.of(zip, slide));
            for (String part : PartLinks.of(zip, slide).all()) {
                if (!part.contains("notesSlide")) continue;
                String notes = withoutSlideNumber(MarkupText.of(zip, part));
                if (!notes.isEmpty()) out.append("Notes: ").append(notes).append('\n');
            }
            out.append('\n');
            if (out.length() > OfficeText.MAX_TEXT) break;
        }
        return out.toString();
    }

    private static String withoutSlideNumber(String notes) {
        return notes.strip().replaceFirst("(^|\\n)\\d+$", "").strip();
    }

    /**
     * Slides in the order of the show; the numbers of their files tell only when they were made.
     */
    static List<String> slides(ZipFile zip) throws IOException {
        if (zip instanceof OfficeArchive) return ordered(zip);
        List<String> all =
                zip.stream()
                        .map(ZipEntry::getName)
                        .filter(name -> name.matches(SLIDE))
                        .sorted(Comparator.comparingInt(SlidesText::number))
                        .toList();
        PartLinks links = PartLinks.of(zip, PRESENTATION);
        List<String> shown = new ArrayList<>();
        new XmlScanner() {
            @Override
            void begin(String name, XMLStreamReader e) {
                String part = name.equals("sldId") ? links.target(e) : null;
                if (part != null && zip.getEntry(part) != null) shown.add(part);
            }
        }.scan(zip, PRESENTATION);
        return shown.size() == all.size() ? shown : all;
    }

    static final String PRESENTATION_NS =
            "http://schemas.openxmlformats.org/presentationml/2006/main";

    private static List<String> ordered(ZipFile zip) throws IOException {
        var links = PartLinks.of(zip, PRESENTATION, "slide");
        var slides = new ArrayList<String>();
        var seen = new java.util.HashSet<String>();
        new XmlScanner() {
            boolean list;

            @Override
            void begin(String name, XMLStreamReader e) throws IOException {
                if (!PRESENTATION_NS.equals(e.getNamespaceURI())) return;
                if (name.equals("sldIdLst")) list = true;
                if (!list || !name.equals("sldId")) return;
                String path = links.target(e);
                if (path == null
                        || !path.matches(SLIDE)
                        || !seen.add(path)
                        || zip.getEntry(path) == null) throw new IOException();
                slides.add(path);
            }

            @Override
            void end(String name) {
                if (name.equals("sldIdLst")) list = false;
            }
        }.scan(zip, PRESENTATION);
        if (slides.isEmpty()) throw new IOException();
        return slides;
    }

    private static int number(String slide) {
        return Integer.parseInt(slide.replaceAll("\\D", ""));
    }
}
