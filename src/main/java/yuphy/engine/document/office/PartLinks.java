// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/** Which other parts of a file a part refers to. */
final class PartLinks {
    private final Map<String, String> names = new LinkedHashMap<>();

    static PartLinks of(ZipFile zip, String part) throws IOException {
        return of(zip, part, null);
    }

    static PartLinks of(ZipFile zip, String part, String type) throws IOException {
        PartLinks links = new PartLinks();
        var seen = new java.util.HashSet<String>();
        new XmlScanner() {
            @Override
            void begin(String name, XMLStreamReader e) throws IOException {
                if (type != null) {
                    if (!name.equals("Relationship") || !Xml.PACKAGE.equals(e.getNamespaceURI()))
                        return;
                    String id = e.getAttributeValue(null, "Id");
                    if (id == null
                            || id.isBlank()
                            || id.length() > 256
                            || !seen.add(id)
                            || seen.size() > 16384) throw new IOException();
                    String mode = e.getAttributeValue(null, "TargetMode");
                    if (mode != null && !"Internal".equals(mode)
                            || !(Xml.RELATIONSHIPS + "/" + type)
                                    .equals(e.getAttributeValue(null, "Type"))) return;
                    String location = e.getAttributeValue(null, "Target");
                    if (location == null
                            || location.length() > 1024
                            || location.contains("//")
                            || location.contains("\\")
                            || location.contains(":")
                            || location.contains("%")
                            || location.contains("?")
                            || location.contains("#")) return;
                    int depth = location.startsWith("/") ? 0 : part.split("/").length - 1;
                    for (var step : location.split("/")) {
                        if (step.equals("..")) {
                            if (--depth < 0) return;
                        } else if (!step.isEmpty() && !step.equals(".")) depth++;
                    }
                    links.names.put(id, OfficeFile.resolve(part, location));
                    return;
                }
                if (!name.equals("Relationship")
                        || "External".equals(e.getAttributeValue(null, "TargetMode"))) return;
                String target = String.valueOf(e.getAttributeValue(null, "Target"));
                links.names.put(e.getAttributeValue(null, "Id"), OfficeFile.resolve(part, target));
            }
        }.scan(zip, OfficeFile.relationsOf(part));
        return links;
    }

    /** The full name of the part an element refers to with its "r:id"; null when there is none. */
    String target(XMLStreamReader element) {
        return names.get(element.getAttributeValue(Xml.RELATIONSHIPS, "id"));
    }

    Collection<String> all() {
        return names.values();
    }

    String target(String id) {
        return names.get(id);
    }
}
