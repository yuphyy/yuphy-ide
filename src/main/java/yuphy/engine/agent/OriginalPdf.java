// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.ReadRequest;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

final class OriginalPdf {
    private static final String PREFIX = "data:application/pdf;base64,";

    private OriginalPdf() {}

    static boolean supported(ProviderProfile profile, boolean visual) {
        return profile.identity().protocol() == ProviderProfile.Protocol.RESPONSES
                && profile.supports(Feature.PDF)
                && (!visual || profile.supports(Feature.PDF_GRAPHICS));
    }

    static boolean fits(SourceRef source, ProviderProfile profile) {
        if (source.size() <= 0 || source.size() >= 50L * 1024 * 1024) return false;
        long bytes = PREFIX.length() + 4 * ((source.size() + 2) / 3);
        int output =
                profile.outputTokens() > 0
                        ? profile.outputTokens()
                        : Math.min(4096, Math.max(512, profile.contextTokens() / 8));
        return AnalysisWindow.space(bytes)
                && Math.ceil(bytes * AnalysisWindow.ratio(profile.identity()))
                        < profile.contextTokens() - (long) output - 384;
    }

    static AnalysisSource read(
            SourceRef source,
            ProviderProfile profile,
            Mode mode,
            String question,
            BooleanSupplier current,
            Cancel cancel)
            throws IOException {
        var part = new Part(source.address(), Location.ORIGINAL, "", 0, 0, false);
        var selection =
                new Selection(
                        profile.identity(),
                        source.address(),
                        Set.of(part),
                        Set.of(part),
                        false,
                        current);
        var piece =
                new Piece(
                        part,
                        Feature.PDF,
                        Feature.PDF,
                        "application/pdf",
                        Coverage.COMPLETE,
                        source.size(),
                        1);
        int[] pages = {0};
        var reader =
                ReadRequest.direct(
                        source,
                        source.owner(),
                        profile.identity(),
                        selection,
                        true,
                        count -> pages[0] = count);
        try (var in = reader.open(piece, cancel)) {
            if (!selection.permits(part) || !fits(source, profile)) throw SourceRef.denied();
            byte[] bytes = in.readNBytes((int) source.size());
            cancel.check();
            if (bytes.length != source.size()
                    || in.read() != -1
                    || !selection.permits(part)
                    || source.changedOnDisk(cancel)) throw SourceRef.denied();
            String data = PREFIX + Base64.getEncoder().encodeToString(bytes);
            cancel.check();
            var pdf =
                    new PdfAnalysis.Data(
                            question,
                            new AtomicBoolean(),
                            "",
                            data,
                            null,
                            PdfSelection.references(question, pages[0]),
                            0,
                            Lang.t("Entire PDF", "PDF целиком"),
                            Lang.t(
                                    "One transmission including metadata. Page coverage unknown.",
                                    "Одна передача с метаданными. Охват страниц неизвестен."),
                            false,
                            null);
            return new AnalysisSource(source, selection, mode, Mode.NATIVE, profile, pdf);
        }
    }
}
