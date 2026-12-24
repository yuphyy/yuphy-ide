// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import yuphy.engine.document.content.Markdown.Block;
import yuphy.engine.document.content.Markdown.Heading;
import yuphy.engine.document.content.Markdown.PageBreak;
import yuphy.engine.document.content.Markdown.Rule;
import yuphy.engine.document.content.MarkdownParser;
import yuphy.engine.document.content.Picture;
import yuphy.engine.document.content.Pictures;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Makes PowerPoint presentations. */
public final class SlidesWriter {
    static final String NAMESPACES =
            """
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"\
             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"\
             xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"\
            """;
    private static final String PRESENTATION = "ppt/presentation.xml",
            THEME = "ppt/theme/theme1.xml",
            MASTER = "ppt/slideMasters/slideMaster1.xml",
            TITLE_LAYOUT = "ppt/slideLayouts/slideLayout1.xml",
            CONTENT_LAYOUT = "ppt/slideLayouts/slideLayout2.xml";

    /** PowerPoint does not take smaller ids of slides. */
    private static final int FIRST_SLIDE_ID = 256;

    private final OfficeFile file = new OfficeFile();
    private final Pictures pictures;
    private final List<String> notes;
    private int stored;

    private SlidesWriter(Pictures pictures, List<String> notes) {
        this.pictures = pictures;
        this.notes = notes;
    }

    /**
     * Slides are separated by "---"; without such lines every heading of the first two levels
     * begins a slide.
     *
     * @param notes gets what did not find a place on the slides
     */
    public static byte[] create(String content, Pictures pictures, List<String> notes)
            throws IOException {
        List<List<Block>> slides = split(MarkdownParser.parseLines(content));
        if (slides.isEmpty())
            throw new IOException(
                    "There is nothing to put on slides. Begin every slide with a heading.");
        return new SlidesWriter(pictures, notes).write(slides);
    }

    private static List<List<Block>> split(List<Block> all) {
        boolean ruled = all.stream().anyMatch(SlidesWriter::isLine);
        List<List<Block>> slides = new ArrayList<>();
        List<Block> slide = new ArrayList<>();
        for (Block b : all) {
            if (isLine(b) || !ruled && b instanceof Heading h && h.level() <= 2) {
                if (!slide.isEmpty()) slides.add(slide);
                slide = new ArrayList<>();
            }
            if (!isLine(b)) slide.add(b);
        }
        if (!slide.isEmpty()) slides.add(slide);
        return slides;
    }

    private static boolean isLine(Block b) {
        return b instanceof Rule || b instanceof PageBreak;
    }

    private byte[] write(List<List<Block>> slides) throws IOException {
        file.put(ContentTypes.NAME, types(slides.size()));
        Relations root = new Relations();
        root.add("officeDocument", PRESENTATION);
        file.put("_rels/.rels", root.xml());
        presentation(slides.size());
        look();
        for (int i = 0; i < slides.size(); i++) slide(slides.get(i), i + 1);
        return file.zip();
    }

    private static String slideName(int number) {
        return "ppt/slides/slide" + number + ".xml";
    }

    private static String types(int slides) {
        ContentTypes types = new ContentTypes().withPictures();
        types.part(PRESENTATION, "presentationml.presentation.main");
        types.part(MASTER, "presentationml.slideMaster");
        types.part(TITLE_LAYOUT, "presentationml.slideLayout");
        types.part(CONTENT_LAYOUT, "presentationml.slideLayout");
        types.part(THEME, "theme");
        for (int i = 1; i <= slides; i++) types.part(slideName(i), "presentationml.slide");
        return types.xml();
    }

    private void presentation(int slides) {
        Relations relations = new Relations();
        String master = relations.add("slideMaster", "slideMasters/slideMaster1.xml");
        relations.add("theme", "theme/theme1.xml");
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < slides; i++)
            ids.append(
                    "<p:sldId id=\"%s\" r:id=\"%s\"/>"
                            .formatted(
                                    FIRST_SLIDE_ID + i,
                                    relations.add("slide", "slides/slide" + (i + 1) + ".xml")));
        file.put(
                PRESENTATION,
                """
                <p:presentation %s>\
                <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="%s"/></p:sldMasterIdLst>\
                <p:sldIdLst>%s</p:sldIdLst>\
                <p:sldSz cx="%s" cy="%s"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>\
                """
                        .formatted(NAMESPACES, master, ids, SlideWriter.WIDTH, SlideWriter.HEIGHT));
        file.put(OfficeFile.relationsOf(PRESENTATION), relations.xml());
    }

    /** Colors, fonts and the two layouts: they are the same in every presentation. */
    private void look() throws IOException {
        file.put(THEME, Xml.resource("slides/theme.xml"));
        file.put(MASTER, Xml.resource("slides/master.xml"));
        Relations ofMaster = new Relations();
        ofMaster.add("slideLayout", "../slideLayouts/slideLayout1.xml");
        ofMaster.add("slideLayout", "../slideLayouts/slideLayout2.xml");
        ofMaster.add("theme", "../theme/theme1.xml");
        file.put(OfficeFile.relationsOf(MASTER), ofMaster.xml());
        file.put(TITLE_LAYOUT, Xml.resource("slides/title-layout.xml"));
        file.put(CONTENT_LAYOUT, Xml.resource("slides/content-layout.xml"));
        Relations ofLayout = new Relations();
        ofLayout.add("slideMaster", "../slideMasters/slideMaster1.xml");
        file.put(OfficeFile.relationsOf(TITLE_LAYOUT), ofLayout.xml());
        file.put(OfficeFile.relationsOf(CONTENT_LAYOUT), ofLayout.xml());
    }

    private void slide(List<Block> blocks, int number) {
        boolean title = number == 1 && isTitlePage(blocks);
        Relations relations = new Relations();
        relations.add("slideLayout", "../slideLayouts/slideLayout" + (title ? 1 : 2) + ".xml");
        SlideWriter slide = new SlideWriter(number, relations, pictures, this::store, notes);
        file.put(
                slideName(number),
                """
                <p:sld %s><p:cSld><p:spTree>\
                <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>\
                <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/>\
                <a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>\
                %s</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>\
                """
                        .formatted(
                                NAMESPACES,
                                title ? slide.titlePage(blocks) : slide.content(blocks)));
        file.put(OfficeFile.relationsOf(slideName(number)), relations.xml());
    }

    /** The first slide has only a heading and a couple of short lines. */
    private static boolean isTitlePage(List<Block> slide) {
        return slide.size() <= 4
                && slide.get(0) instanceof Heading
                && slide.stream().allMatch(SlideWriter::isLineOfText);
    }

    /**
     * @return where the picture lies, seen from a slide
     */
    private String store(Picture p) {
        String name = "media/image" + ++stored + "." + p.type();
        file.put("ppt/" + name, p.data());
        return "../" + name;
    }
}
