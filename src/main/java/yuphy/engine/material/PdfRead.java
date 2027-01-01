// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.document.Documents;
import yuphy.engine.document.pdf.PdfPass;
import yuphy.engine.llm.MaterialRoute.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Page grants apply only to this pass. No page is prefetched while the consumer is deciding. */
public final class PdfRead {
    public interface Sink {
        boolean text(int number, String block, boolean last, boolean masked) throws IOException;

        void picture(int number, BufferedImage image) throws IOException;
    }

    private PdfRead() {}

    public static int visit(
            SourceRef source,
            Selection selection,
            List<Part> requested,
            int image,
            Cancel cancel,
            Sink sink)
            throws IOException {
        var parts = List.copyOf(requested);
        if (parts.isEmpty()
                || source.origin() == SourceRef.Origin.PROFILE
                || !Documents.extension(source.name()).equals("pdf")
                || !source.owner().recipient().equals(selection.recipient().connection())
                || !source.address().equals(selection.source())) throw SourceRef.denied();
        for (var part : parts) {
            boolean visual = part.start() <= image && part.end() >= image;
            if (part.location() != Location.PAGE
                    || !selection.permits(part)
                    || part.start() < 1
                    || part.end() > Integer.MAX_VALUE
                    || (visual
                            ? part.start() != part.end() || !"image".equals(part.label())
                            : !"text".equals(part.label()))) throw SourceRef.denied();
        }
        if (image != 0 && parts.stream().noneMatch(p -> image >= p.start() && image <= p.end()))
            throw SourceRef.denied();
        return MaterialWork.run(
                cancel,
                0,
                () -> {
                    require(source, selection.current(), cancel);
                    int count;
                    try (var reservation = new MaterialWork().reserve(PdfPass.SCRATCH);
                            var pass = open(source, cancel)) {
                        count = pass.count();
                        var mask = new Secrecy.Masker();
                        int previous = 0;
                        for (Part part : parts) {
                            if (part.start() <= previous
                                    || part.start() > count
                                    || part.end() > count && part.end() != Integer.MAX_VALUE)
                                throw range();
                            previous = (int) Math.min(count, part.end());
                        }
                        outer:
                        for (Part part : parts) {
                            for (int number = (int) part.start();
                                    number <= Math.min(count, part.end());
                                    number++) {
                                require(source, selection.current(), cancel);
                                if (number == image) {
                                    String layer = extract(pass, number, cancel);
                                    if (!layer.equals(mask.mask(layer)))
                                        throw new IOException(
                                                Lang.t(
                                                                "Sensitive text detected. Cannot"
                                                                    + " send an image of PDF page ",
                                                                "Обнаружены конфиденциальные"
                                                                    + " данные. Нельзя передать"
                                                                    + " изображение страницы PDF ")
                                                        + number);
                                    require(source, selection.current(), cancel);
                                    BufferedImage page = render(pass, number, cancel);
                                    require(source, selection.current(), cancel);
                                    sink.picture(number, page);
                                } else {
                                    var raw = extract(pass, number, cancel);
                                    String safe = mask.mask(raw);
                                    int start = 0;
                                    do {
                                        require(source, selection.current(), cancel);
                                        int end = ContentRows.blockEnd(safe, start);
                                        if (!sink.text(
                                                number,
                                                safe.substring(start, end),
                                                end == safe.length(),
                                                !raw.equals(safe))) break outer;
                                        start = end;
                                    } while (start < safe.length());
                                }
                            }
                        }
                    }
                    require(source, selection.current(), cancel);
                    source.pin(cancel);
                    return count;
                });
    }

    private static void require(SourceRef file, BooleanSupplier allowed, Cancel cancel)
            throws IOException {
        cancel.check();
        if (!allowed.getAsBoolean()) throw SourceRef.denied();
        file.verify();
    }

    private static IOException range() {
        return new IOException(
                Lang.t("Check the PDF page numbers.", "Проверьте номера страниц PDF."));
    }

    static int checkOriginal(ReadRequest request) throws IOException {
        try (var reservation = new MaterialWork().reserve(PdfPass.SCRATCH);
                var pass = open(request.source(), request.cancel())) {
            var mask = new Secrecy.Masker();
            request.check();
            String fields = pass.fields();
            if (!fields.equals(mask.mask(fields))) throw SourceRef.denied();
            for (int page = 1; page <= pass.count(); page++) {
                request.check();
                String raw = extract(pass, page, request.cancel());
                if (!raw.equals(mask.mask(raw))) throw SourceRef.denied();
            }
            request.check();
            request.source().pin(request.cancel());
            return pass.count();
        }
    }

    private static PdfPass open(SourceRef file, Cancel cancel) throws IOException {
        try {
            return new PdfPass(file.target(), cancel);
        } catch (IOException | RuntimeException bad) {
            cancel.check();
            throw new IOException(
                    Lang.t(
                            "Cannot read this PDF. Check the format, password and copying rights.",
                            "Не удалось прочитать PDF. Проверьте формат, пароль и разрешение на"
                                    + " копирование."));
        }
    }

    private static BufferedImage render(PdfPass pass, int number, Cancel cancel)
            throws IOException {
        try {
            return pass.picture(number);
        } catch (IOException | RuntimeException bad) {
            cancel.check();
            throw new IOException(
                    Lang.t(
                                    "Cannot safely render PDF page ",
                                    "Не удалось безопасно отрисовать страницу PDF ")
                            + number);
        }
    }

    private static String extract(PdfPass pass, int number, Cancel cancel) throws IOException {
        try {
            return pass.text(number);
        } catch (IOException | RuntimeException bad) {
            cancel.check();
            throw new IOException(
                    Lang.t(
                                    "Cannot extract PDF text within limits on page ",
                                    "Не удалось извлечь текст PDF в пределах лимита на странице ")
                            + number);
        }
    }
}
