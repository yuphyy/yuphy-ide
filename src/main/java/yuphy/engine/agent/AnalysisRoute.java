// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.MaterialRoute;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Account for the image and the text of a PDF separately under the same selection. */
final class AnalysisRoute {
    private AnalysisRoute() {}

    static SourceRef pin(
            Path root,
            Path file,
            SourceRef.Owner owner,
            ProviderProfile profile,
            BooleanSupplier current,
            Cancel cancel,
            SourceRef.Stamp stamp)
            throws IOException {
        cancel.check();
        if (!current.getAsBoolean() || !owner.recipient().equals(profile.identity().connection()))
            throw SourceRef.denied();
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
        return source;
    }

    static void check(
            ProviderProfile profile,
            Selection selection,
            Part part,
            Mode requested,
            Mode mode,
            Feature input,
            boolean image,
            String address,
            boolean partial,
            int bytes,
            boolean code,
            PdfAnalysis.Data pdf)
            throws IOException {
        var pieces = new ArrayList<Piece>();
        var coverage = partial ? Coverage.PARTIAL : Coverage.COMPLETE;
        if (pdf != null && mode == Mode.NATIVE) {
            var whole = selection.transferable().iterator().next();
            pieces.add(new Piece(whole, input, input, address, coverage, bytes, 1));
        } else if (pdf == null) {
            pieces.add(
                    new Piece(
                            part,
                            input,
                            image ? Feature.VISION : Feature.TEXT,
                            address,
                            coverage,
                            bytes,
                            1));
        } else {
            var granted = selection.transferable();
            if (image) {
                var visual =
                        granted.stream()
                                .filter(p -> p.start() == pdf.visual() && p.label().equals("image"))
                                .findFirst()
                                .orElseThrow();
                pieces.add(
                        new Piece(
                                visual,
                                input,
                                Feature.VISION,
                                address,
                                coverage,
                                pdf.image().length(),
                                1));
            }
            if (!pdf.pages().isEmpty()) {
                var pages = new HashSet<>(pdf.pages());
                long total = bytes - pdf.image().length();
                // One aggregate budget for the serialized text, checked again on the final request.
                int blocks = granted.size() == 1 ? 1 : pages.size();
                int index = 0;
                for (var text : granted) {
                    if (!text.label().equals("text")) continue;
                    if (text.start() == text.end() && !pages.contains((int) text.start())) continue;
                    long portion = total / blocks + (index++ < total % blocks ? 1 : 0);
                    pieces.add(new Piece(text, input, Feature.TEXT, address, coverage, portion, 1));
                }
            }
        }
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
        var offer = new Offer(mode, Channel.DIRECT, List.copyOf(pieces), handler);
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
}
