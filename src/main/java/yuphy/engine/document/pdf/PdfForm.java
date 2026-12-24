// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDNonTerminalField;
import org.apache.pdfbox.pdmodel.interactive.form.PDVariableText;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The form of a PDF. */
final class PdfForm {
    private static final List<String> YES = List.of("true", "yes", "on", "1", "x", "да");
    private static final Pattern FONT_SIZE = Pattern.compile("([\\d.]+)\\s+Tf");

    private final PDAcroForm form;

    /** The fonts of a form rarely know Russian letters. */
    private final String font;

    PdfForm(PDDocument document) throws IOException {
        form = document.getDocumentCatalog().getAcroForm();
        if (form == null) throw new IOException("this PDF has no form to fill in");
        PDResources resources = form.getDefaultResources();
        if (resources == null) form.setDefaultResources(resources = new PDResources());
        font = resources.add(PdfFonts.whole(document)).getName();
    }

    /** Names, kinds and values of the fields, a line for each; empty without a form. */
    static String describe(PDDocument document) {
        PDAcroForm form = document.getDocumentCatalog().getAcroForm();
        StringBuilder out = new StringBuilder();
        for (PDField f : fields(form))
            out.append(f.getFullyQualifiedName())
                    .append(" (")
                    .append(kind(f))
                    .append(") = ")
                    .append(f.getValueAsString())
                    .append('\n');
        return out.toString();
    }

    /** Fields that hold a value and not other fields. */
    private static List<PDField> fields(PDAcroForm form) {
        List<PDField> out = new ArrayList<>();
        if (form != null)
            for (PDField f : form.getFieldTree())
                if (!(f instanceof PDNonTerminalField)) out.add(f);
        return out;
    }

    private static String kind(PDField f) {
        if (f instanceof PDCheckBox box)
            return "check box, turned on by \"" + box.getOnValue() + "\"";
        if (f.getFieldType() == null) return "field";
        return switch (f.getFieldType()) {
            case "Tx" -> "text";
            case "Ch" -> "choice";
            case "Btn" -> "button";
            default -> f.getFieldType();
        };
    }

    void fill(Map<String, String> values) throws IOException {
        for (Map.Entry<String, String> e : values.entrySet()) {
            String value = e.getValue();
            switch (field(e.getKey())) {
                case PDCheckBox box -> check(box, value);
                case PDVariableText text -> {
                    useOwnFont(text);
                    text.setValue(value);
                }
                case PDField other -> other.setValue(value);
            }
        }
    }

    private PDField field(String name) throws IOException {
        PDField f = form.getField(name);
        if (f != null) return f;
        List<String> known = fields(form).stream().map(PDField::getFullyQualifiedName).toList();
        throw new IOException(
                "There is no field \"%s\". The fields are: %s."
                        .formatted(name, String.join(", ", known)));
    }

    private static void check(PDCheckBox box, String value) throws IOException {
        boolean on = YES.contains(value.toLowerCase(Locale.ROOT)) || value.equals(box.getOnValue());
        if (on) box.check();
        else box.unCheck();
    }

    private void useOwnFont(PDVariableText text) {
        String look = text.getDefaultAppearance() == null ? "" : text.getDefaultAppearance();
        Matcher size = FONT_SIZE.matcher(look);
        text.setDefaultAppearance(
                "/" + font + " " + (size.find() ? size.group(1) : "0") + " Tf 0 g");
    }
}
