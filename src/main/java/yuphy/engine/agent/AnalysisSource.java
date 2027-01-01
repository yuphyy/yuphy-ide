// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.document.Documents;
import yuphy.engine.file.TextFile;
import yuphy.engine.llm.MaterialRoute;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.ReadRequest;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** One pinned, explicitly selected representation. No path or cursor can be supplied by a model. */
public final class AnalysisSource {
    private final SourceRef source;
    private final Selection selection;
    private final Part part;
    private final String text, reason, address;
    private final Mode mode, requested;
    private final boolean partial, code, image;
    private final int bytes;
    private java.awt.image.BufferedImage picture;

    private AnalysisSource(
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
            ProviderProfile profile)
            throws IOException {
        this.source = source;
        this.selection = selection;
        this.part = part;
        this.requested = requested;
        this.mode = mode;
        this.text = text;
        this.reason = reason;
        this.partial = partial;
        this.code = code;
        this.address = address;
        image = input == Feature.VISION;
        bytes = image ? text.length() : text.getBytes(StandardCharsets.UTF_8).length;
        if (text.isBlank())
            throw new IOException(Lang.t("No readable data.", "Нет данных для чтения."));
        var piece =
                new Piece(
                        part,
                        input,
                        image ? Feature.VISION : Feature.TEXT,
                        address,
                        partial ? Coverage.PARTIAL : Coverage.COMPLETE,
                        bytes,
                        1);
        Handler handler =
                mode == Mode.NATIVE
                        ? null
                        : new Handler(
                                "selected",
                                "1",
                                Set.of(input),
                                Execution.LOCAL,
                                Set.of(Effect.READ_SELECTED),
                                bytes,
                                true);
        var offer = new Offer(mode, Channel.DIRECT, List.of(piece), handler);
        var plan =
                MaterialRoute.choose(
                        profile,
                        selection,
                        new Limits(
                                Long.MAX_VALUE,
                                profile.contextTokens(),
                                1,
                                Long.MAX_VALUE,
                                false,
                                true,
                                !code),
                        requested,
                        List.of(offer));
        if (!plan.available()) throw new IOException(plan.reason());
    }

    public Mode mode() {
        return mode;
    }

    public boolean partial() {
        return partial;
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
        return image ? "" : text;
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
                && selection.permits(part)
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
        cancel.check();
        if (!current.getAsBoolean()
                || !owner.recipient().equals(profile.identity().connection())
                || first < 0
                || last < first
                || (first == 0 && last != 0)) throw SourceRef.denied();
        boolean project = file.startsWith(root);
        SourceRef source =
                SourceRef.local(
                                project ? root : file.getParent(),
                                file,
                                project ? SourceRef.Origin.PROJECT : SourceRef.Origin.EXTERNAL,
                                owner,
                                stamp,
                                project ? Long.MAX_VALUE : 50L * 1024 * 1024)
                        .pin(cancel);
        if (!current.getAsBoolean()) throw SourceRef.denied();
        String ext = Documents.extension(source.name());
        boolean range = first > 0;
        var intent = AnalysisIntent.of(question);
        boolean simple = intent.simple(),
                complete = intent.complete(),
                compute = intent.compute(),
                visual = intent.visual();
        boolean doc = Documents.canRead(source.name());
        boolean image = Set.of("png", "jpg", "jpeg").contains(ext);
        boolean code =
                !doc
                        && Set.of(
                                        "java", "kt", "kts", "py", "js", "jsx", "ts", "tsx", "rs",
                                        "c", "h", "cpp", "cs", "go", "sh", "swift", "rb", "sql",
                                        "scala", "php")
                                .contains(ext);
        if (Set.of("xlsx", "xls", "xlsm", "ods").contains(ext))
            throw new IOException(
                    Lang.t(
                            "Export the permitted cells to text first.",
                            "Сначала сохраните разрешённые ячейки в текст."));
        boolean original =
                !doc
                        && !range
                        && (image
                                || mode == Mode.NATIVE
                                || mode == Mode.AUTO
                                        && !compute
                                        && (!simple || complete || source.size() > 65536));
        if (mode == Mode.NATIVE && !original || image && (range || mode == Mode.ASSISTED))
            throw new IOException(
                    Lang.t(
                            "This mode cannot send the selected representation.",
                            "Этот режим не поддерживает выбранное представление."));
        if (original) {
            Part part = new Part(source.address(), Location.ORIGINAL, "", 0, 0, false);
            var selection = selection(profile, part, current);
            if (image) {
                if (!profile.supports(Feature.VISION))
                    throw new IOException(
                            Lang.t("Vision is not enabled.", "Поддержка изображений не включена."));
                return MaterialWork.run(
                        cancel,
                        0,
                        () -> {
                            if (!selection.permits(part)
                                    || !AnalysisWindow.space(2 * source.size())) throw narrow();
                            source.checkImage(cancel);
                            byte[] bytes = source.imageBytes(8 * 1024 * 1024, cancel);
                            String mime = ext.equals("png") ? "png" : "jpeg";
                            var picture = AnalysisPicture.preview(bytes, mime, cancel);
                            var prepared =
                                    new AnalysisSource(
                                            source,
                                            selection,
                                            part,
                                            mode,
                                            mode == Mode.HYBRID ? mode : Mode.NATIVE,
                                            "data:image/"
                                                    + mime
                                                    + ";base64,"
                                                    + Base64.getEncoder().encodeToString(bytes),
                                            "Vision",
                                            Lang.t(
                                                    "Whole image including metadata",
                                                    "Изображение целиком с метаданными"),
                                            false,
                                            false,
                                            Feature.VISION,
                                            profile);
                            prepared.picture = picture;
                            return prepared;
                        });
            }
            if (source.size() > 0
                    && (source.size() > Integer.MAX_VALUE - 8
                            || source.size() > profile.contextTokens() * 8L
                            || !AnalysisWindow.space(source.size()))) throw narrow();
            if (source.size() > 0) {
                var piece =
                        new Piece(
                                part,
                                Feature.TEXT,
                                Feature.TEXT,
                                "UTF-8",
                                Coverage.COMPLETE,
                                source.size(),
                                1);
                try (var in =
                        ReadRequest.direct(source, owner, profile.identity(), selection, true)
                                .open(piece, cancel)) {
                    byte[] bytes = in.readNBytes((int) source.size() + 1);
                    String text =
                            TextFile.binary(bytes)
                                    ? null
                                    : TextFile.strict(bytes, StandardCharsets.UTF_8);
                    if (text != null
                            && bytes.length == source.size()
                            && text.equals(Secrecy.mask(text)))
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
                                profile);
                } catch (IOException unavailable) {
                    if (mode == Mode.NATIVE
                            || !current.getAsBoolean()
                            || source.changedOnDisk(cancel)) throw unavailable;
                    // Auto may still offer the same approved selection as sanitized text.
                }
            }
            if (mode == Mode.NATIVE)
                throw new IOException(
                        Lang.t(
                                "Choose a redacted text excerpt.",
                                "Выберите обезличенную выдержку."));
        }
        boolean page = range && ext.equals("pdf");
        if (page && first != last)
            throw new IOException(Lang.t("Choose one PDF page.", "Выберите одну страницу PDF."));
        Part part =
                new Part(
                        source.address(),
                        page ? Location.PAGE : Location.LINES,
                        "",
                        range ? first : 1,
                        range ? last : Integer.MAX_VALUE,
                        false);
        var selection = selection(profile, part, current);
        var read =
                ReadRequest.selected(
                        source,
                        owner,
                        profile.identity(),
                        selection,
                        part,
                        ReadRequest.Purpose.EXCERPT,
                        profile.identity().optionsRevision(),
                        "",
                        0,
                        cancel);
        Mode actual =
                mode != Mode.AUTO
                        ? mode
                        : compute || doc && (complete || visual) || range && !simple
                                ? Mode.HYBRID
                                : Mode.ASSISTED;
        long limit = actual == Mode.ASSISTED && !code ? 65536 : profile.contextTokens() * 8L;
        StringBuilder result = new StringBuilder();
        ReadRequest.Cursor cursor = null;
        boolean partial = doc && (visual || complete) || range && complete;
        int end = 0;
        long used = 0;
        do {
            var report = read.pull(cursor);
            cancel.check();
            if (report.block() == null) throw new IOException(report.reason());
            var block = report.block();
            partial |= block.omitted() || report.unknownCoverage();
            used += block.text().getBytes(StandardCharsets.UTF_8).length;
            if (used > limit && actual == Mode.ASSISTED && !code) {
                partial = true;
                break;
            }
            end = block.location().last();
            result.append(block.text());
            cursor = report.next();
            if (result.length() > limit || !AnalysisWindow.space(result.length() * 2L))
                throw narrow();
        } while (cursor != null);
        if (ext.equals("pdf") && !AnalysisIntent.hasEvidence(result.toString()))
            throw new IOException(
                    Lang.t(
                            "No readable PDF text. Select a text page or image.",
                            "В PDF не найден текст. Выберите текстовую страницу или изображение."));
        String address = page ? "p. " + first : (range ? first : 1) + "–" + end;
        Feature input =
                switch (ext) {
                    case "pdf" -> Feature.PDF;
                    case "pptx", "ppt" -> Feature.SLIDES;
                    default -> doc ? Feature.WORD : Feature.TEXT;
                };
        return new AnalysisSource(
                source,
                selection,
                part,
                mode,
                actual,
                result.toString(),
                address,
                doc
                        ? Lang.t(
                                "Extracted text only, no graphics",
                                "Извлечён только текст, без графики")
                        : range
                                ? Lang.t("Selected lines", "Выбранные строки")
                                : compute
                                        ? Lang.t("Text for comparison", "Текст для сопоставления")
                                        : Lang.t("Prepared text", "Подготовленный текст"),
                partial,
                code,
                input,
                profile);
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
