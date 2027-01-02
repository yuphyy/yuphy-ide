// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.document.Documents;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.OfficeRead;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** One pinned, explicitly selected representation. No path or cursor can be supplied by a model. */
public final class AnalysisSource {
    EvidencePlan.Selection evidence;
    yuphy.engine.document.office.TableResult calculation;
    String tableQuestion;

    EvidencePlan.Selection evidence() {
        return evidence;
    }

    String version() {
        return source.fingerprint();
    }

    private final SourceRef source;
    private final Selection selection;
    private final PdfAnalysis.Data pdf;
    private final String text, reason, address;
    private final Mode mode, requested;
    private final boolean partial, code, image;
    private final int bytes;
    java.awt.image.BufferedImage picture;

    AnalysisSource(
            SourceRef source,
            Selection selection,
            Mode requested,
            Mode mode,
            ProviderProfile profile,
            PdfAnalysis.Data data)
            throws IOException {
        this(
                source,
                selection,
                null,
                requested,
                mode,
                data.image().isEmpty() ? data.text() : data.image(),
                data.address(),
                data.reason(),
                data.partial(),
                false,
                Feature.PDF,
                profile,
                data);
        evidence = data.selection();
        picture = data.preview();
    }

    AnalysisSource(
            SourceRef source,
            Selection selection,
            Part part,
            Mode requested,
            Mode mode,
            String text,
            String address,
            String reason,
            boolean partial,
            boolean code,
            Feature input,
            ProviderProfile profile,
            PdfAnalysis.Data pdf)
            throws IOException {
        this.source = source;
        this.selection = selection;
        this.pdf = pdf;
        this.requested = requested;
        this.mode = mode;
        this.text = text;
        this.reason = reason;
        this.partial = partial;
        this.code = code;
        this.address = address;
        image =
                input == Feature.VISION
                        || input == Feature.WORD_GRAPHICS
                        || input == Feature.SLIDE_GRAPHICS
                        || pdf != null && pdf.preview() != null;
        bytes =
                (image || originalPdf() ? text.length() : 0)
                        + preview().getBytes(StandardCharsets.UTF_8).length;
        if (text.isBlank())
            throw new IOException(Lang.t("No readable data.", "Нет данных для чтения."));
        AnalysisRoute.check(
                profile, selection, part, requested, mode, input, image, address, partial, bytes,
                code, pdf);
    }

    boolean bind(String question) {
        if (tableQuestion != null) return tableQuestion.equals(question);
        return pdf == null
                || pdf.question().equals(question) && pdf.bound().compareAndSet(false, true);
    }

    public List<Integer> pages() {
        return pdf == null ? List.of() : pdf.pages();
    }

    public int visualPage() {
        return pdf == null ? 0 : pdf.visual();
    }

    public boolean current(Cancel cancel) {
        return selection.current().getAsBoolean() && !source.changedOnDisk(cancel);
    }

    public boolean matches(Path file) {
        return source.path().equals(file);
    }

    public Mode mode() {
        return mode;
    }

    public boolean partial() {
        return partial;
    }

    public boolean originalPdf() {
        return pdf != null && mode == Mode.NATIVE;
    }

    public boolean office() {
        return OfficeRead.supported(source.name());
    }

    public boolean image() {
        return image;
    }

    public boolean code() {
        return code;
    }

    public int bytes() {
        return bytes;
    }

    public String address() {
        return address;
    }

    public String reason() {
        return reason;
    }

    public String name() {
        return Secrecy.mask(source.name()).replaceAll("\\p{Cntrl}", "_");
    }

    public String preview() {
        return pdf != null ? pdf.text() : image ? "" : text;
    }

    public java.awt.image.BufferedImage picture() {
        return picture;
    }

    String data() {
        return text;
    }

    SourceRef.Owner owner() {
        return source.owner();
    }

    boolean valid(ProviderProfile profile, Mode choice, Cancel cancel) {
        return choice == requested
                && profile.identity().equals(selection.recipient())
                && selection.transferable().stream().allMatch(selection::permits)
                && !source.changedOnDisk(cancel);
    }

    public static AnalysisSource prepare(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            int first,
            int last,
            BooleanSupplier current,
            Cancel cancel)
            throws IOException {
        return prepare(
                root, file, owner, profile, mode, question, first, last, current, cancel, null);
    }

    public static AnalysisSource prepare(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            int first,
            int last,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp)
            throws IOException {
        return prepare(
                root,
                file,
                owner,
                profile,
                mode,
                question,
                first,
                last,
                current,
                cancel,
                stamp,
                new EvidencePlan(EvidencePlan.Format.AUTO, question, 1));
    }

    public static AnalysisSource prepare(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            int first,
            int last,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp,
            EvidencePlan plan)
            throws IOException {
        return prepare(
                root, file, owner, profile, mode, question, first, last, current, cancel, stamp,
                plan, 0);
    }

    public static AnalysisSource prepare(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            int first,
            int last,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp,
            EvidencePlan plan,
            int pictureNumber)
            throws IOException {
        boolean search = plan.resolve(mode) != EvidencePlan.Format.FREE;
        if (search && (mode == Mode.HYBRID || mode == Mode.NATIVE))
            throw new IOException(
                    Lang.t(
                            "Choose Assisted or Auto for excerpts.",
                            "Для выдержек выберите Assisted или Auto."));
        if (first < 0 || last < first || (first == 0 && last != 0)) throw SourceRef.denied();
        var source = AnalysisRoute.pin(root, file, owner, profile, current, cancel, stamp);
        String ext = Documents.extension(source.name());
        if (OfficeRead.supported(source.name()))
            return OfficeAnalysis.prepare(
                    source,
                    profile,
                    mode,
                    question,
                    first,
                    last,
                    pictureNumber,
                    current,
                    cancel,
                    plan);
        if (pictureNumber != 0) throw SourceRef.denied();
        if (ext.equals("pdf"))
            return PdfAnalysis.prepare(
                    source,
                    profile,
                    mode,
                    question,
                    first == 0 ? "" : first == last ? Integer.toString(first) : first + "-" + last,
                    0,
                    current,
                    cancel,
                    plan);
        boolean range = first > 0;
        var intent = AnalysisIntent.of(question);
        boolean simple = intent.simple(), complete = intent.complete(), compute = intent.compute();
        boolean image = Set.of("png", "jpg", "jpeg").contains(ext);
        boolean code = AnalysisText.code(ext);
        TableAnalysis.requirePlainSource(source.name(), ext);
        boolean original =
                !search
                        && !range
                        && (image
                                || mode == Mode.NATIVE
                                || mode == Mode.AUTO
                                        && !compute
                                        && (!simple || complete || source.size() > 65536));
        if (search && image
                || mode == Mode.NATIVE && !original
                || image && (range || mode == Mode.ASSISTED))
            throw new IOException(
                    Lang.t(
                            "This mode cannot send the selected representation.",
                            "Этот режим не поддерживает выбранное представление."));
        if (original) {
            Part part = new Part(source.address(), Location.ORIGINAL, "", 0, 0, false);
            var selection = selection(profile, part, current);
            if (image)
                return AnalysisPicture.original(
                        source, selection, part, mode, ext, profile, cancel);
            String text =
                    AnalysisText.original(source, profile, part, selection, mode, current, cancel);
            if (text != null)
                return new AnalysisSource(
                        source,
                        selection,
                        part,
                        mode,
                        Mode.NATIVE,
                        text,
                        "UTF-8",
                        Lang.t("Full text", "Полный текст"),
                        false,
                        code,
                        Feature.TEXT,
                        profile,
                        null);
            if (mode == Mode.NATIVE)
                throw new IOException(
                        Lang.t(
                                "Choose a redacted text excerpt.",
                                "Выберите обезличенную выдержку."));
        }
        Part part =
                new Part(
                        source.address(),
                        Location.LINES,
                        "",
                        range ? first : 1,
                        range ? last : Integer.MAX_VALUE,
                        false);
        var selection = selection(profile, part, current);
        Mode actual =
                search
                        ? Mode.ASSISTED
                        : mode != Mode.AUTO
                                ? mode
                                : compute || range && !simple ? Mode.HYBRID : Mode.ASSISTED;
        var result =
                AnalysisText.load(
                        source, part, selection, plan, search, code, actual, profile, first,
                        complete, cancel);
        var prepared =
                new AnalysisSource(
                        source,
                        selection,
                        part,
                        mode,
                        actual,
                        result.text(),
                        result.address(),
                        range
                                ? Lang.t("Selected lines", "Выбранные строки")
                                : compute
                                        ? Lang.t("Text for comparison", "Текст для сопоставления")
                                        : Lang.t("Prepared text", "Подготовленный текст"),
                        result.partial(),
                        code,
                        Feature.TEXT,
                        profile,
                        null);
        prepared.evidence = result.selection();
        return prepared;
    }

    public static AnalysisSource prepareTable(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            yuphy.engine.document.office.TableRequest request,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp,
            EvidencePlan plan)
            throws IOException {
        var source = AnalysisRoute.pin(root, file, owner, profile, current, cancel, stamp);
        return TableAnalysis.prepare(
                source, profile, mode, question, request, current, cancel, plan);
    }

    public static AnalysisSource preparePdf(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            Mode mode,
            String question,
            String pages,
            int imagePage,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp,
            EvidencePlan plan)
            throws IOException {
        var source = AnalysisRoute.pin(root, file, owner, profile, current, cancel, stamp);
        if (!Documents.extension(source.name()).equals("pdf")) throw SourceRef.denied();
        return PdfAnalysis.prepare(
                source, profile, mode, question, pages, imagePage, current, cancel, plan);
    }

    private static Selection selection(
            ProviderProfile profile, Part part, BooleanSupplier current) {
        return new Selection(
                profile.identity(), part.source(), Set.of(part), Set.of(part), false, current);
    }

    static IOException narrow() {
        return new IOException(Lang.t("Choose a smaller range.", "Выберите меньший диапазон."));
    }
}
