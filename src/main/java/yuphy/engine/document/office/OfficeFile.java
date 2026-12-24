// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.office;

import org.w3c.dom.Document;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** The parts of a Word, Excel or PowerPoint file, which is a zip archive of XML. */
final class OfficeFile {
    private static final int MAX_PART = 300_000_000;
    private static final long MAX_TOTAL = 600_000_000L;

    private final Map<String, byte[]> parts = new LinkedHashMap<>();

    /** Reads a file with everything it has. */
    static OfficeFile of(byte[] zip) throws IOException {
        OfficeFile file = new OfficeFile();
        long total = 0;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                byte[] part = in.readNBytes(MAX_PART);
                total += part.length;
                if (total > MAX_TOTAL) throw new IOException("the document is too large");
                if (!e.isDirectory()) file.parts.put(e.getName(), part);
            }
        }
        return file;
    }

    byte[] zip() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> part : parts.entrySet()) {
                z.putNextEntry(new ZipEntry(part.getKey()));
                z.write(part.getValue());
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    List<String> names() {
        return List.copyOf(parts.keySet());
    }

    boolean has(String name) {
        return parts.containsKey(name);
    }

    byte[] bytes(String name) {
        return parts.get(name);
    }

    Document read(String name) throws IOException {
        if (!has(name)) throw new IOException("the file is damaged: it has no " + name);
        return Xml.parse(parts.get(name));
    }

    void put(String name, byte[] data) {
        parts.put(name, data);
    }

    void put(String name, String xml) {
        parts.put(name, Xml.bytes(xml));
    }

    void put(String name, Document xml) throws IOException {
        parts.put(name, Xml.bytes(xml));
    }

    /**
     * @return false when there was no such part
     */
    boolean remove(String name) {
        return parts.remove(name) != null;
    }

    /** The part that says what {@code name} refers to. */
    static String relationsOf(String name) {
        int cut = name.lastIndexOf('/') + 1;
        return name.substring(0, cut) + "_rels/" + name.substring(cut) + ".rels";
    }

    /** The full name of a part to which {@code from} refers. */
    static String resolve(String from, String target) {
        if (target.startsWith("/")) return target.substring(1);
        Deque<String> folders = new ArrayDeque<>(List.of(from.split("/")));
        folders.removeLast();
        for (String step : target.split("/")) {
            if (step.equals("..")) folders.pollLast();
            else if (!step.equals(".")) folders.addLast(step);
        }
        return String.join("/", folders);
    }
}
