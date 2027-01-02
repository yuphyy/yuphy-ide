// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.document.office.OfficeExcerpt;
import yuphy.engine.llm.MaterialRoute.*;

import java.io.IOException;
import java.util.Set;

/** Only the pinned body or one explicitly selected embedded picture can cross this boundary. */
public final class OfficeRead {
    private OfficeRead() {}

    public static boolean supported(String name) {
        return Set.of("docx", "docm", "pptx", "pptm").contains(Documents.extension(name));
    }

    public static OfficeExcerpt.Picture visit(
            SourceRef source,
            Selection selection,
            Part part,
            int picture,
            Cancel cancel,
            OfficeExcerpt.Sink sink)
            throws IOException {
        boolean slides = Documents.extension(source.name()).startsWith("ppt");
        if (!supported(source.name())
                || source.origin() == SourceRef.Origin.PROFILE
                || !source.owner().recipient().equals(selection.recipient().connection())
                || !source.address().equals(part.source())
                || !selection.permits(part)
                || part.hidden()
                || part.location() != (slides ? Location.SLIDE : Location.PARAGRAPH)
                || part.start() < 1
                || part.end() > Integer.MAX_VALUE
                || picture < 0
                || !part.label().equals(picture == 0 ? "text" : "image-" + picture)
                || picture > 0 && part.start() != part.end()) throw SourceRef.denied();
        source.verify();
        OfficeExcerpt.Picture result;
        try {
            result =
                    OfficeExcerpt.read(
                            source.target(),
                            slides,
                            (int) part.start(),
                            (int) part.end(),
                            picture,
                            () -> {
                                cancel.check();
                                return selection.permits(part);
                            },
                            block -> {
                                cancel.check();
                                if (!selection.permits(part)) throw SourceRef.denied();
                                sink.accept(block);
                            });
        } catch (IOException | RuntimeException failure) {
            cancel.check();
            if (!selection.permits(part)) throw SourceRef.denied();
            source.verify();
            throw new IOException(
                    picture > 0
                            ? Lang.t(
                                    "Check the document and picture number. Only embedded PNG and"
                                            + " JPEG are supported.",
                                    "Проверьте документ и номер рисунка. Поддерживаются только"
                                            + " встроенные PNG и JPEG.")
                            : Lang.t(
                                    "Check the range and file. Protected, oversized or damaged"
                                            + " documents cannot be read.",
                                    "Проверьте диапазон и файл. Защищённые, слишком большие или"
                                            + " повреждённые документы недоступны."));
        }
        cancel.check();
        if (!selection.permits(part)) throw SourceRef.denied();
        source.pin(cancel);
        return result;
    }
}
