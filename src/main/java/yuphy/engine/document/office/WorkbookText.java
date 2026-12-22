package yuphy.engine.document.office;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import javax.xml.stream.XMLStreamReader;

/** Text of a workbook: a line for every row, with its number, and tabs between cells. */
final class WorkbookText {
    private static final String BOOK = "xl/workbook.xml";

    /** The letters of the columns above a sheet. */
    private static final int MAX_LETTERS = 200;

    private WorkbookText() {}

    static String of(ZipFile zip) throws IOException {
        SharedStrings strings = new SharedStrings();
        strings.scan(zip, "xl/sharedStrings.xml");
        DateStyles dates = new DateStyles();
        dates.scan(zip, "xl/styles.xml");
        StringBuilder out = new StringBuilder();
        for (Place sheet : sheets(zip)) {
            if (zip.getEntry(sheet.part) == null) continue;
            int left = OfficeText.MAX_TEXT - out.length();
            SheetText text = new SheetText(strings.all, dates.styles, left);
            text.scan(zip, sheet.part);
            out.append("=== Sheet: ").append(sheet.name).append(" ===\n");
            // together with the number of the row a letter names a cell
            for (int i = 1; i <= Math.min(text.width(), MAX_LETTERS); i++)
                out.append('\t').append(Columns.name(i));
            out.append(text.width() > 0 ? "\n" : "(empty)\n").append(text.rows()).append('\n');
            if (out.length() > OfficeText.MAX_TEXT) break;
        }
        return out.toString();
    }

    private record Place(String name, String part) {}

    private static List<Place> sheets(ZipFile zip) throws IOException {
        PartLinks links = PartLinks.of(zip, BOOK);
        List<Place> out = new ArrayList<>();
        new XmlScanner() {
            @Override
            void begin(String name, XMLStreamReader e) {
                String part = name.equals("sheet") ? links.target(e) : null;
                if (part != null) out.add(new Place(e.getAttributeValue(null, "name"), part));
            }
        }.scan(zip, BOOK);
        return out;
    }

    /** The text of most cells lives in a list of its own. */
    private static final class SharedStrings extends XmlScanner {
        final List<String> all = new ArrayList<>();
        private final StringBuilder one = new StringBuilder();

        /** How to read Japanese signs aloud: it is not a part of the text. */
        private boolean reading;

        private boolean letters;

        @Override
        void begin(String name, XMLStreamReader element) {
            switch (name) {
                case "si" -> one.setLength(0);
                case "rPh" -> reading = true;
                case "t" -> letters = true;
                default -> {}
            }
        }

        @Override
        void end(String name) {
            switch (name) {
                case "si" -> all.add(one.toString());
                case "rPh" -> reading = false;
                case "t" -> letters = false;
                default -> {}
            }
        }

        @Override
        void text(String s) {
            if (letters && !reading) one.append(s);
        }
    }

    /** Which styles of cells show a number as a date. */
    private static final class DateStyles extends XmlScanner {
        final List<Boolean> styles = new ArrayList<>();
        private final Map<Integer, Boolean> ownFormats = new HashMap<>();
        private boolean cells;

        @Override
        void begin(String name, XMLStreamReader e) {
            switch (name) {
                case "numFmt" ->
                        ownFormats.put(
                                Integer.parseInt(e.getAttributeValue(null, "numFmtId")),
                                isDate(CellStyle.bare(e.getAttributeValue(null, "formatCode"))));
                case "cellXfs" -> cells = true;
                case "xf" -> {
                    if (cells) styles.add(isDate(number(e.getAttributeValue(null, "numFmtId"))));
                }
                default -> {}
            }
        }

        @Override
        void end(String name) {
            if (name.equals("cellXfs")) cells = false;
        }

        private static boolean isDate(String pattern) {
            return pattern.contains("yy") || pattern.contains("d") && pattern.contains("m");
        }

        private boolean isDate(int format) {
            return format >= 14 && format <= 17
                    || format == 22
                    || ownFormats.getOrDefault(format, false);
        }

        private static int number(String id) {
            return id == null ? 0 : Integer.parseInt(id);
        }
    }
}
