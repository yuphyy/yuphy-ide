// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.document.Documents;
import yuphy.engine.document.office.OfficeExcerpt;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.OfficeRead;
import yuphy.engine.material.SourceRef;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Set;
import java.util.function.BooleanSupplier;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Use the same evidence ranking and disclosure budget as line and PDF excerpts. */
final class OfficeAnalysis {
    private final StringBuilder text = new StringBuilder();
    private final java.util.regex.Matcher control =
            java.util.regex.Pattern.compile("\\p{Cntrl}").matcher("");
    private final EvidenceSearch search;
    private final Cancel cancel;
    private final long limit;
    private int previous;
    private int preferred;

    private static int reference(boolean slides, String question) {
        String unit =
                slides ? Lang.both("slide", "слайд[а-я]*") : Lang.both("paragraph", "абзац[а-я]*");
        var match =
                java.util.regex.Pattern.compile(
                                "(?iu)(?<!\\p{L})(?:"
                                        + unit.replace('\u0001', '|')
                                        + ")\\s*#?\\s*(\\d{1,8})(?!\\d)")
                        .matcher(question);
        if (!match.find()) return 0;
        int number = Integer.parseInt(match.group(1));
        return match.find() ? 0 : number;
    }

    private String heading = "";
    private boolean over;

    private OfficeAnalysis(EvidenceSearch search, Cancel cancel, long limit) {
        this.search = search;
        this.cancel = cancel;
        this.limit = limit;
    }

    static AnalysisSource prepare(
            SourceRef source,
            ProviderProfile profile,
            Mode requested,
            String question,
            int first,
            int last,
            int picture,
            BooleanSupplier current,
            Cancel cancel,
            EvidencePlan plan)
            throws IOException {
        if (requested == Mode.NATIVE)
            throw new IOException(
                    Lang.t(
                            "Office originals cannot be shared. Choose Auto or Assisted.",
                            "Оригинал Office не передаётся. Выберите Auto или Assisted."));
        boolean slides = Documents.extension(source.name()).startsWith("ppt");
        var format = plan.officeFormat(requested);
        if (picture < 0)
            throw new IOException(
                    Lang.t("Enter a positive picture number.", "Введите номер рисунка от 1."));
        boolean visual = picture > 0;
        if (visual && (first == 0 || first != last))
            throw new IOException(
                    Lang.t(
                            "Select one paragraph or slide for the picture.",
                            "Для рисунка выберите один абзац или слайд."));
        if (visual
                && (requested == Mode.ASSISTED
                        || !profile.supports(Feature.VISION)
                        || plan.resolve(requested) != EvidencePlan.Format.FREE))
            throw new IOException(
                    Lang.t(
                            "For a picture use Vision, Auto or Hybrid and a free answer.",
                            "Для рисунка нужны Vision, Auto или Hybrid и свободный ответ."));
        if (!visual && AnalysisIntent.of(question).visual())
            throw new IOException(
                    Lang.t(
                            "Text cannot verify graphics. Select a picture or ask about text.",
                            "По тексту нельзя проверить графику. Выберите рисунок или спросите о"
                                    + " тексте."));
        var part =
                new Part(
                        source.address(),
                        slides ? Location.SLIDE : Location.PARAGRAPH,
                        visual ? "image-" + picture : "text",
                        first == 0 ? 1 : first,
                        last == 0 ? Integer.MAX_VALUE : last,
                        false);
        var selection =
                new Selection(
                        profile.identity(),
                        source.address(),
                        Set.of(part),
                        Set.of(part),
                        false,
                        current);
        Mode mode =
                requested == Mode.AUTO
                        ? (visual || format == EvidencePlan.Format.FREE
                                ? Mode.HYBRID
                                : Mode.ASSISTED)
                        : requested;
        return MaterialWork.run(
                cancel,
                0,
                () -> {
                    var pass =
                            new OfficeAnalysis(
                                    format == EvidencePlan.Format.FREE || visual
                                            ? null
                                            : plan.search(format),
                                    cancel,
                                    mode == Mode.ASSISTED ? 65536 : profile.contextTokens() * 8L);
                    pass.preferred = reference(slides, question);
                    var image =
                            OfficeRead.visit(source, selection, part, picture, cancel, pass::block);
                    String position =
                            slides ? Lang.t("Slide ", "Слайд ") : Lang.t("Paragraph ", "Абзац ");
                    if (visual)
                        return picture(
                                source,
                                profile,
                                requested,
                                selection,
                                part,
                                slides,
                                position + first + Lang.t(" · picture ", " · рисунок ") + picture,
                                image,
                                cancel);
                    if (pass.over) throw AnalysisSource.narrow();
                    if (pass.previous == 0)
                        throw new IOException(
                                Lang.t(
                                        "No readable text here. Select another range or a picture.",
                                        "Здесь нет доступного текста. Выберите другой диапазон или"
                                                + " рисунок."));
                    var evidence = pass.search == null ? null : plan.finish(pass.search, false);
                    String address =
                            first == 0
                                    ? (slides
                                            ? Lang.t("Slides", "Слайды")
                                            : Lang.t("Document body", "Текст документа"))
                                    : position + first + (last == first ? "" : "–" + last);
                    String notice =
                            Lang.t(
                                    "Text only · graphics not checked",
                                    "Только текст · рисунки не проверялись");
                    var prepared =
                            new AnalysisSource(
                                    source,
                                    selection,
                                    part,
                                    requested,
                                    mode,
                                    evidence == null ? pass.text.toString() : evidence.data(),
                                    address + " · " + notice,
                                    slides
                                            ? Lang.t(
                                                    "Without speaker notes",
                                                    "Без заметок докладчика")
                                            : Lang.t(
                                                    "Without notes or page numbers",
                                                    "Без примечаний и номеров страниц"),
                                    true,
                                    false,
                                    slides ? Feature.SLIDES : Feature.WORD,
                                    profile,
                                    null);
                    prepared.evidence = evidence;
                    return prepared;
                });
    }

    private void block(OfficeExcerpt.Block block) {
        if (over) return;
        boolean slide = block.slide() > 0;
        int group = slide ? block.slide() : block.section();
        boolean boundary = previous != group;
        if (boundary) heading = "";
        previous = group;
        String value = control.reset(block.value()).replaceAll(" ");
        if (block.heading() && !slide)
            heading = " «" + value.substring(0, Math.min(80, value.length())) + "»";
        String address =
                (slide ? Lang.t("Slide ", "Слайд ") : Lang.t("Section ", "Раздел "))
                        + group
                        + heading
                        + Lang.t(" · paragraph ", " · абзац ")
                        + block.paragraph();
        if (block.table() > 0)
            address +=
                    Lang.t(" · table ", " · таблица ")
                            + block.table()
                            + Lang.t(", row ", ", строка ")
                            + block.row()
                            + Lang.t(", cell ", ", ячейка ")
                            + block.cell();
        if (search != null) {
            search.office(
                    address,
                    value,
                    boundary,
                    (slide ? group : block.paragraph()) == preferred,
                    cancel);
        } else {
            text.append(address).append(" · ").append(value).append('\n');
            over = text.length() > limit || !AnalysisWindow.space(text.length() * 2L);
        }
    }

    private static AnalysisSource picture(
            SourceRef source,
            ProviderProfile profile,
            Mode requested,
            Selection selection,
            Part part,
            boolean slides,
            String address,
            OfficeExcerpt.Picture data,
            Cancel cancel)
            throws IOException {
        if (!AnalysisWindow.space(data.bytes().length * 2L)) throw AnalysisSource.narrow();
        var image = AnalysisPicture.preview(data.bytes(), data.format(), cancel);
        // Do not transmit original metadata, trailing data or pixels outside the preview raster.
        var clean =
                new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = clean.createGraphics();
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0, 0, clean.getWidth(), clean.getHeight());
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        var out = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(out)) {
            if (!ImageIO.write(clean, "png", stream)) throw SourceRef.denied();
        }
        cancel.check();
        var prepared =
                new AnalysisSource(
                        source,
                        selection,
                        part,
                        requested,
                        Mode.HYBRID,
                        "data:image/png;base64,"
                                + Base64.getEncoder().encodeToString(out.toByteArray()),
                        address,
                        Lang.t(
                                "Only this embedded picture, including cropped areas",
                                "Только этот встроенный рисунок, включая обрезанные края"),
                        true,
                        false,
                        slides ? Feature.SLIDE_GRAPHICS : Feature.WORD_GRAPHICS,
                        profile,
                        null);
        prepared.picture = clean;
        return prepared;
    }
}
