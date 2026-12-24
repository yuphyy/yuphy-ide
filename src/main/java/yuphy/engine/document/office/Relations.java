// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

/** What a part of a new file refers to: other parts, pictures, pages of the internet. */
final class Relations {
    private final StringBuilder list = new StringBuilder();
    private int count;

    /**
     * @return the id by which the part names it
     */
    String add(String type, String target) {
        return add(type, target, "");
    }

    /** A link to a page outside the file. */
    String addLink(String address) {
        return add("hyperlink", address, " TargetMode=\"External\"");
    }

    private String add(String type, String target, String mode) {
        String id = "rId" + ++count;
        list.append(
                "<Relationship Id=\"%s\" Type=\"%s/%s\" Target=\"%s\"%s/>"
                        .formatted(id, Xml.RELATIONSHIPS, type, Xml.escape(target), mode));
        return id;
    }

    String xml() {
        return "<Relationships xmlns=\"" + Xml.PACKAGE + "\">" + list + "</Relationships>";
    }
}
