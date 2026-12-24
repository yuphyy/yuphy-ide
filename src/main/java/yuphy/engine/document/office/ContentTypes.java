// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

/** The part of a new file that tells what every other part is. */
final class ContentTypes {
    static final String NAME = "[Content_Types].xml";
    private static final String OFFICE = "application/vnd.openxmlformats-officedocument.";

    private final StringBuilder list = new StringBuilder();

    ContentTypes() {
        extension("rels", "application/vnd.openxmlformats-package.relationships+xml");
        extension("xml", "application/xml");
    }

    ContentTypes withPictures() {
        extension("png", "image/png");
        extension("jpeg", "image/jpeg");
        return this;
    }

    private void extension(String name, String type) {
        list.append("<Default Extension=\"%s\" ContentType=\"%s\"/>".formatted(name, type));
    }

    /**
     * @param type for example "wordprocessingml.styles"
     */
    void part(String name, String type) {
        list.append(
                "<Override PartName=\"/%s\" ContentType=\"%s%s+xml\"/>"
                        .formatted(name, OFFICE, type));
    }

    String xml() {
        return "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + list
                + "</Types>";
    }
}
