// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import static yuphy.engine.document.office.TableRequest.*;

import java.io.IOException;
import java.util.*;

import javax.xml.stream.XMLStreamReader;

final class TableStyles extends XmlScanner {
    private final Map<Integer, String> custom = new HashMap<>();
    private final List<Style> styles = new ArrayList<>();
    private boolean cells;
    private int characters;

    record Style(String type, String code) {
        static final Style STANDARD = new Style("number", "");
    }

    Style get(int id) throws IOException {
        if (id == 0 && styles.isEmpty()) return Style.STANDARD;
        if (id < 0 || id >= styles.size()) throw invalid();
        var style = styles.get(id);
        if (style.type.equals("hidden")) throw hidden();
        return style;
    }

    @Override
    void begin(String name, XMLStreamReader e) throws IOException {
        if (!Xml.WORKBOOK.equals(e.getNamespaceURI())) return;
        if (name.equals("cellXfs")) cells = true;
        if (name.equals("numFmt")) {
            int id = Integer.parseInt(e.getAttributeValue(null, "numFmtId"));
            String code = e.getAttributeValue(null, "formatCode");
            if (code == null
                    || code.length() > 512
                    || (characters += code.length()) > 262144
                    || custom.size() >= 4096
                    || custom.put(id, code) != null) throw invalid();
        }
        if (cells && name.equals("xf")) {
            if (styles.size() >= 65536) throw tooLarge();
            String format = e.getAttributeValue(null, "numFmtId");
            int id = format == null ? 0 : Integer.parseInt(format);
            styles.add(classify(id));
        }
    }

    @Override
    void end(String name) {
        if (name.equals("cellXfs")) cells = false;
    }

    private Style classify(int id) throws IOException {
        if (id < 0 || id >= 164 && !custom.containsKey(id)) throw invalid();
        String pattern = custom.getOrDefault(id, "");
        if (pattern.contains(";;") || pattern.startsWith(";") || pattern.endsWith(";"))
            return new Style("hidden", "");
        String bare = CellStyle.bare(pattern);
        if (CellStyle.DAY.fits(id, bare) || id >= 27 && id <= 36 || id >= 50 && id <= 58)
            return new Style("date serial", "");
        if (CellStyle.PERCENT.fits(id, bare)) return new Style("percentage", "");
        if (id >= 5 && id <= 8
                || id >= 41 && id <= 44
                || id == 49
                || id >= 164 && !bare.matches("[#0., ]+")) return new Style("formatted", pattern);
        return new Style("number", pattern);
    }
}
