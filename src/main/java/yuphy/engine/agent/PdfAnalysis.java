// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.material.PdfRead;
import yuphy.engine.material.SourceRef;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Only the selected image is rendered. Text lookups rank pages as they arrive. */
final class PdfAnalysis implements PdfRead.Sink {
    private final EvidenceSearch search;
    private final Cancel cancel;
    private final long limit;
    private final StringBuilder text = new StringBuilder(), page = new StringBuilder();
    private final List<Integer> gaps = new ArrayList<>(), sent = new ArrayList<>();
    private int gapCount, used, visited;
    private boolean incomplete;
    private BufferedImage picture;
    private String data = "";

    record Data(
            String question,
            java.util.concurrent.atomic.AtomicBoolean bound,
            String text,
            String image,
            BufferedImage preview,
            List<Integer> pages,
            int visual,
            String address,
            String reason,
            boolean partial,
            EvidencePlan.Selection selection) {}

    private PdfAnalysis(EvidenceSearch search, long limit, Cancel cancel) {
        this.search = search;
        this.limit = limit;
        this.cancel = cancel;
    }

    static AnalysisSource prepare(
            SourceRef file,
            ProviderProfile profile,
            Mode mode,
            String question,
            String range,
            int image,
            BooleanSupplier current,
            Cancel cancel,
            EvidencePlan plan)
            throws IOException {
        var intent = AnalysisIntent.of(question);
        var format = plan.pdfFormat(mode);
        boolean search = format != EvidencePlan.Format.FREE;
        if (!search
                && range.isBlank()
                && image == 0
                && (mode == Mode.NATIVE
                        || mode == Mode.AUTO && (intent.visual() || intent.complete()))
                && OriginalPdf.supported(profile, intent.visual())
                && OriginalPdf.fits(file, profile))
            return OriginalPdf.read(file, profile, mode, question, current, cancel);
        if (mode == Mode.NATIVE && OriginalPdf.supported(profile, intent.visual()))
            throw new IOException(
                    Lang.t(
                            "Native needs a whole PDF that fits the budget. Choose Hybrid for"
                                    + " selected pages.",
                            "Для Native нужен целый PDF в пределах лимита. Для отдельных страниц"
                                    + " выберите Hybrid."));
        var selection = PdfSelection.choose(file, profile, mode, question, range, image, current);
        if (search && (selection.image() != 0 || mode == Mode.HYBRID))
            throw new IOException(
                    Lang.t(
                            "Use a free answer for a diagram or Hybrid.",
                            "Для схемы или Hybrid выберите свободный ответ."));
        Mode actual =
                mode == Mode.AUTO
                        ? (search
                                        || (selection.image() == 0
                                                && !intent.complete()
                                                && !intent.compute()
                                                && selection.all())
                                ? Mode.ASSISTED
                                : Mode.HYBRID)
                        : mode;
        long limit = actual == Mode.ASSISTED ? EvidencePlan.EXCERPTS : profile.contextTokens() * 8L;
        var collector = new PdfAnalysis(search ? plan.search(format) : null, limit, cancel);
        int count =
                PdfRead.visit(
                        file,
                        selection.grant(),
                        selection.parts(),
                        selection.image(),
                        cancel,
                        collector);
        return new AnalysisSource(
                file,
                selection.grant(),
                mode,
                actual,
                profile,
                collector.result(question, plan, selection, count));
    }

    @Override
    public boolean text(int number, String block, boolean last, boolean masked) throws IOException {
        page.append(block);
        if (!last) return true;
        cancel.check();
        visited++;
        String value = page.toString();
        page.setLength(0);
        if (yuphy.engine.document.pdf.PdfDocuments.sparse(value)) {
            gapCount++;
            if (gaps.size() < 12) gaps.add(number);
            if (value.isBlank()) return true;
        }
        incomplete |= masked;
        if (search != null) {
            search.page(number, value, cancel);
            return true;
        }
        String label = "=== Page " + number + " ===\n";
        String content =
                label
                        + value.replaceAll("(?m)^(=== (?:Page [0-9]+|Form fields) ===)", "> $1")
                        + "\n\n";
        int bytes = content.getBytes(StandardCharsets.UTF_8).length;
        if ((long) used + bytes > limit || !AnalysisWindow.space((long) used + bytes)) {
            if (used == 0 || picture != null) throw AnalysisSource.narrow();
            incomplete = true;
            return false;
        }
        text.append(content);
        used += bytes;
        sent.add(number);
        return true;
    }

    @Override
    public void picture(int number, BufferedImage raster) throws IOException {
        cancel.check();
        visited++;
        try (var buffer = new ByteArrayOutputStream();
                var output = new MemoryCacheImageOutputStream(buffer)) {
            if (!ImageIO.write(raster, "PNG", output)) throw AnalysisSource.narrow();
            output.flush();
            cancel.check();
            if (!AnalysisWindow.space(buffer.size() * 2L)) throw AnalysisSource.narrow();
            data =
                    "data:image/png;base64,"
                            + Base64.getEncoder().encodeToString(buffer.toByteArray());
        }
        picture = raster;
    }

    private Data result(String question, EvidencePlan plan, PdfSelection choice, int count)
            throws IOException {
        if (choice.image() > 0 && (picture == null || gapCount > 0 || incomplete))
            throw new IOException(
                    Lang.t(
                            "Some required PDF pages have no usable text. Check the selection.",
                            "Не на всех нужных страницах PDF есть доступный текст. Проверьте"
                                    + " выбор."));
        if (visited == gapCount && text.isEmpty() && picture == null)
            throw new IOException(
                    Lang.t(
                            "No readable text on the selected pages. OCR is unavailable.",
                            "На выбранных страницах нет доступного текста. Распознавание"
                                    + " недоступно."));
        EvidencePlan.Selection excerpts = null;
        String contents = text.toString().strip();
        if (search != null) {
            excerpts = plan.finish(search, incomplete);
            contents = excerpts.data();
            for (var fragment : excerpts.fragments()) {
                int pageNumber = Integer.parseInt(fragment.line().substring(3));
                if (!sent.contains(pageNumber)) sent.add(pageNumber);
            }
        }
        String address = address(choice.image(), sent);
        String reason =
                picture == null
                        ? Lang.t("Text layer only", "Только текстовый слой")
                        : Lang.t(
                                "Page image and selected text. Check the interpretation.",
                                "Изображение страницы и выбранный текст. Проверьте интерпретацию.");
        reason += Lang.t(" · Pages checked ", " · Проверено страниц ") + visited + " / " + count;
        if (gapCount > 0)
            reason +=
                    Lang.t(" · Insufficient text on ", " · Мало текста на ")
                            + gapCount
                            + Lang.t(" page(s) · ", " стр. · ")
                            + gaps
                            + (gapCount > gaps.size() ? "…" : "");
        return new Data(
                question,
                new java.util.concurrent.atomic.AtomicBoolean(),
                contents,
                data,
                picture,
                List.copyOf(sent),
                choice.image(),
                address,
                reason,
                incomplete || gapCount > 0 || excerpts != null && excerpts.omitted(),
                excerpts);
    }

    static String address(int image, List<Integer> pages) {
        var parts = new ArrayList<String>();
        if (image > 0) parts.add(page(image) + Lang.t(" (full image)", " (вся страница)"));
        for (int i = 0; i < pages.size(); i++) {
            int start = pages.get(i);
            while (i + 1 < pages.size() && pages.get(i + 1) == pages.get(i) + 1) i++;
            int last = pages.get(i);
            parts.add(page(start) + (start == last ? "" : "–" + last));
        }
        return String.join(", ", parts);
    }

    static String page(int page) {
        return Lang.t("p. ", "стр. ") + page;
    }
}
